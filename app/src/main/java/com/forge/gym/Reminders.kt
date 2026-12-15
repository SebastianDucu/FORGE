package com.forge.gym

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import java.util.Calendar
import kotlin.concurrent.thread

/** Recordatorios diarios (entreno, comidas, agua, pesaje) y aviso de fin de descanso. */
object Reminders {
    const val CH_REMIND = "recordatorios"
    const val CH_REST = "descanso"
    private const val PREFS = "forge_reminders"
    private const val REST_ID = 9000

    fun createChannels(ctx: Context) {
        if (Build.VERSION.SDK_INT < 26) return
        val nm = ctx.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CH_REMIND, "Recordatorios", NotificationManager.IMPORTANCE_DEFAULT))
        nm.createNotificationChannel(NotificationChannel(CH_REST, "Descanso entre series", NotificationManager.IMPORTANCE_HIGH))
    }

    private fun pending(
        ctx: Context,
        id: Int,
        i: Intent,
    ) = PendingIntent.getBroadcast(ctx, id, i, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)

    fun saveAndSchedule(
        ctx: Context,
        json: String,
    ) {
        val prefs = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        // cancela los anteriores
        prefs.getString("list", null)?.let { old ->
            val a = JSONArray(old)
            for (k in 0 until a.length()) {
                val id = a.getJSONObject(k).getInt("id")
                (
                    ctx.getSystemService(
                        Context.ALARM_SERVICE,
                    ) as AlarmManager
                ).cancel(pending(ctx, id, Intent(ctx, ReminderReceiver::class.java)))
            }
        }
        prefs.edit().putString("list", json).apply()
        schedule(ctx, json)
    }

    fun schedule(
        ctx: Context,
        json: String,
    ) {
        val am = ctx.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val a = JSONArray(json)
        for (k in 0 until a.length()) {
            val r = a.getJSONObject(k)
            val id = r.getInt("id")
            val cal =
                Calendar.getInstance().apply {
                    set(Calendar.HOUR_OF_DAY, r.getInt("hour"))
                    set(Calendar.MINUTE, r.optInt("min", 0))
                    set(Calendar.SECOND, 0)
                    if (timeInMillis <= System.currentTimeMillis()) add(Calendar.DAY_OF_YEAR, 1)
                }
            val days = r.optJSONArray("days")
            val i =
                Intent(ctx, ReminderReceiver::class.java)
                    .putExtra("id", id)
                    .putExtra("title", r.getString("title"))
                    .putExtra("text", r.getString("text"))
                    .putExtra("days", days?.toString() ?: "")
                    .putExtra("kind", r.optString("kind", ""))
                    .putExtra("goal", r.optInt("goal", 0))
            am.setInexactRepeating(AlarmManager.RTC_WAKEUP, cal.timeInMillis, AlarmManager.INTERVAL_DAY, pending(ctx, id, i))
        }
    }

    fun reschedule(ctx: Context) {
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString("list", null)?.let { schedule(ctx, it) }
    }

    fun scheduleRest(
        ctx: Context,
        at: Long,
        text: String,
    ) {
        val am = ctx.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val i =
            Intent(ctx, ReminderReceiver::class.java)
                .putExtra("id", REST_ID)
                .putExtra("title", "Descanso terminado")
                .putExtra("text", text)
                .putExtra("rest", true)
        val pi = pending(ctx, REST_ID, i)
        val exact = Build.VERSION.SDK_INT < 31 || am.canScheduleExactAlarms()
        if (exact) {
            am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
        } else {
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
        }
    }

    fun cancelRest(ctx: Context) {
        val am = ctx.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        am.cancel(pending(ctx, REST_ID, Intent(ctx, ReminderReceiver::class.java)))
        NotificationManagerCompat.from(ctx).cancel(REST_ID)
    }

    fun show(
        ctx: Context,
        id: Int,
        title: String,
        text: String,
        rest: Boolean,
        action: String? = null,
    ) {
        val open =
            PendingIntent.getActivity(
                ctx,
                id,
                Intent(ctx, MainActivity::class.java)
                    .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP)
                    .putExtra("open", action ?: ""),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
        val n =
            NotificationCompat
                .Builder(ctx, if (rest) CH_REST else CH_REMIND)
                .setSmallIcon(R.drawable.ic_stat_forge)
                .setColor(0xFFFF6B1A.toInt())
                .setContentTitle(title)
                .setContentText(text)
                .setStyle(NotificationCompat.BigTextStyle().bigText(text))
                .setPriority(if (rest) NotificationCompat.PRIORITY_HIGH else NotificationCompat.PRIORITY_DEFAULT)
                .setAutoCancel(true)
                .setContentIntent(open)
                .apply { if (rest) setVibrate(longArrayOf(0, 300, 150, 300)) }
                .build()
        runCatching { NotificationManagerCompat.from(ctx).notify(id, n) }
    }
}

class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(
        ctx: Context,
        intent: Intent,
    ) {
        when (intent.getStringExtra("kind")) {
            // Revisión diaria de versiones nuevas
            "update" -> {
                val pr = goAsync()
                thread {
                    try {
                        Updater.check(ctx, true)
                    } finally {
                        pr.finish()
                    }
                }
                return
            }
            // Medianoche: intenta guardar la línea base del podómetro. Algunos teléfonos no entregan el sensor
            // a apps cerradas (Android 9+); en ese caso el conteo empieza al abrir la app y lo indicamos en la app.
            "midnight" -> {
                val pr = goAsync()
                thread {
                    StepCounter.readOnce(ctx)?.let { StepCounter.record(ctx, it) }
                    pr.finish()
                }
                return
            }
            // Tarde: avisa si faltan pasos para la meta (reloj vía Health Connect o podómetro)
            "steps" -> {
                val pr = goAsync()
                val goal = intent.getIntExtra("goal", 8000)
                thread {
                    try {
                        // Android no entrega el podómetro a apps cerradas: si no hay dato fresco, no avisamos
                        val hc = runCatching { runBlocking { HealthHelper.stepsToday(ctx) } }.getOrNull()
                        val sensor = if (hc == null) StepCounter.readOnce(ctx)?.also { StepCounter.record(ctx, it) } else null
                        val steps = hc?.toInt() ?: if (sensor != null) StepCounter.today(ctx) else -1
                        if (steps in
                            0 until goal
                        ) {
                            Reminders.show(
                                ctx,
                                intent.getIntExtra("id", 501),
                                "Te faltan " + (goal - steps) + " pasos",
                                "Llevas $steps de $goal pasos hoy. Una caminata de " + ((goal - steps) / 100 + 1) +
                                    " minutos te deja en la meta.",
                                false,
                            )
                        }
                    } finally {
                        pr.finish()
                    }
                }
                return
            }
        }
        val days = intent.getStringExtra("days") ?: ""
        if (days.isNotBlank()) {
            // Calendar: domingo = 1 ... sábado = 7  ->  lunes = 1 ... domingo = 7
            val dow = (Calendar.getInstance().get(Calendar.DAY_OF_WEEK) + 5) % 7 + 1
            val list = JSONArray(days)
            if ((0 until list.length()).none { list.getInt(it) == dow }) return
        }
        Reminders.show(
            ctx,
            intent.getIntExtra("id", 1),
            intent.getStringExtra("title") ?: "FORGE",
            intent.getStringExtra("text") ?: "",
            intent.getBooleanExtra("rest", false),
        )
    }
}

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(
        ctx: Context,
        intent: Intent,
    ) {
        if (intent.action == Intent.ACTION_BOOT_COMPLETED) {
            Reminders.reschedule(ctx)
            Updater.scheduleDaily(ctx)
            // tras reiniciar, el contador vuelve a cero: StepCounter.record lo detecta en la siguiente lectura
        }
    }
}
