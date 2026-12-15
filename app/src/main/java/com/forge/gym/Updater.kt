package com.forge.gym

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.util.Calendar
import kotlin.concurrent.thread

/**
 * Actualizaciones automáticas desde GitHub Releases.
 * Cada compilación publica la etiqueta "build-N"; la app instalada sabe su número N (versionCode - 100)
 * y, si hay uno mayor, avisa con una notificación, descarga FORGE.apk y abre el instalador de Android.
 * Android siempre pide al usuario tocar "Instalar": una app fuera de Play Store no puede instalarse sola.
 */
object Updater {
    const val REPO = "SebastianDucu/FORGE"
    private const val PREFS = "forge_update"
    private const val NOTIF_ID = 7000
    private const val ALARM_ID = 7001

    fun currentBuild(ctx: Context): Int {
        val pi = ctx.packageManager.getPackageInfo(ctx.packageName, 0)
        val code = if (Build.VERSION.SDK_INT >= 28) pi.longVersionCode.toInt() else @Suppress("DEPRECATION") pi.versionCode
        return code - 100
    }

    fun versionName(ctx: Context): String = ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName ?: ""

    /** Consulta la última versión publicada. Devuelve null si no hay conexión o el repositorio no es accesible. */
    fun latest(): JSONObject? {
        return runCatching {
            val c = URL("https://api.github.com/repos/$REPO/releases/latest").openConnection() as HttpURLConnection
            c.setRequestProperty("Accept", "application/vnd.github+json")
            c.setRequestProperty("User-Agent", "FORGE-Android")
            c.connectTimeout = 10000
            c.readTimeout = 15000
            if (c.responseCode != 200) return null
            val j = JSONObject(c.inputStream.bufferedReader().readText())
            val build = j.optString("tag_name").removePrefix("build-").toIntOrNull() ?: return null
            val assets = j.optJSONArray("assets")
            var url = ""
            var size = 0L
            if (assets != null) {
                for (k in 0 until assets.length()) {
                    val a = assets.getJSONObject(k)
                    if (a.optString("name").endsWith(".apk")) {
                        url = a.optString("browser_download_url")
                        size = a.optLong("size")
                    }
                }
            }
            if (url.isEmpty()) return null
            JSONObject()
                .put("build", build)
                .put("url", url)
                .put("size", size)
                .put("notes", j.optString("body"))
                .put("date", j.optString("published_at"))
        }.getOrNull()
    }

    /** Revisa si hay versión nueva. Si [notify] es true y hay una que no se había avisado, muestra la notificación. */
    fun check(
        ctx: Context,
        notify: Boolean,
    ): JSONObject {
        val cur = currentBuild(ctx)
        val out = JSONObject().put("current", cur).put("version", versionName(ctx))
        val l = latest() ?: return out.put("error", "offline")
        out.put("latest", l.getInt("build")).put("available", l.getInt("build") > cur)
            .put("url", l.getString("url")).put("size", l.getLong("size")).put("notes", l.getString("notes"))
        val prefs = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        if (notify && l.getInt("build") > cur && prefs.getInt("notified", 0) < l.getInt("build")) {
            prefs.edit().putInt("notified", l.getInt("build")).apply()
            val first = l.getString("notes").lineSequence().firstOrNull { it.isNotBlank() } ?: "Mejoras y correcciones"
            Reminders.show(ctx, NOTIF_ID, "Nueva versión de FORGE disponible", "$first. Toca para actualizar.", false, "update")
        }
        return out
    }

    /** Descarga la APK con avance y abre el instalador. Informa a JavaScript con FORGE_onUpdateProgress. */
    fun downloadAndInstall(
        act: MainActivity,
        url: String,
    ) {
        if (Build.VERSION.SDK_INT >= 26 && !act.packageManager.canRequestPackageInstalls()) {
            act.callJs("FORGE_onUpdateProgress", JSONObject().put("state", "permission").toString())
            act.runOnUiThread {
                act.startActivity(
                    Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:" + act.packageName)),
                )
            }
            return
        }
        thread {
            try {
                val dir = File(act.cacheDir, "updates").apply { mkdirs() }
                dir.listFiles()?.forEach { it.delete() }
                val f = File(dir, "FORGE.apk")
                var c = URL(url).openConnection() as HttpURLConnection
                c.instanceFollowRedirects = true
                c.setRequestProperty("User-Agent", "FORGE-Android")
                // GitHub redirige a otro servidor; seguimos la redirección a mano si cambia de dominio
                var hops = 0
                while (c.responseCode in 300..399 && hops < 5) {
                    val loc = c.getHeaderField("Location") ?: break
                    c = URL(loc).openConnection() as HttpURLConnection
                    c.setRequestProperty("User-Agent", "FORGE-Android")
                    hops++
                }
                val total = c.contentLengthLong
                var done = 0L
                var lastPct = -1
                c.inputStream.use { input ->
                    f.outputStream().use { out ->
                        val buf = ByteArray(64 * 1024)
                        while (true) {
                            val n = input.read(buf)
                            if (n < 0) break
                            out.write(buf, 0, n)
                            done += n
                            val pct = if (total > 0) (done * 100 / total).toInt() else -1
                            if (pct != lastPct && pct % 5 == 0) {
                                lastPct = pct
                                act.callJs("FORGE_onUpdateProgress", JSONObject().put("state", "downloading").put("pct", pct).toString())
                            }
                        }
                    }
                }
                act.callJs("FORGE_onUpdateProgress", JSONObject().put("state", "installing").toString())
                val uri = FileProvider.getUriForFile(act, act.packageName + ".files", f)
                val i =
                    Intent(Intent.ACTION_VIEW).apply {
                        setDataAndType(uri, "application/vnd.android.package-archive")
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                act.runOnUiThread { act.startActivity(i) }
            } catch (e: Exception) {
                act.callJs("FORGE_onUpdateProgress", JSONObject().put("state", "error").put("msg", e.message ?: "").toString())
            }
        }
    }

    /** Revisión diaria en segundo plano (a las 10:30) con la misma alarma de recordatorios. */
    fun scheduleDaily(ctx: Context) {
        val am = ctx.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val cal =
            Calendar.getInstance().apply {
                set(Calendar.HOUR_OF_DAY, 10)
                set(Calendar.MINUTE, 30)
                set(Calendar.SECOND, 0)
                if (timeInMillis <= System.currentTimeMillis()) add(Calendar.DAY_OF_YEAR, 1)
            }
        val i = Intent(ctx, ReminderReceiver::class.java).putExtra("kind", "update").putExtra("id", ALARM_ID)
        val pi = PendingIntent.getBroadcast(ctx, ALARM_ID, i, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        am.setInexactRepeating(AlarmManager.RTC_WAKEUP, cal.timeInMillis, AlarmManager.INTERVAL_DAY, pi)
    }
}
