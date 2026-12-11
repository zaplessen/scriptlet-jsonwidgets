package com.example.engine

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import androidx.core.content.ContextCompat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sqrt

data class SensorReading(
    val available: Boolean = false,
    val values: FloatArray = floatArrayOf(0f, 0f, 0f)
) {
    val x: Double get() = values.getOrElse(0) { 0f }.toDouble()
    val y: Double get() = values.getOrElse(1) { 0f }.toDouble()
    val z: Double get() = values.getOrElse(2) { 0f }.toDouble()
    val magnitude: Double get() = sqrt(x * x + y * y + z * z)
}

data class OrientationReading(
    val available: Boolean = false,
    val azimuth: Double = 0.0,
    val pitch: Double = 0.0,
    val roll: Double = 0.0,
    val direction: String = "С"
)

data class StepActivitySnapshot(
    val available: Boolean,
    val permissionGranted: Boolean,
    val sensorPresent: Boolean,
    val todaySteps: Int,
    val sinceBootSteps: Int,
    val goal: Int,
    val progress: Double,
    val percent: Int,
    val distanceMeters: Int,
    val distanceKm: Double,
    val calories: Double,
    val activeMinutes: Int,
    val cadenceSpm: Double,
    val state: String,
    val stateRu: String,
    val isMoving: Boolean,
    val motionIntensity: Double
)

class SensorSnapshotReader(
    private val context: Context
) {
    private val appContext: Context = context.applicationContext

    private val sensorManager: SensorManager? by lazy {
        appContext.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
    }

    private val activityPrefs by lazy {
        appContext.getSharedPreferences(ACTIVITY_PREFS_NAME, Context.MODE_PRIVATE)
    }

    private data class CachedReading(
        val timestampMs: Long,
        val values: FloatArray
    )

    private val cache = ConcurrentHashMap<Int, CachedReading>()

    fun hasActivityPermission(): Boolean = hasActivityPermission(appContext)

    fun hasStepCounterSensor(): Boolean =
        sensorManager?.getDefaultSensor(Sensor.TYPE_STEP_COUNTER) != null

    fun hasStepDetectorSensor(): Boolean =
        sensorManager?.getDefaultSensor(Sensor.TYPE_STEP_DETECTOR) != null

    fun hasAnyStepHardware(): Boolean =
        hasStepCounterSensor() || hasStepDetectorSensor() ||
            sensorManager?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER) != null

    fun readSensor(sensorType: Int): SensorReading {
        val isActivitySensor =
            sensorType == Sensor.TYPE_STEP_COUNTER || sensorType == Sensor.TYPE_STEP_DETECTOR
        if (isActivitySensor && !hasActivityPermission()) {
            return SensorReading(available = false)
        }

        if (sensorType == Sensor.TYPE_STEP_COUNTER) {
            ensureContinuousTracking(appContext)
            val live = liveStepCounterRaw
            if (live >= 0L) {
                return SensorReading(available = true, values = floatArrayOf(live.toFloat()))
            }
        }

        val manager = sensorManager ?: return SensorReading(available = false)
        val sensor = manager.getDefaultSensor(sensorType) ?: return SensorReading(available = false)

        val now = System.currentTimeMillis()
        val cached = cache[sensorType]
        if (cached != null && now - cached.timestampMs < CACHE_TTL_MS) {
            return SensorReading(available = true, values = cached.values.copyOf())
        }

        val latch = CountDownLatch(1)
        var captured: FloatArray? = null

        val listener = object : SensorEventListener {
            override fun onSensorChanged(event: SensorEvent?) {
                val vals = event?.values ?: return
                if (captured == null) {
                    captured = vals.copyOf()
                    latch.countDown()
                }
            }

            override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
        }

        val waitMs = if (sensorType == Sensor.TYPE_STEP_COUNTER) STEP_SENSOR_WAIT_MS else SENSOR_WAIT_MS

        return try {
            val handler = Handler(sharedThread.looper)
            val registered = manager.registerListener(
                listener,
                sensor,
                SensorManager.SENSOR_DELAY_FASTEST,
                0,
                handler
            )
            if (!registered) {
                SensorReading(available = false)
            } else {
                latch.await(waitMs, TimeUnit.MILLISECONDS)
                val result = captured ?: cached?.values
                if (result != null) {
                    cache[sensorType] = CachedReading(System.currentTimeMillis(), result.copyOf())
                    if (sensorType == Sensor.TYPE_STEP_COUNTER && result.isNotEmpty()) {
                        onHardwareStepCounterValue(appContext, result[0].roundToInt().toLong().coerceAtLeast(0L))
                    }
                    SensorReading(available = true, values = result)
                } else {
                    if (sensorType == Sensor.TYPE_STEP_COUNTER) {
                        val persisted = activityPrefs.getLong(KEY_LAST_RAW_STEPS, -1L)
                        if (persisted >= 0L) {
                            return SensorReading(available = true, values = floatArrayOf(persisted.toFloat()))
                        }
                    }
                    SensorReading(available = false)
                }
            }
        } catch (_: Throwable) {
            SensorReading(available = false)
        } finally {
            runCatching { manager.unregisterListener(listener) }
        }
    }

    fun getDailyStepGoal(): Int =
        activityPrefs.getInt(KEY_DAILY_GOAL, DEFAULT_STEP_GOAL).coerceIn(100, 200_000)

    fun setDailyStepGoal(goal: Int): Int {
        val clamped = goal.coerceIn(100, 200_000)
        activityPrefs.edit().putInt(KEY_DAILY_GOAL, clamped).apply()
        return clamped
    }

    fun resetTodaySteps() {
        val nowMs = System.currentTimeMillis()
        val todayKey = formatDayKey(nowMs)
        val sensorReading = if (hasActivityPermission() && hasStepCounterSensor()) {
            readSensor(Sensor.TYPE_STEP_COUNTER)
        } else {
            SensorReading(available = false)
        }
        synchronized(trackerLock) {
            val raw = if (sensorReading.available) {
                sensorReading.x.roundToInt().toLong().coerceAtLeast(0L)
            } else {
                liveStepCounterRaw.takeIf { it >= 0L }
                    ?: activityPrefs.getLong(KEY_LAST_RAW_STEPS, 0L).coerceAtLeast(0L)
            }
            activityPrefs.edit()
                .putString(KEY_DAY, todayKey)
                .putLong(KEY_DAY_ACCUMULATED, 0L)
                .putLong(KEY_DAY_BASELINE_RAW, raw)
                .putLong(KEY_PENDING_DETECTOR, 0L)
                .putLong(KEY_LAST_RAW_STEPS, raw)
                .putLong(KEY_LAST_SAMPLE_MS, nowMs)
                .putFloat(KEY_LAST_CADENCE, 0f)
                .apply()
        }
    }

    fun readStepActivitySnapshot(includeMotionClassification: Boolean = true): StepActivitySnapshot {
        val permissionGranted = hasActivityPermission()
        val stepCounterPresent = hasStepCounterSensor()
        val sensorPresent = hasAnyStepHardware()
        val goal = getDailyStepGoal()

        if (permissionGranted) {
            ensureContinuousTracking(appContext)
        }

        var rawSteps: Long? = null
        if (permissionGranted && stepCounterPresent) {
            val live = liveStepCounterRaw
            if (live >= 0L) {
                rawSteps = live
            } else {
                val stepReading = readSensor(Sensor.TYPE_STEP_COUNTER)
                if (stepReading.available) {
                    rawSteps = stepReading.x.roundToInt().toLong().coerceAtLeast(0L)
                }
            }
        }

        val nowMs = System.currentTimeMillis()
        val todayKey = formatDayKey(nowMs)

        var todaySteps = 0
        var sinceBootSteps = 0
        var cadenceSpm = 0.0
        var recentStepMovement = false

        synchronized(trackerLock) {
            val savedDay = activityPrefs.getString(KEY_DAY, "") ?: ""
            var accumulated = activityPrefs.getLong(KEY_DAY_ACCUMULATED, 0L).coerceAtLeast(0L)
            var baselineRaw = activityPrefs.getLong(KEY_DAY_BASELINE_RAW, -1L)
            var pendingDetector = activityPrefs.getLong(KEY_PENDING_DETECTOR, 0L).coerceAtLeast(0L)
            val lastRaw = activityPrefs.getLong(KEY_LAST_RAW_STEPS, -1L)
            val lastSampleMs = activityPrefs.getLong(KEY_LAST_SAMPLE_MS, 0L)
            val prevCadence = activityPrefs.getFloat(KEY_LAST_CADENCE, 0f).toDouble()

            if (savedDay != todayKey) {
                accumulated = 0L
                pendingDetector = 0L
                baselineRaw = rawSteps ?: -1L
            }

            val effectiveRaw = rawSteps ?: if (permissionGranted && stepCounterPresent && lastRaw >= 0L) {
                lastRaw
            } else {
                null
            }

            if (effectiveRaw != null) {
                sinceBootSteps = effectiveRaw.toInt().coerceAtLeast(0)
                if (baselineRaw < 0L) {
                    baselineRaw = (effectiveRaw - pendingDetector).coerceAtLeast(0L)
                    pendingDetector = 0L
                } else if (lastRaw >= 0L && effectiveRaw < lastRaw) {
                    accumulated += (lastRaw - baselineRaw).coerceAtLeast(0L)
                    baselineRaw = 0L
                }

                if (rawSteps != null && lastRaw >= 0L && rawSteps > lastRaw) {
                    pendingDetector = 0L
                    val dtMs = nowMs - lastSampleMs
                    val delta = rawSteps - lastRaw
                    if (dtMs in 400L..120_000L) {
                        cadenceSpm = ((delta * 60_000.0) / dtMs.toDouble()).coerceIn(10.0, 260.0)
                        recentStepMovement = true
                    }
                } else if (lastSampleMs > 0L && nowMs - lastSampleMs <= 20_000L && prevCadence > 0.0) {
                    cadenceSpm = prevCadence
                    recentStepMovement = true
                } else if (lastSampleMs > 0L && nowMs - lastSampleMs > 30_000L) {
                    cadenceSpm = 0.0
                }

                val hardwareDelta = (effectiveRaw - baselineRaw).coerceAtLeast(0L)
                todaySteps = (accumulated + hardwareDelta + pendingDetector)
                    .toInt()
                    .coerceAtLeast(0)

                val counterAdvanced = rawSteps != null && (lastRaw < 0L || rawSteps > lastRaw)
                if (rawSteps != null || savedDay != todayKey) {
                    activityPrefs.edit()
                        .putString(KEY_DAY, todayKey)
                        .putLong(KEY_DAY_ACCUMULATED, accumulated)
                        .putLong(KEY_DAY_BASELINE_RAW, baselineRaw)
                        .putLong(KEY_PENDING_DETECTOR, pendingDetector)
                        .putLong(KEY_LAST_RAW_STEPS, effectiveRaw)
                        .putLong(KEY_LAST_SAMPLE_MS, if (counterAdvanced) nowMs else lastSampleMs)
                        .putFloat(KEY_LAST_CADENCE, cadenceSpm.toFloat())
                        .apply()
                }
            } else {
                todaySteps = (accumulated + pendingDetector).toInt().coerceAtLeast(0)
                sinceBootSteps = todaySteps
                if (lastSampleMs > 0L && nowMs - lastSampleMs <= 20_000L && prevCadence > 0.0) {
                    cadenceSpm = prevCadence
                    recentStepMovement = true
                }
            }
        }

        val motionStats = if (includeMotionClassification) {
            sampleMotionIntensity()
        } else {
            MotionStats(available = false, meanIntensity = 0.0, peakIntensity = 0.0)
        }

        val (state, stateRu) = classifyActivityState(
            cadenceSpm = cadenceSpm,
            recentStepMovement = recentStepMovement,
            meanIntensity = motionStats.meanIntensity,
            peakIntensity = motionStats.peakIntensity
        )

        val distanceMeters = (todaySteps * 0.76).roundToInt().coerceAtLeast(0)
        val distanceKm = round2((todaySteps * 0.76) / 1000.0)
        val calories = ((todaySteps * 0.04) * 10.0).roundToInt() / 10.0
        val activeMinutes = (todaySteps / 100.0).roundToInt().coerceAtLeast(0)
        val progress = (todaySteps.toDouble() / goal.toDouble()).coerceIn(0.0, 1.0)
        val percent = (progress * 100.0).roundToInt().coerceIn(0, 100)

        val available = (permissionGranted && sensorPresent) || motionStats.available

        return StepActivitySnapshot(
            available = available,
            permissionGranted = permissionGranted,
            sensorPresent = sensorPresent,
            todaySteps = todaySteps,
            sinceBootSteps = sinceBootSteps,
            goal = goal,
            progress = round3(progress),
            percent = percent,
            distanceMeters = distanceMeters,
            distanceKm = distanceKm,
            calories = calories,
            activeMinutes = activeMinutes,
            cadenceSpm = round1(cadenceSpm),
            state = state,
            stateRu = stateRu,
            isMoving = state != "still",
            motionIntensity = round2(motionStats.meanIntensity)
        )
    }

    private data class MotionStats(
        val available: Boolean,
        val meanIntensity: Double,
        val peakIntensity: Double
    )

    private fun sampleMotionIntensity(): MotionStats {
        val manager = sensorManager ?: return MotionStats(false, 0.0, 0.0)
        val linear = manager.getDefaultSensor(Sensor.TYPE_LINEAR_ACCELERATION)
        val accel = manager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
        val targetSensor = linear ?: accel ?: return MotionStats(false, 0.0, 0.0)
        val usesRawAccel = linear == null

        val samples = mutableListOf<Double>()
        val latch = CountDownLatch(6)

        val listener = object : SensorEventListener {
            override fun onSensorChanged(event: SensorEvent?) {
                val v = event?.values ?: return
                if (v.size < 3) return
                val mag = sqrt((v[0] * v[0] + v[1] * v[1] + v[2] * v[2]).toDouble())
                val dynamicMag = if (usesRawAccel) abs(mag - SensorManager.GRAVITY_EARTH.toDouble()) else mag
                synchronized(samples) {
                    if (samples.size < 12) {
                        samples.add(dynamicMag)
                    }
                }
                latch.countDown()
            }

            override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
        }

        return try {
            val handler = Handler(sharedThread.looper)
            val ok = manager.registerListener(
                listener,
                targetSensor,
                SensorManager.SENSOR_DELAY_GAME,
                0,
                handler
            )
            if (!ok) {
                MotionStats(false, 0.0, 0.0)
            } else {
                latch.await(MOTION_BURST_MS, TimeUnit.MILLISECONDS)
                val copy = synchronized(samples) { samples.toList() }
                if (copy.isEmpty()) {
                    MotionStats(false, 0.0, 0.0)
                } else {
                    MotionStats(
                        available = true,
                        meanIntensity = copy.average(),
                        peakIntensity = copy.maxOrNull() ?: 0.0
                    )
                }
            }
        } catch (_: Throwable) {
            MotionStats(false, 0.0, 0.0)
        } finally {
            runCatching { manager.unregisterListener(listener) }
        }
    }

    private fun classifyActivityState(
        cadenceSpm: Double,
        recentStepMovement: Boolean,
        meanIntensity: Double,
        peakIntensity: Double
    ): Pair<String, String> {
        return when {
            cadenceSpm >= 135.0 || peakIntensity >= 8.5 || meanIntensity >= 4.2 ->
                "running" to "бег"
            cadenceSpm >= 30.0 || (recentStepMovement && meanIntensity >= 0.35) || meanIntensity >= 1.15 ->
                "walking" to "ходьба"
            else ->
                "still" to "покой"
        }
    }

    fun readOrientation(): OrientationReading {
        val rot = readSensor(Sensor.TYPE_ROTATION_VECTOR)
        if (rot.available && rot.values.size >= 3) {
            val rotMatrix = FloatArray(9)
            val orientation = FloatArray(3)
            return try {
                SensorManager.getRotationMatrixFromVector(rotMatrix, rot.values)
                SensorManager.getOrientation(rotMatrix, orientation)
                val az = ((Math.toDegrees(orientation[0].toDouble()) + 360.0) % 360.0)
                val pitch = Math.toDegrees(orientation[1].toDouble())
                val roll = Math.toDegrees(orientation[2].toDouble())
                OrientationReading(
                    available = true,
                    azimuth = round2(az),
                    pitch = round2(pitch),
                    roll = round2(roll),
                    direction = cardinalDirection(az)
                )
            } catch (_: Throwable) {
                OrientationReading(available = false)
            }
        }

        val accel = readSensor(Sensor.TYPE_ACCELEROMETER)
        val mag = readSensor(Sensor.TYPE_MAGNETIC_FIELD)
        if (accel.available && mag.available) {
            val r = FloatArray(9)
            val i = FloatArray(9)
            if (SensorManager.getRotationMatrix(r, i, accel.values, mag.values)) {
                val orientation = FloatArray(3)
                SensorManager.getOrientation(r, orientation)
                val az = ((Math.toDegrees(orientation[0].toDouble()) + 360.0) % 360.0)
                val pitch = Math.toDegrees(orientation[1].toDouble())
                val roll = Math.toDegrees(orientation[2].toDouble())
                return OrientationReading(
                    available = true,
                    azimuth = round2(az),
                    pitch = round2(pitch),
                    roll = round2(roll),
                    direction = cardinalDirection(az)
                )
            }
        }

        if (accel.available) {
            val pitch = Math.toDegrees(
                kotlin.math.atan2(
                    -accel.x,
                    sqrt(accel.y * accel.y + accel.z * accel.z)
                )
            )
            val roll = Math.toDegrees(kotlin.math.atan2(accel.y, accel.z))
            return OrientationReading(
                available = true,
                azimuth = 0.0,
                pitch = round2(pitch),
                roll = round2(roll),
                direction = "С"
            )
        }

        return OrientationReading(available = false)
    }

    fun availableSensorKeys(): List<String> {
        val manager = sensorManager ?: return emptyList()
        val pairs = listOf(
            Sensor.TYPE_STEP_COUNTER to "stepCounter",
            Sensor.TYPE_STEP_DETECTOR to "stepDetector",
            Sensor.TYPE_SIGNIFICANT_MOTION to "significantMotion",
            Sensor.TYPE_ACCELEROMETER to "accelerometer",
            Sensor.TYPE_LINEAR_ACCELERATION to "linearAcceleration",
            Sensor.TYPE_GRAVITY to "gravity",
            Sensor.TYPE_GYROSCOPE to "gyroscope",
            Sensor.TYPE_MAGNETIC_FIELD to "magnetometer",
            Sensor.TYPE_ROTATION_VECTOR to "orientation",
            Sensor.TYPE_LIGHT to "light",
            Sensor.TYPE_PRESSURE to "pressure",
            Sensor.TYPE_PROXIMITY to "proximity"
        )
        return pairs.mapNotNull { (type, key) ->
            if (manager.getDefaultSensor(type) != null) key else null
        }
    }

    private fun cardinalDirection(azimuth: Double): String {
        val dirs = arrayOf("С", "СВ", "В", "ЮВ", "Ю", "ЮЗ", "З", "СЗ")
        val idx = (((azimuth % 360.0) + 360.0) % 360.0 / 45.0).roundToInt() % 8
        return dirs[idx]
    }

    private fun round1(value: Double): Double = (value * 10.0).roundToInt() / 10.0
    private fun round2(value: Double): Double = (value * 100.0).roundToInt() / 100.0
    private fun round3(value: Double): Double = (value * 1000.0).roundToInt() / 1000.0

    companion object {
        private const val CACHE_TTL_MS = 120L
        private const val SENSOR_WAIT_MS = 200L
        private const val STEP_SENSOR_WAIT_MS = 850L
        private const val MOTION_BURST_MS = 160L
        private const val DEFAULT_STEP_GOAL = 10_000

        private const val ACTIVITY_PREFS_NAME = "scriptlet_activity_tracker"
        private const val KEY_DAY = "day_key"
        private const val KEY_DAY_ACCUMULATED = "day_accumulated_steps"
        private const val KEY_DAY_BASELINE_RAW = "day_baseline_raw"
        private const val KEY_PENDING_DETECTOR = "day_pending_detector"
        private const val KEY_LAST_RAW_STEPS = "last_raw_steps"
        private const val KEY_LAST_SAMPLE_MS = "last_sample_ms"
        private const val KEY_LAST_CADENCE = "last_cadence_spm"
        private const val KEY_DAILY_GOAL = "daily_step_goal"

        private val trackerLock = Any()
        private val registrationLock = Any()

        @Volatile
        private var continuousRegistered = false

        @Volatile
        private var liveStepCounterRaw: Long = -1L

        @Volatile
        private var stepListenerCallback: ((Int) -> Unit)? = null

        private var lastStepPulseMs = 0L
        private var accelWasAbovePeak = false

        private val sharedThread: HandlerThread by lazy {
            HandlerThread("ScriptletSensorThread").apply {
                isDaemon = true
                start()
            }
        }

        fun hasActivityPermission(context: Context): Boolean {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return true
            return ContextCompat.checkSelfPermission(
                context.applicationContext,
                Manifest.permission.ACTIVITY_RECOGNITION
            ) == PackageManager.PERMISSION_GRANTED
        }

        fun setOnStepChangedListener(listener: ((Int) -> Unit)?) {
            stepListenerCallback = listener
        }

        fun getCachedTodaySteps(context: Context): Int {
            val prefs = context.applicationContext.getSharedPreferences(ACTIVITY_PREFS_NAME, Context.MODE_PRIVATE)
            val savedDay = prefs.getString(KEY_DAY, "") ?: ""
            val todayKey = formatDayKey(System.currentTimeMillis())
            if (savedDay != todayKey) return 0
            val acc = prefs.getLong(KEY_DAY_ACCUMULATED, 0L).coerceAtLeast(0L)
            val base = prefs.getLong(KEY_DAY_BASELINE_RAW, -1L)
            val lastRaw = prefs.getLong(KEY_LAST_RAW_STEPS, -1L)
            val pending = prefs.getLong(KEY_PENDING_DETECTOR, 0L).coerceAtLeast(0L)
            val hw = if (base >= 0L && lastRaw >= base) lastRaw - base else 0L
            return (acc + hw + pending).toInt().coerceAtLeast(0)
        }

        fun ensureContinuousTracking(context: Context): Boolean {
            val appCtx = context.applicationContext
            if (!hasActivityPermission(appCtx)) return false
            if (continuousRegistered) return true

            synchronized(registrationLock) {
                if (continuousRegistered) return true
                val manager = appCtx.getSystemService(Context.SENSOR_SERVICE) as? SensorManager ?: return false
                val stepCounter = manager.getDefaultSensor(Sensor.TYPE_STEP_COUNTER)
                val stepDetector = manager.getDefaultSensor(Sensor.TYPE_STEP_DETECTOR)
                val accel = if (stepCounter == null && stepDetector == null) {
                    manager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
                } else {
                    null
                }
                if (stepCounter == null && stepDetector == null && accel == null) return false

                val handler = Handler(sharedThread.looper)
                val listener = object : SensorEventListener {
                    override fun onSensorChanged(event: SensorEvent?) {
                        val e = event ?: return
                        when (e.sensor.type) {
                            Sensor.TYPE_STEP_COUNTER -> {
                                val raw = e.values.firstOrNull()?.roundToInt()?.toLong()?.coerceAtLeast(0L) ?: return
                                onHardwareStepCounterValue(appCtx, raw)
                            }
                            Sensor.TYPE_STEP_DETECTOR -> {
                                onHardwareStepPulse(appCtx)
                            }
                            Sensor.TYPE_ACCELEROMETER -> {
                                val v = e.values
                                if (v.size >= 3) {
                                    val mag = sqrt((v[0] * v[0] + v[1] * v[1] + v[2] * v[2]).toDouble())
                                    val dynamic = abs(mag - SensorManager.GRAVITY_EARTH.toDouble())
                                    val nowMs = System.currentTimeMillis()
                                    if (dynamic > 2.4 && !accelWasAbovePeak && nowMs - lastStepPulseMs >= 320L) {
                                        accelWasAbovePeak = true
                                        onHardwareStepPulse(appCtx)
                                    } else if (dynamic < 1.0) {
                                        accelWasAbovePeak = false
                                    }
                                }
                            }
                        }
                    }

                    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
                }

                var anyOk = false
                if (stepCounter != null) {
                    anyOk = manager.registerListener(listener, stepCounter, SensorManager.SENSOR_DELAY_FASTEST, 0, handler) || anyOk
                }
                if (stepDetector != null) {
                    anyOk = manager.registerListener(listener, stepDetector, SensorManager.SENSOR_DELAY_FASTEST, 0, handler) || anyOk
                }
                if (accel != null) {
                    anyOk = manager.registerListener(listener, accel, SensorManager.SENSOR_DELAY_GAME, 0, handler) || anyOk
                }
                continuousRegistered = anyOk
                return anyOk
            }
        }

        private fun onHardwareStepCounterValue(context: Context, rawSteps: Long) {
            liveStepCounterRaw = rawSteps
            val nowMs = System.currentTimeMillis()
            val todayKey = formatDayKey(nowMs)
            val prefs = context.getSharedPreferences(ACTIVITY_PREFS_NAME, Context.MODE_PRIVATE)
            val updatedToday: Int

            synchronized(trackerLock) {
                val savedDay = prefs.getString(KEY_DAY, "") ?: ""
                var accumulated = prefs.getLong(KEY_DAY_ACCUMULATED, 0L).coerceAtLeast(0L)
                var baselineRaw = prefs.getLong(KEY_DAY_BASELINE_RAW, -1L)
                var pending = prefs.getLong(KEY_PENDING_DETECTOR, 0L).coerceAtLeast(0L)
                val lastRaw = prefs.getLong(KEY_LAST_RAW_STEPS, -1L)
                val lastMs = prefs.getLong(KEY_LAST_SAMPLE_MS, 0L)
                var cadence = prefs.getFloat(KEY_LAST_CADENCE, 0f).toDouble()

                val counterAdvanced = rawSteps > lastRaw
                var sampleMsToStore = lastMs
                if (savedDay != todayKey) {
                    accumulated = 0L
                    pending = 0L
                    baselineRaw = rawSteps
                    cadence = 0.0
                    sampleMsToStore = nowMs
                } else {
                    if (baselineRaw < 0L) {
                        baselineRaw = (rawSteps - pending).coerceAtLeast(0L)
                        pending = 0L
                        sampleMsToStore = nowMs
                    } else if (lastRaw >= 0L && rawSteps < lastRaw) {
                        accumulated += (lastRaw - baselineRaw).coerceAtLeast(0L)
                        baselineRaw = 0L
                        pending = 0L
                        sampleMsToStore = nowMs
                    } else if (lastRaw < 0L || counterAdvanced) {
                        if (lastRaw >= 0L && counterAdvanced && lastMs > 0L) {
                            val dtMs = nowMs - lastMs
                            val delta = rawSteps - lastRaw
                            if (dtMs in 400L..120_000L) {
                                cadence = ((delta * 60_000.0) / dtMs.toDouble()).coerceIn(10.0, 260.0)
                            }
                        }
                        pending = 0L
                        sampleMsToStore = nowMs
                    }
                }

                updatedToday = (accumulated + (rawSteps - baselineRaw).coerceAtLeast(0L) + pending)
                    .toInt()
                    .coerceAtLeast(0)

                prefs.edit()
                    .putString(KEY_DAY, todayKey)
                    .putLong(KEY_DAY_ACCUMULATED, accumulated)
                    .putLong(KEY_DAY_BASELINE_RAW, baselineRaw)
                    .putLong(KEY_PENDING_DETECTOR, pending)
                    .putLong(KEY_LAST_RAW_STEPS, rawSteps)
                    .putLong(KEY_LAST_SAMPLE_MS, sampleMsToStore)
                    .putFloat(KEY_LAST_CADENCE, cadence.toFloat())
                    .apply()
            }

            stepListenerCallback?.invoke(updatedToday)
        }

        private fun onHardwareStepPulse(context: Context) {
            val nowMs = System.currentTimeMillis()
            val dtMs = nowMs - lastStepPulseMs
            lastStepPulseMs = nowMs
            val todayKey = formatDayKey(nowMs)
            val prefs = context.getSharedPreferences(ACTIVITY_PREFS_NAME, Context.MODE_PRIVATE)
            val hasHwCounter = (context.getSystemService(Context.SENSOR_SERVICE) as? SensorManager)
                ?.getDefaultSensor(Sensor.TYPE_STEP_COUNTER) != null

            val updatedToday: Int
            synchronized(trackerLock) {
                val savedDay = prefs.getString(KEY_DAY, "") ?: ""
                var accumulated = prefs.getLong(KEY_DAY_ACCUMULATED, 0L).coerceAtLeast(0L)
                var baselineRaw = prefs.getLong(KEY_DAY_BASELINE_RAW, -1L)
                var pending = prefs.getLong(KEY_PENDING_DETECTOR, 0L).coerceAtLeast(0L)
                val lastRaw = prefs.getLong(KEY_LAST_RAW_STEPS, -1L)

                if (savedDay != todayKey) {
                    accumulated = 0L
                    pending = 0L
                    baselineRaw = if (lastRaw >= 0L) lastRaw else -1L
                }

                if (hasHwCounter) {
                    pending += 1L
                } else {
                    accumulated += 1L
                }

                val cadence = if (dtMs in 250L..3_000L) {
                    (60_000.0 / dtMs.toDouble()).coerceIn(20.0, 260.0)
                } else {
                    prefs.getFloat(KEY_LAST_CADENCE, 0f).toDouble()
                }

                val hwDelta = if (baselineRaw >= 0L && lastRaw >= baselineRaw) lastRaw - baselineRaw else 0L
                updatedToday = (accumulated + hwDelta + pending).toInt().coerceAtLeast(0)

                prefs.edit()
                    .putString(KEY_DAY, todayKey)
                    .putLong(KEY_DAY_ACCUMULATED, accumulated)
                    .putLong(KEY_DAY_BASELINE_RAW, baselineRaw)
                    .putLong(KEY_PENDING_DETECTOR, pending)
                    .putLong(KEY_LAST_SAMPLE_MS, nowMs)
                    .putFloat(KEY_LAST_CADENCE, cadence.toFloat())
                    .apply()
            }

            stepListenerCallback?.invoke(updatedToday)
        }

        private fun formatDayKey(epochMs: Long): String =
            SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date(epochMs))
    }
}
