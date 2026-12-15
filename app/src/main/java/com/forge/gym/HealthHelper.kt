package com.forge.gym

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.permission.HealthPermission
import androidx.health.connect.client.records.ActiveCaloriesBurnedRecord
import androidx.health.connect.client.records.HeartRateRecord
import androidx.health.connect.client.records.SleepSessionRecord
import androidx.health.connect.client.records.StepsRecord
import androidx.health.connect.client.records.WeightRecord
import androidx.health.connect.client.request.AggregateGroupByPeriodRequest
import androidx.health.connect.client.request.AggregateRequest
import androidx.health.connect.client.request.ReadRecordsRequest
import androidx.health.connect.client.time.TimeRangeFilter
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.Period
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * Lee de Health Connect los datos que escriben Samsung Health, Fitbit, Garmin, Mi Fitness, básculas y relojes:
 * pasos, calorías activas, frecuencia cardíaca, peso y sueño.
 */
class HealthHelper(
    private val act: MainActivity,
) {
    companion object {
        val PERMISSIONS =
            setOf(
                HealthPermission.getReadPermission(StepsRecord::class),
                HealthPermission.getReadPermission(ActiveCaloriesBurnedRecord::class),
                HealthPermission.getReadPermission(HeartRateRecord::class),
                HealthPermission.getReadPermission(WeightRecord::class),
                HealthPermission.getReadPermission(SleepSessionRecord::class),
            )

        /** El permiso mínimo para considerar Health Connect conectado. */
        val STEPS = HealthPermission.getReadPermission(StepsRecord::class)

        /** Opcional: permite el aviso de pasos de la tarde aunque la app esté cerrada. */
        const val BACKGROUND = "android.permission.health.READ_HEALTH_DATA_IN_BACKGROUND"

        fun available(ctx: Context) = HealthConnectClient.getSdkStatus(ctx) == HealthConnectClient.SDK_AVAILABLE

        /** Pasos de hoy desde Health Connect (sirve también en segundo plano). */
        suspend fun stepsToday(ctx: Context): Long? {
            if (!available(ctx)) return null
            val client = HealthConnectClient.getOrCreate(ctx)
            val granted = client.permissionController.getGrantedPermissions()
            if (!granted.contains(HealthPermission.getReadPermission(StepsRecord::class))) return null
            val start = LocalDate.now().atStartOfDay(ZoneId.systemDefault()).toInstant()
            val res = client.aggregate(AggregateRequest(setOf(StepsRecord.COUNT_TOTAL), TimeRangeFilter.between(start, Instant.now())))
            return res[StepsRecord.COUNT_TOTAL]
        }
    }

    fun status(): String =
        when (HealthConnectClient.getSdkStatus(act)) {
            HealthConnectClient.SDK_AVAILABLE -> "available"
            HealthConnectClient.SDK_UNAVAILABLE_PROVIDER_UPDATE_REQUIRED -> "update"
            else -> "unavailable"
        }

    fun request() {
        if (status() != "available") {
            act.callJs(
                "FORGE_onPermission",
                JSONObject()
                    .put("type", "health")
                    .put("granted", false)
                    .put("status", status())
                    .toString(),
            )
            return
        }
        act.healthPermission.launch(PERMISSIONS + BACKGROUND)
    }

    /** Responde con FORGE_onHealth({steps, kcal, hr, weight, weightDate, sleepMin, hist:{fecha:pasos}}) */
    fun readToday() {
        if (status() != "available") {
            act.callJs("FORGE_onHealth", JSONObject().put("error", status()).toString())
            return
        }
        act.lifecycleScope.launch {
            val out = JSONObject()
            try {
                val client = HealthConnectClient.getOrCreate(act)
                val granted = client.permissionController.getGrantedPermissions()
                if (!granted.contains(HealthPermission.getReadPermission(StepsRecord::class))) {
                    out.put("error", "permission")
                } else {
                    val zone = ZoneId.systemDefault()
                    val start = LocalDate.now().atStartOfDay(zone).toInstant()
                    val res =
                        client.aggregate(
                            AggregateRequest(
                                metrics =
                                    setOf(
                                        StepsRecord.COUNT_TOTAL,
                                        ActiveCaloriesBurnedRecord.ACTIVE_CALORIES_TOTAL,
                                        HeartRateRecord.BPM_AVG,
                                    ),
                                timeRangeFilter = TimeRangeFilter.between(start, Instant.now()),
                            ),
                        )
                    out.put("steps", res[StepsRecord.COUNT_TOTAL] ?: 0L)
                    out.put("kcal", res[ActiveCaloriesBurnedRecord.ACTIVE_CALORIES_TOTAL]?.inKilocalories ?: 0.0)
                    out.put("hr", res[HeartRateRecord.BPM_AVG] ?: 0L)
                    out.put("bg", granted.contains(BACKGROUND))

                    // Peso más reciente de una báscula conectada (últimos 30 días)
                    val w =
                        client
                            .readRecords(
                                ReadRecordsRequest(WeightRecord::class, TimeRangeFilter.after(Instant.now().minus(30, ChronoUnit.DAYS))),
                            ).records
                            .maxByOrNull { it.time }
                    if (w != null) {
                        out.put("weight", w.weight.inKilograms).put(
                            "weightDate",
                            w.time
                                .atZone(zone)
                                .toLocalDate()
                                .toString(),
                        )
                    }

                    // Sueño de anoche: sesiones que terminaron desde ayer a las 18:00
                    if (granted.contains(HealthPermission.getReadPermission(SleepSessionRecord::class))) {
                        val from =
                            LocalDate
                                .now()
                                .minusDays(1)
                                .atTime(18, 0)
                                .atZone(zone)
                                .toInstant()
                        val sleep = client.readRecords(ReadRecordsRequest(SleepSessionRecord::class, TimeRangeFilter.after(from))).records
                        val min = sleep.sumOf { Duration.between(it.startTime, it.endTime).toMinutes() }
                        out.put("sleepMin", min)
                    }

                    // Historial de pasos día por día (últimos 30 días)
                    val hist = JSONObject()
                    val days =
                        client.aggregateGroupByPeriod(
                            AggregateGroupByPeriodRequest(
                                metrics = setOf(StepsRecord.COUNT_TOTAL),
                                timeRangeFilter =
                                    TimeRangeFilter.between(
                                        LocalDate.now().minusDays(30).atStartOfDay(),
                                        LocalDate.now().atStartOfDay(),
                                    ),
                                timeRangeSlicer = Period.ofDays(1),
                            ),
                        )
                    days.forEach { g -> hist.put(g.startTime.toLocalDate().toString(), g.result[StepsRecord.COUNT_TOTAL] ?: 0L) }
                    out.put("hist", hist)
                }
            } catch (e: Exception) {
                out.put("error", e.message ?: "error")
            }
            act.callJs("FORGE_onHealth", out.toString())
        }
    }

    /** Pulso promedio y máximo entre dos momentos (para calcular las calorías de un entreno). Responde con FORGE_onHR. */
    fun readHeartRate(
        id: String,
        startMs: Long,
        endMs: Long,
    ) {
        act.lifecycleScope.launch {
            val out = JSONObject().put("id", id)
            try {
                if (status() == "available") {
                    val client = HealthConnectClient.getOrCreate(act)
                    if (client.permissionController.getGrantedPermissions().contains(
                            HealthPermission.getReadPermission(HeartRateRecord::class),
                        )
                    ) {
                        val res =
                            client.aggregate(
                                AggregateRequest(
                                    setOf(HeartRateRecord.BPM_AVG, HeartRateRecord.BPM_MAX),
                                    TimeRangeFilter.between(Instant.ofEpochMilli(startMs), Instant.ofEpochMilli(endMs)),
                                ),
                            )
                        out.put("avg", res[HeartRateRecord.BPM_AVG] ?: 0L).put("max", res[HeartRateRecord.BPM_MAX] ?: 0L)
                    }
                }
            } catch (_: Exception) {
            }
            act.callJs("FORGE_onHR", out.toString())
        }
    }
}

/**
 * Podómetro del teléfono. El chip cuenta pasos desde que se encendió el teléfono, incluso con la app cerrada.
 * Guardamos una línea base a medianoche y sumamos lo contado antes de un reinicio, para no perder pasos.
 */
object StepCounter : SensorEventListener {
    private const val P = "forge_steps"
    private var appCtx: Context? = null

    fun start(ctx: Context) {
        appCtx = ctx.applicationContext
        val sm = ctx.getSystemService(Context.SENSOR_SERVICE) as SensorManager
        sm
            .getDefaultSensor(
                Sensor.TYPE_STEP_COUNTER,
            )?.let { runCatching { sm.registerListener(this, it, SensorManager.SENSOR_DELAY_NORMAL) } }
    }

    fun stop(ctx: Context) {
        (ctx.getSystemService(Context.SENSOR_SERVICE) as SensorManager).unregisterListener(this)
    }

    override fun onSensorChanged(e: SensorEvent) {
        appCtx?.let { record(it, e.values[0]) }
    }

    override fun onAccuracyChanged(
        s: Sensor?,
        a: Int,
    ) {}

    /** Actualiza el estado con una lectura del contador acumulado. */
    fun record(
        ctx: Context,
        value: Float,
    ) {
        val p = ctx.getSharedPreferences(P, Context.MODE_PRIVATE)
        val day = LocalDate.now().toString()
        val ed = p.edit()
        if (p.getString("day", "") != day) {
            ed.putString("day", day).putFloat("base", value).putFloat("carry", 0f)
        } else if (value < p.getFloat("last", 0f)) {
            // el teléfono se reinició: guardamos lo contado y empezamos desde cero
            ed.putFloat("carry", p.getFloat("carry", 0f) + p.getFloat("last", 0f) - p.getFloat("base", 0f)).putFloat("base", 0f)
        }
        ed.putFloat("last", value).apply()
    }

    fun today(ctx: Context): Int {
        val p = ctx.getSharedPreferences(P, Context.MODE_PRIVATE)
        if (p.getString("day", "") != LocalDate.now().toString()) return -1
        return (p.getFloat("carry", 0f) + p.getFloat("last", 0f) - p.getFloat("base", 0f)).toInt().coerceAtLeast(0)
    }

    /** Lee el contador una sola vez (para la alarma de medianoche y el aviso de la tarde). */
    fun readOnce(
        ctx: Context,
        timeoutMs: Long = 5000,
    ): Float? {
        val sm = ctx.getSystemService(Context.SENSOR_SERVICE) as SensorManager
        val sensor = sm.getDefaultSensor(Sensor.TYPE_STEP_COUNTER) ?: return null
        var v: Float? = null
        val latch = CountDownLatch(1)
        val l =
            object : SensorEventListener {
                override fun onSensorChanged(e: SensorEvent) {
                    v = e.values[0]
                    latch.countDown()
                }

                override fun onAccuracyChanged(
                    s: Sensor?,
                    a: Int,
                ) {}
            }
        sm.registerListener(l, sensor, SensorManager.SENSOR_DELAY_FASTEST)
        latch.await(timeoutMs, TimeUnit.MILLISECONDS)
        sm.unregisterListener(l)
        return v
    }
}
