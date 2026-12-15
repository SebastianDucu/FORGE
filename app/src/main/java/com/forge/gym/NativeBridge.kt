package com.forge.gym

import android.Manifest
import android.content.Context
import android.content.Intent
import android.hardware.Sensor
import android.hardware.SensorManager
import android.os.Build
import android.util.Base64
import android.view.WindowManager
import android.webkit.JavascriptInterface
import androidx.core.content.FileProvider
import com.google.mlkit.vision.codescanner.GmsBarcodeScanning
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import kotlin.concurrent.thread

/** Funciones del teléfono disponibles en JavaScript como window.ForgeNative. Todas devuelven o reciben texto. */
class NativeBridge(
    private val act: MainActivity,
) {
    @JavascriptInterface fun version(): String = "2"

    // ---------- Actualizaciones ----------
    @JavascriptInterface fun appVersion(): String =
        JSONObject().put("version", Updater.versionName(act)).put("build", Updater.currentBuild(act)).toString()

    /** Responde con FORGE_onUpdate({current, latest, available, url, notes}) */
    @JavascriptInterface fun checkUpdate() {
        thread { act.callJs("FORGE_onUpdate", Updater.check(act, false).toString()) }
    }

    @JavascriptInterface fun downloadUpdate(url: String) = Updater.downloadAndInstall(act, url)

    /** Acción pendiente al abrir la app desde una notificación (por ejemplo "update"). */
    @JavascriptInterface fun pendingOpen(): String = act.takePendingOpen()

    // ---------- Notificaciones ----------
    @JavascriptInterface fun requestNotifications() = act.runOnUiThread { act.requestNotifications() }

    /** json: [{id, hour, min, title, text, days:[1..7] (1 = lunes) }] */
    @JavascriptInterface fun scheduleReminders(json: String) = Reminders.saveAndSchedule(act, json)

    @JavascriptInterface fun scheduleRest(
        atMillis: String,
        text: String,
    ) = Reminders.scheduleRest(act, atMillis.toLong(), text)

    @JavascriptInterface fun cancelRest() = Reminders.cancelRest(act)

    // ---------- Pasos y salud ----------
    @JavascriptInterface fun requestActivity() = act.runOnUiThread { act.requestActivity() }

    @JavascriptInterface fun sensorSteps(): String = StepCounter.today(act).toString()

    /** "1" si la app tiene permiso de actividad física (necesario para el podómetro). */
    @JavascriptInterface fun hasActivity(): String =
        if (Build.VERSION.SDK_INT < 29 ||
            act.hasPermission(
                Manifest.permission.ACTIVITY_RECOGNITION,
            )
        ) {
            "1"
        } else {
            "0"
        }

    /** "1" si el teléfono tiene chip podómetro. */
    @JavascriptInterface fun hasStepSensor(): String =
        if ((act.getSystemService(Context.SENSOR_SERVICE) as SensorManager).getDefaultSensor(Sensor.TYPE_STEP_COUNTER) != null) "1" else "0"

    /** Mantiene la pantalla encendida durante el entreno. */
    @JavascriptInterface fun keepAwake(on: String) =
        act.runOnUiThread {
            if (on == "1") {
                act.window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            } else {
                act.window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            }
        }

    @JavascriptInterface fun healthStatus(): String = act.health.status()

    @JavascriptInterface fun requestHealth() = act.runOnUiThread { act.health.request() }

    /** Responde de forma asíncrona con FORGE_onHealth({steps, kcal, hr, weight, sleepMin, hist}) */
    @JavascriptInterface fun readHealth() = act.health.readToday()

    /** Pulso del reloj durante un entreno. Responde con FORGE_onHR({id, avg, max}) */
    @JavascriptInterface fun readHeartRate(
        id: String,
        startMs: String,
        endMs: String,
    ) = act.health.readHeartRate(id, startMs.toLong(), endMs.toLong())

    // ---------- Escáner de alimentos ----------
    @JavascriptInterface fun scanBarcode() =
        act.runOnUiThread {
            GmsBarcodeScanning
                .getClient(act)
                .startScan()
                .addOnSuccessListener { b ->
                    val code = b.rawValue ?: ""
                    thread { act.callJs("FORGE_onBarcode", lookupFood(code).toString()) }
                }.addOnCanceledListener { act.callJs("FORGE_onBarcode", JSONObject().put("error", "cancel").toString()) }
                .addOnFailureListener { act.callJs("FORGE_onBarcode", JSONObject().put("error", it.message ?: "scan").toString()) }
        }

    private fun lookupFood(code: String): JSONObject {
        val out = JSONObject().put("code", code)
        try {
            val c =
                URL("https://world.openfoodfacts.org/api/v2/product/$code.json?fields=product_name,brands,nutriments")
                    .openConnection() as HttpURLConnection
            c.setRequestProperty("User-Agent", "FORGE-Android/2.0")
            c.connectTimeout = 10000
            c.readTimeout = 10000
            val body = c.inputStream.bufferedReader().readText()
            val j = JSONObject(body)
            if (j.optInt("status") == 1) {
                val p = j.getJSONObject("product")
                val n = p.optJSONObject("nutriments") ?: JSONObject()
                out
                    .put("name", listOf(p.optString("product_name"), p.optString("brands")).filter { it.isNotBlank() }.joinToString(" · "))
                    .put("kcal", n.optDouble("energy-kcal_100g", 0.0))
                    .put("p", n.optDouble("proteins_100g", 0.0))
                    .put("c", n.optDouble("carbohydrates_100g", 0.0))
                    .put("f", n.optDouble("fat_100g", 0.0))
            } else {
                out.put("error", "notfound")
            }
        } catch (e: Exception) {
            out.put("error", "network")
        }
        return out
    }

    // ---------- HTTP genérico (coach con IA) ----------

    /** Responde con FORGE_onHttp({id, status, body}) */
    @JavascriptInterface fun httpPost(
        id: String,
        url: String,
        headersJson: String,
        body: String,
    ) {
        thread {
            val res = JSONObject().put("id", id)
            try {
                val c = URL(url).openConnection() as HttpURLConnection
                c.requestMethod = "POST"
                c.doOutput = true
                c.connectTimeout = 15000
                c.readTimeout = 60000
                val h = JSONObject(headersJson)
                h.keys().forEach { k -> c.setRequestProperty(k, h.getString(k)) }
                c.outputStream.use { it.write(body.toByteArray()) }
                val code = c.responseCode
                val stream = if (code in 200..299) c.inputStream else c.errorStream
                res.put("status", code).put("body", stream?.bufferedReader()?.readText() ?: "")
            } catch (e: Exception) {
                res.put("status", 0).put("body", e.message ?: "error")
            }
            act.callJs("FORGE_onHttp", res.toString())
        }
    }

    // ---------- Compartir progreso ----------
    @JavascriptInterface fun shareImage(
        base64Png: String,
        text: String,
    ) {
        try {
            val dir = File(act.cacheDir, "share").apply { mkdirs() }
            val f = File(dir, "forge-progreso.png")
            f.writeBytes(Base64.decode(base64Png.substringAfter(","), Base64.DEFAULT))
            val uri = FileProvider.getUriForFile(act, act.packageName + ".files", f)
            val i =
                Intent(Intent.ACTION_SEND).apply {
                    type = "image/png"
                    putExtra(Intent.EXTRA_STREAM, uri)
                    putExtra(Intent.EXTRA_TEXT, text)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
            act.runOnUiThread { act.startActivity(Intent.createChooser(i, "Compartir progreso")) }
        } catch (_: Exception) {
        }
    }

    @JavascriptInterface fun vibrate(ms: String) {
        runCatching {
            val v = act.getSystemService(android.os.Vibrator::class.java)
            v?.vibrate(android.os.VibrationEffect.createOneShot(ms.toLong(), android.os.VibrationEffect.DEFAULT_AMPLITUDE))
        }
    }
}
