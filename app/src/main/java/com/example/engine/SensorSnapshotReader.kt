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
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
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

class SensorSnapshotReader(
    private val context: Context
) {
    private val sensorManager: SensorManager? by lazy {
        context.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
    }

    private data class CachedReading(
        val timestampMs: Long,
        val values: FloatArray
    )

    private val cache = ConcurrentHashMap<Int, CachedReading>()

    fun readSensor(sensorType: Int): SensorReading {
        if (sensorType == Sensor.TYPE_STEP_COUNTER && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.ACTIVITY_RECOGNITION
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) return SensorReading(available = false)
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

        return try {
            val handler = Handler(sharedThread.looper)
            val registered = manager.registerListener(
                listener,
                sensor,
                SensorManager.SENSOR_DELAY_FASTEST,
                handler
            )
            if (!registered) {
                SensorReading(available = false)
            } else {
                latch.await(SENSOR_WAIT_MS, TimeUnit.MILLISECONDS)
                val result = captured ?: cached?.values
                if (result != null) {
                    cache[sensorType] = CachedReading(System.currentTimeMillis(), result.copyOf())
                    SensorReading(available = true, values = result)
                } else {
                    SensorReading(available = false)
                }
            }
        } catch (_: Throwable) {
            SensorReading(available = false)
        } finally {
            runCatching { manager.unregisterListener(listener) }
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

    private fun round2(value: Double): Double = (value * 100.0).roundToInt() / 100.0

    companion object {
        private const val CACHE_TTL_MS = 120L
        private const val SENSOR_WAIT_MS = 180L

        private val sharedThread: HandlerThread by lazy {
            HandlerThread("ScriptletSensorThread").apply {
                isDaemon = true
                start()
            }
        }
    }
}
