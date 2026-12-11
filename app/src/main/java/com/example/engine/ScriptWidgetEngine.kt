package com.example.engine

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.res.Configuration
import android.hardware.Sensor
import android.media.AudioManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.BatteryManager
import android.os.Build
import android.os.Environment
import android.os.PowerManager
import android.os.StatFs
import android.os.SystemClock
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.provider.Settings
import android.text.format.DateFormat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.OkHttpClient
import okhttp3.RequestBody.Companion.toRequestBody
import org.mozilla.javascript.Context as RhinoContext
import org.mozilla.javascript.ContextFactory
import org.mozilla.javascript.RhinoException
import org.mozilla.javascript.ScriptableObject
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.TimeUnit
import kotlin.math.roundToInt

class ScriptWidgetEngine(
    private val appContext: Context
) {
    private val sensorReader by lazy { SensorSnapshotReader(appContext) }
    private val jsonParser = Json {
        ignoreUnknownKeys = true
        isLenient = true
        coerceInputValues = true
    }

    private val httpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(8, TimeUnit.SECONDS)
            .readTimeout(10, TimeUnit.SECONDS)
            .writeTimeout(8, TimeUnit.SECONDS)
            .build()
    }

    private val previewHttpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(1_400, TimeUnit.MILLISECONDS)
            .readTimeout(1_400, TimeUnit.MILLISECONDS)
            .writeTimeout(1_400, TimeUnit.MILLISECONDS)
            .callTimeout(1_800, TimeUnit.MILLISECONDS)
            .build()
    }

    private class ScriptTimeoutException(message: String) : RuntimeException(message)

    private object AndroidRhinoContextFactory : ContextFactory() {
        override fun makeContext(): RhinoContext {
            val cx = super.makeContext()
            cx.optimizationLevel = -1
            cx.languageVersion = RhinoContext.VERSION_ES6
            cx.instructionObserverThreshold = 5_000
            return cx
        }

        override fun observeInstructionCount(cx: RhinoContext?, instructionCount: Int) {
            val startMs = cx?.getThreadLocal("start_ms") as? Long ?: return
            val limitMs = (cx.getThreadLocal("max_exec_ms") as? Long) ?: MAX_EXECUTION_MS
            if (System.currentTimeMillis() - startMs > limitMs) {
                throw ScriptTimeoutException("скрипт завис дольше ${limitMs}мс. проверь нет ли бесконечного цикла.")
            }
        }
    }

    @Volatile
    private var compiledPreamble: org.mozilla.javascript.Script? = null
    private val preambleCompileLock = Any()

    private fun getOrCompilePreamble(cx: RhinoContext): org.mozilla.javascript.Script {
        compiledPreamble?.let { return it }
        synchronized(preambleCompileLock) {
            compiledPreamble?.let { return it }
            val script = cx.compileString(SCRIPTABLE_PREAMBLE_JS, "scriptable_api.js", 1, null)
            compiledPreamble = script
            return script
        }
    }

    suspend fun execute(
        code: String,
        scriptId: Long = 0L,
        widgetFamily: WidgetFamily = WidgetFamily.MEDIUM,
        gridSize: WidgetGridSize = WidgetGridSize.fromFamily(widgetFamily),
        runsInWidget: Boolean = false,
        widgetParameter: String = "",
        widgetAction: String = "",
        previewMode: Boolean = false
    ): ScriptExecutionResult = withContext(Dispatchers.IO) {
        val startMs = System.currentTimeMillis()
        val logs = mutableListOf<ConsoleEntry>()
        val preprocessed = preprocessScriptableCode(code)

        var pass = runSinglePass(
            preprocessed = preprocessed,
            startMs = startMs,
            scriptId = scriptId,
            widgetFamily = widgetFamily,
            gridSize = gridSize.coerced,
            runsInWidget = runsInWidget,
            widgetParameter = widgetParameter,
            widgetAction = widgetAction,
            previewMode = previewMode,
            logs = logs
        )

        if (pass.error == null && pass.tapHandlerInvoked && widgetAction.isNotBlank()) {
            pass = runSinglePass(
                preprocessed = preprocessed,
                startMs = startMs,
                scriptId = scriptId,
                widgetFamily = widgetFamily,
                gridSize = gridSize.coerced,
                runsInWidget = runsInWidget,
                widgetParameter = widgetParameter,
                widgetAction = "",
                previewMode = previewMode,
                logs = logs
            )
        }

        val duration = (System.currentTimeMillis() - startMs).coerceAtLeast(1L)
        ScriptExecutionResult(
            widget = pass.widget,
            logs = logs.toList(),
            error = pass.error,
            durationMs = duration
        )
    }

    private data class PassOutcome(
        val widget: WidgetSpec?,
        val error: ScriptError?,
        val tapHandlerInvoked: Boolean
    )

    private fun runSinglePass(
        preprocessed: String,
        startMs: Long,
        scriptId: Long,
        widgetFamily: WidgetFamily,
        gridSize: WidgetGridSize,
        runsInWidget: Boolean,
        widgetParameter: String,
        widgetAction: String,
        previewMode: Boolean,
        logs: MutableList<ConsoleEntry>
    ): PassOutcome {
        val host = JsHostBridge(
            context = appContext,
            httpClient = if (previewMode) previewHttpClient else httpClient,
            sensorReader = sensorReader,
            scriptId = scriptId,
            runsInWidget = runsInWidget,
            logs = logs
        )

        var widgetSpec: WidgetSpec? = null
        var scriptError: ScriptError? = null

        val cx = AndroidRhinoContextFactory.enterContext()
        try {
            cx.putThreadLocal("start_ms", startMs)
            cx.putThreadLocal("max_exec_ms", if (previewMode) MAX_PREVIEW_EXECUTION_MS else MAX_EXECUTION_MS)
            val scope = cx.initStandardObjects()

            val wrappedHost = RhinoContext.javaToJS(host, scope)
            ScriptableObject.putProperty(scope, "__host", wrappedHost)

            val configJson = """
                var config = {
                    runsInWidget: $runsInWidget,
                    runsInApp: ${!runsInWidget},
                    widgetFamily: "${widgetFamily.name.lowercase()}",
                    widgetSize: "${gridSize.storageKey}",
                    widgetCols: ${gridSize.cols},
                    widgetRows: ${gridSize.rows},
                    widgetWidth: ${gridSize.logicalWidthDp.toInt()},
                    widgetHeight: ${gridSize.logicalHeightDp.toInt()}
                };
                var args = {
                    widgetParameter: ${escapeJsString(widgetParameter)},
                    action: ${escapeJsString(widgetAction)}
                };
            """.trimIndent()

            cx.evaluateString(scope, configJson, "config.js", 1, null)
            getOrCompilePreamble(cx).exec(cx, scope)
            cx.evaluateString(scope, preprocessed, "widget_script.js", 1, null)

            if (host.widgetJson == null) {
                cx.evaluateString(
                    scope,
                    """
                    (function() {
                        if (typeof __autoWidgetCandidate !== 'undefined' && __autoWidgetCandidate && typeof __autoWidgetCandidate.__toSpec === 'function') {
                            Script.setWidget(__autoWidgetCandidate);
                        } else if (typeof widget !== 'undefined' && widget && typeof widget.__toSpec === 'function') {
                            Script.setWidget(widget);
                        } else if (typeof w !== 'undefined' && w && typeof w.__toSpec === 'function') {
                            Script.setWidget(w);
                        }
                    })();
                    """.trimIndent(),
                    "auto_detect.js",
                    1,
                    null
                )
            }

            if (widgetAction.isNotBlank()) {
                cx.evaluateString(
                    scope,
                    """
                    (function() {
                        if (args.action && typeof __tapHandlers !== 'undefined' && typeof __tapHandlers[args.action] === 'function') {
                            __tapHandlers[args.action]();
                            __host.markTapHandlerInvoked();
                        }
                    })();
                    """.trimIndent(),
                    "tap_dispatch.js",
                    1,
                    null
                )
            }

            val rawJson = host.widgetJson
            if (!rawJson.isNullOrBlank()) {
                widgetSpec = jsonParser.decodeFromString(WidgetSpec.serializer(), rawJson)
            }
        } catch (e: ScriptTimeoutException) {
            scriptError = ScriptError(message = e.message ?: "таймаут выполнения")
        } catch (e: RhinoException) {
            val line = if (e.lineNumber() > 0) e.lineNumber() else null
            scriptError = ScriptError(
                message = e.details().ifBlank { e.message ?: "ошибка javascript" },
                lineNumber = line,
                lineSource = e.lineSource()?.takeIf { it.isNotBlank() }
            )
        } catch (e: Throwable) {
            val timeoutCause = generateSequence(e) { it.cause }.filterIsInstance<ScriptTimeoutException>().firstOrNull()
            scriptError = ScriptError(
                message = timeoutCause?.message ?: e.localizedMessage ?: "неожиданная ошибка скрипта"
            )
        } finally {
            RhinoContext.exit()
        }

        return PassOutcome(
            widget = widgetSpec,
            error = scriptError,
            tapHandlerInvoked = host.tapHandlerInvoked
        )
    }

    @Suppress("unused")
    class JsHostBridge(
        private val context: Context,
        private val httpClient: OkHttpClient,
        private val sensorReader: SensorSnapshotReader,
        private val scriptId: Long,
        private val runsInWidget: Boolean,
        private val logs: MutableList<ConsoleEntry>
    ) {
        @Volatile
        var widgetJson: String? = null
            private set

        @Volatile
        var tapHandlerInvoked: Boolean = false
            private set

        private val prefs by lazy {
            context.getSharedPreferences("scriptlet_storage_$scriptId", Context.MODE_PRIVATE)
        }

        fun setWidgetJson(json: String) {
            widgetJson = json
        }

        fun markTapHandlerInvoked() {
            tapHandlerInvoked = true
        }

        fun log(level: String, msg: String) {
            val consoleLevel = when (level) {
                "warn" -> ConsoleLevel.WARN
                "error" -> ConsoleLevel.ERROR
                else -> ConsoleLevel.INFO
            }
            if (logs.size < 200) {
                logs.add(ConsoleEntry(consoleLevel, msg))
            }
        }

        fun httpRequest(
            url: String,
            method: String,
            headersJson: String?,
            body: String?
        ): String {
            val builder = okhttp3.Request.Builder().url(url)
            if (!headersJson.isNullOrBlank()) {
                try {
                    val map = Json.decodeFromString<Map<String, String>>(headersJson)
                    map.forEach { (k, v) -> builder.addHeader(k, v) }
                } catch (_: Exception) {
                }
            }
            val upperMethod = method.uppercase()
            val reqBody = if (upperMethod in listOf("POST", "PUT", "PATCH")) {
                (body ?: "").toRequestBody("application/json; charset=utf-8".toMediaTypeOrNull())
            } else {
                null
            }
            builder.method(upperMethod, reqBody)

            httpClient.newCall(builder.build()).execute().use { response ->
                if (!response.isSuccessful) {
                    throw RuntimeException("HTTP ${response.code}: ${response.message} ($url)")
                }
                return response.body?.string() ?: ""
            }
        }

        fun getBatteryLevel(): Double {
            val intent = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
            val level = intent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
            val scale = intent?.getIntExtra(BatteryManager.EXTRA_SCALE, -1) ?: -1
            return if (level >= 0 && scale > 0) level.toDouble() / scale.toDouble() else 0.85
        }

        fun isCharging(): Boolean {
            val intent = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
            val status = intent?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
            return status == BatteryManager.BATTERY_STATUS_CHARGING ||
                status == BatteryManager.BATTERY_STATUS_FULL
        }

        fun batteryTemperature(): Double {
            val intent = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
            val tenths = intent?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) ?: 0
            return tenths / 10.0
        }

        fun batteryVoltage(): Int {
            val intent = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
            return intent?.getIntExtra(BatteryManager.EXTRA_VOLTAGE, 0) ?: 0
        }

        fun batteryHealth(): String {
            val intent = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
            return when (intent?.getIntExtra(BatteryManager.EXTRA_HEALTH, -1) ?: -1) {
                BatteryManager.BATTERY_HEALTH_GOOD -> "good"
                BatteryManager.BATTERY_HEALTH_OVERHEAT -> "overheat"
                BatteryManager.BATTERY_HEALTH_DEAD -> "dead"
                BatteryManager.BATTERY_HEALTH_OVER_VOLTAGE -> "overvoltage"
                BatteryManager.BATTERY_HEALTH_COLD -> "cold"
                else -> "unknown"
            }
        }

        fun chargePlug(): String {
            val intent = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
            return when (intent?.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) ?: 0) {
                BatteryManager.BATTERY_PLUGGED_AC -> "ac"
                BatteryManager.BATTERY_PLUGGED_USB -> "usb"
                BatteryManager.BATTERY_PLUGGED_WIRELESS -> "wireless"
                else -> "none"
            }
        }

        fun deviceModel(): String = "${Build.MANUFACTURER.replaceFirstChar { it.uppercase() }} ${Build.MODEL}"
        fun deviceBrand(): String = Build.BRAND ?: "Android"
        fun deviceHardware(): String = Build.HARDWARE ?: "unknown"
        fun sdkInt(): Int = Build.VERSION.SDK_INT
        fun systemName(): String = "Android"
        fun systemVersion(): String = Build.VERSION.RELEASE ?: "15"
        fun deviceName(): String = Build.DEVICE ?: "Android"

        fun isDarkMode(): Boolean {
            val nightMode = context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK
            return nightMode == Configuration.UI_MODE_NIGHT_YES
        }

        fun ramTotalMb(): Long {
            val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager ?: return 0L
            val info = ActivityManager.MemoryInfo()
            am.getMemoryInfo(info)
            return info.totalMem / (1024L * 1024L)
        }

        fun ramAvailableMb(): Long {
            val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager ?: return 0L
            val info = ActivityManager.MemoryInfo()
            am.getMemoryInfo(info)
            return info.availMem / (1024L * 1024L)
        }

        fun ramUsedPercent(): Int {
            val total = ramTotalMb()
            if (total <= 0L) return 0
            val avail = ramAvailableMb()
            return (((total - avail).toDouble() / total.toDouble()) * 100.0).roundToInt().coerceIn(0, 100)
        }

        fun storageTotalGb(): Double {
            val stat = StatFs(Environment.getDataDirectory().path)
            val bytes = stat.totalBytes
            return (bytes / (1024.0 * 1024.0 * 1024.0) * 10.0).roundToInt() / 10.0
        }

        fun storageFreeGb(): Double {
            val stat = StatFs(Environment.getDataDirectory().path)
            val bytes = stat.availableBytes
            return (bytes / (1024.0 * 1024.0 * 1024.0) * 10.0).roundToInt() / 10.0
        }

        fun storageUsedPercent(): Int {
            val stat = StatFs(Environment.getDataDirectory().path)
            val total = stat.totalBytes
            if (total <= 0L) return 0
            val used = total - stat.availableBytes
            return ((used.toDouble() / total.toDouble()) * 100.0).roundToInt().coerceIn(0, 100)
        }

        fun networkType(): String {
            val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return "unknown"
            val network = cm.activeNetwork ?: return "offline"
            val caps = cm.getNetworkCapabilities(network) ?: return "offline"
            return when {
                caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN) -> "vpn"
                caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "wifi"
                caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "cellular"
                caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> "ethernet"
                else -> "other"
            }
        }

        fun isOnline(): Boolean {
            val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return false
            val network = cm.activeNetwork ?: return false
            val caps = cm.getNetworkCapabilities(network) ?: return false
            return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
        }

        fun isMetered(): Boolean {
            val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return false
            return cm.isActiveNetworkMetered
        }

        fun screenWidth(): Int = context.resources.displayMetrics.widthPixels
        fun screenHeight(): Int = context.resources.displayMetrics.heightPixels
        fun screenDensity(): Float = context.resources.displayMetrics.density

        fun screenBrightness(): Double {
            val raw = runCatching {
                Settings.System.getInt(context.contentResolver, Settings.System.SCREEN_BRIGHTNESS, 128)
            }.getOrDefault(128)
            return ((raw.coerceIn(0, 255) / 255.0) * 100.0).roundToInt() / 100.0
        }

        fun mediaVolume(): Double {
            val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return 0.0
            val max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
            val cur = am.getStreamVolume(AudioManager.STREAM_MUSIC)
            return ((cur.toDouble() / max.toDouble()) * 100.0).roundToInt() / 100.0
        }

        fun isMuted(): Boolean {
            val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return false
            return am.ringerMode != AudioManager.RINGER_MODE_NORMAL ||
                am.getStreamVolume(AudioManager.STREAM_MUSIC) == 0
        }

        fun isPowerSaveMode(): Boolean {
            val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager ?: return false
            return pm.isPowerSaveMode
        }

        fun localeTag(): String = Locale.getDefault().toLanguageTag()
        fun languageCode(): String = Locale.getDefault().language
        fun countryCode(): String = Locale.getDefault().country
        fun timezoneId(): String = TimeZone.getDefault().id
        fun utcOffsetMinutes(): Int = TimeZone.getDefault().getOffset(System.currentTimeMillis()) / 60_000
        fun is24HourFormat(): Boolean = DateFormat.is24HourFormat(context)

        fun uptimeMs(): Long = SystemClock.elapsedRealtime()
        fun uptimeFormatted(): String {
            val totalSec = uptimeMs() / 1000L
            val days = totalSec / 86400L
            val hours = (totalSec % 86400L) / 3600L
            val mins = (totalSec % 3600L) / 60L
            return when {
                days > 0 -> "${days}д ${hours}ч"
                hours > 0 -> "${hours}ч ${mins}м"
                else -> "${mins}м"
            }
        }

        fun vibrate(ms: Long) {
            if (runsInWidget) return
            val duration = ms.coerceIn(10L, 400L)
            runCatching {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    val vm = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
                    vm?.defaultVibrator?.vibrate(
                        VibrationEffect.createOneShot(duration, VibrationEffect.DEFAULT_AMPLITUDE)
                    )
                } else {
                    @Suppress("DEPRECATION")
                    val vib = context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                        vib?.vibrate(VibrationEffect.createOneShot(duration, VibrationEffect.DEFAULT_AMPLITUDE))
                    } else {
                        @Suppress("DEPRECATION")
                        vib?.vibrate(duration)
                    }
                }
            }
        }

        // --- Real Time & Calendar Helpers ---
        fun currentEpochMs(): Long = System.currentTimeMillis()

        fun formatDate(epochMs: Long, pattern: String): String {
            val sdf = SimpleDateFormat(pattern.ifBlank { "HH:mm" }, Locale("ru"))
            return sdf.format(Date(epochMs))
        }

        fun dayOfYear(epochMs: Long): Int {
            val cal = Calendar.getInstance().apply { timeInMillis = epochMs }
            return cal.get(Calendar.DAY_OF_YEAR)
        }

        fun weekOfYear(epochMs: Long): Int {
            val cal = Calendar.getInstance().apply {
                firstDayOfWeek = Calendar.MONDAY
                timeInMillis = epochMs
            }
            return cal.get(Calendar.WEEK_OF_YEAR)
        }

        // --- Hardware Sensors ---
        fun readSensorJson(sensorKey: String): String {
            return when (sensorKey.lowercase()) {
                "accelerometer" -> formatTriple(sensorReader.readSensor(Sensor.TYPE_ACCELEROMETER))
                "linear_acceleration" -> formatTriple(sensorReader.readSensor(Sensor.TYPE_LINEAR_ACCELERATION))
                "gravity" -> formatTriple(sensorReader.readSensor(Sensor.TYPE_GRAVITY))
                "gyroscope" -> formatTriple(sensorReader.readSensor(Sensor.TYPE_GYROSCOPE))
                "magnetometer" -> {
                    val r = sensorReader.readSensor(Sensor.TYPE_MAGNETIC_FIELD)
                    val x = round2(r.x)
                    val y = round2(r.y)
                    val z = round2(r.z)
                    val uT = round2(r.magnitude)
                    """{"available":${r.available},"x":$x,"y":$y,"z":$z,"microTesla":$uT}"""
                }
                "compass", "orientation" -> {
                    val o = sensorReader.readOrientation()
                    """{"available":${o.available},"azimuth":${o.azimuth},"degrees":${o.azimuth},"pitch":${o.pitch},"roll":${o.roll},"direction":${escapeJsString(o.direction)}}"""
                }
                "light" -> {
                    val r = sensorReader.readSensor(Sensor.TYPE_LIGHT)
                    val lux = round2(r.x)
                    """{"available":${r.available},"lux":$lux}"""
                }
                "pressure" -> {
                    val r = sensorReader.readSensor(Sensor.TYPE_PRESSURE)
                    val hpa = round2(r.x)
                    val alt = if (r.available && r.x > 0.0) {
                        round2(android.hardware.SensorManager.getAltitude(android.hardware.SensorManager.PRESSURE_STANDARD_ATMOSPHERE, r.x.toFloat()).toDouble())
                    } else 0.0
                    """{"available":${r.available},"hpa":$hpa,"altitudeM":$alt}"""
                }
                "proximity" -> {
                    val r = sensorReader.readSensor(Sensor.TYPE_PROXIMITY)
                    val cm = round2(r.x)
                    val near = r.available && r.x < 5.0
                    """{"available":${r.available},"distanceCm":$cm,"near":$near}"""
                }
                "steps", "step_counter", "stepcounter" -> readActivityJson(includeMotion = false)
                "step_detector", "stepdetector" -> {
                    val perm = sensorReader.hasActivityPermission()
                    val present = sensorReader.hasStepDetectorSensor()
                    """{"available":${perm && present},"sensorPresent":$present,"permissionGranted":$perm}"""
                }
                "activity" -> readActivityJson(includeMotion = true)
                else -> """{"available":false}"""
            }
        }

        fun readActivityJson(includeMotion: Boolean = true): String {
            val s = sensorReader.readStepActivitySnapshot(includeMotionClassification = includeMotion)
            return buildString {
                append('{')
                append("\"available\":").append(s.available)
                append(",\"permissionGranted\":").append(s.permissionGranted)
                append(",\"sensorPresent\":").append(s.sensorPresent)
                append(",\"steps\":").append(s.sinceBootSteps)
                append(",\"today\":").append(s.todaySteps)
                append(",\"sinceBoot\":").append(s.sinceBootSteps)
                append(",\"goal\":").append(s.goal)
                append(",\"progress\":").append(s.progress)
                append(",\"percent\":").append(s.percent)
                append(",\"distanceMeters\":").append(s.distanceMeters)
                append(",\"distanceKm\":").append(s.distanceKm)
                append(",\"calories\":").append(s.calories)
                append(",\"activeMinutes\":").append(s.activeMinutes)
                append(",\"cadence\":").append(s.cadenceSpm)
                append(",\"state\":").append(escapeJsString(s.state))
                append(",\"stateName\":").append(escapeJsString(s.stateRu))
                append(",\"isMoving\":").append(s.isMoving)
                append(",\"motionIntensity\":").append(s.motionIntensity)
                append('}')
            }
        }

        fun hasActivityPermission(): Boolean = sensorReader.hasActivityPermission()

        fun activityGoal(newGoal: Double): Int {
            return if (newGoal > 0.0) {
                sensorReader.setDailyStepGoal(newGoal.roundToInt())
            } else {
                sensorReader.getDailyStepGoal()
            }
        }

        fun resetTodaySteps() {
            sensorReader.resetTodaySteps()
        }

        fun availableSensorsJson(): String {
            val keys = sensorReader.availableSensorKeys()
            return keys.joinToString(prefix = "[", postfix = "]") { escapeJsString(it) }
        }

        fun resolveIconSvg(name: String): String = WidgetIcons.resolveSvg(name)

        fun availableIconsJson(): String =
            WidgetIcons.availableNames.joinToString(prefix = "[", postfix = "]") { escapeJsString(it) }

        private fun formatTriple(r: SensorReading): String {
            return """{"available":${r.available},"x":${round2(r.x)},"y":${round2(r.y)},"z":${round2(r.z)},"magnitude":${round2(r.magnitude)}}"""
        }

        private fun round2(value: Double): Double = (value * 100.0).roundToInt() / 100.0

        fun storageGet(key: String): String? = prefs.getString(key, null)
        fun storageSet(key: String, value: String) {
            prefs.edit().putString(key, value).apply()
        }
        fun storageContains(key: String): Boolean = prefs.contains(key)
        fun storageRemove(key: String) {
            prefs.edit().remove(key).apply()
        }
    }

    companion object {
        private const val MAX_EXECUTION_MS = 8_000L
        private const val MAX_PREVIEW_EXECUTION_MS = 10_000L

        private fun escapeJsString(value: String): String {
            val sb = StringBuilder("\"")
            for (ch in value) {
                when (ch) {
                    '\\' -> sb.append("\\\\")
                    '"' -> sb.append("\\\"")
                    '\n' -> sb.append("\\n")
                    '\r' -> sb.append("\\r")
                    '\t' -> sb.append("\\t")
                    else -> sb.append(ch)
                }
            }
            sb.append('"')
            return sb.toString()
        }

        /**
         * Strips ES2017 `async` and `await` keywords outside string literals & comments
         * so iOS Scriptable snippets using `async/await` execute smoothly on Rhino ES6.
         */
        fun preprocessScriptableCode(source: String): String {
            val out = StringBuilder(source.length)
            var i = 0
            val n = source.length
            while (i < n) {
                val c = source[i]
                // Single-line comment
                if (c == '/' && i + 1 < n && source[i + 1] == '/') {
                    while (i < n && source[i] != '\n') {
                        out.append(source[i++])
                    }
                    continue
                }
                // Multi-line comment
                if (c == '/' && i + 1 < n && source[i + 1] == '*') {
                    out.append("/*")
                    i += 2
                    while (i < n) {
                        if (source[i] == '*' && i + 1 < n && source[i + 1] == '/') {
                            out.append("*/")
                            i += 2
                            break
                        }
                        out.append(source[i++])
                    }
                    continue
                }
                // String / template literals
                if (c == '\'' || c == '"' || c == '`') {
                    val quote = c
                    out.append(c)
                    i++
                    while (i < n) {
                        val sc = source[i]
                        out.append(sc)
                        i++
                        if (sc == '\\' && i < n) {
                            out.append(source[i])
                            i++
                        } else if (sc == quote) {
                            break
                        }
                    }
                    continue
                }
                // Identifier boundary check for async / await
                if ((c == 'a') && (i == 0 || !isIdentChar(source[i - 1]))) {
                    if (source.startsWith("async", i) && i + 5 < n && !isIdentChar(source[i + 5])) {
                        var j = i + 5
                        while (j < n && (source[j] == ' ' || source[j] == '\t')) j++
                        if (source.startsWith("function", j) || (j < n && (source[j] == '(' || isIdentStart(source[j])))) {
                            i = j
                            continue
                        }
                    }
                    if (source.startsWith("await", i) && i + 5 < n && !isIdentChar(source[i + 5])) {
                        var j = i + 5
                        while (j < n && (source[j] == ' ' || source[j] == '\t')) j++
                        i = j
                        continue
                    }
                }
                out.append(c)
                i++
            }
            return out.toString()
        }

        private fun isIdentStart(c: Char): Boolean = c.isLetter() || c == '_' || c == '$'
        private fun isIdentChar(c: Char): Boolean = c.isLetterOrDigit() || c == '_' || c == '$'

        private val SCRIPTABLE_PREAMBLE_JS = """
            var __autoWidgetCandidate = null;
            var __tapHandlers = {};
            var __tapCounter = 0;

            function __attachTapApi(proto) {
                proto.onTap = function(fn) {
                    if (typeof fn === "function") {
                        if (!this.action) this.action = "tap_" + (__tapCounter++);
                        __tapHandlers[this.action] = fn;
                        this._registeredFn = fn;
                    }
                    return this;
                };
            }

            function __resolveActionId(obj, proto) {
                if (typeof obj.onTap === "function" && obj.onTap !== proto.onTap && obj._registeredFn !== obj.onTap) {
                    if (!obj.action) obj.action = "tap_" + (__tapCounter++);
                    __tapHandlers[obj.action] = obj.onTap;
                    obj._registeredFn = obj.onTap;
                }
                return obj.action ? String(obj.action) : null;
            }

            function Color(hex, alpha) {
                if (typeof hex === "string") {
                    var h = hex.trim();
                    if (!h.startsWith("#")) h = "#" + h;
                    if (h.length === 4) {
                        h = "#" + h[1]+h[1] + h[2]+h[2] + h[3]+h[3];
                    }
                    if (alpha !== undefined && alpha !== null && alpha < 1 && h.length === 7) {
                        var a = Math.max(0, Math.min(255, Math.round(alpha * 255)));
                        var ah = a.toString(16).padStart(2, "0");
                        this.hex = "#" + ah + h.substring(1);
                    } else {
                        this.hex = h;
                    }
                } else {
                    this.hex = "#FFFFFF";
                }
            }
            Color.prototype.toString = function() { return this.hex; };
            Color.black = function() { return new Color("#000000"); };
            Color.white = function() { return new Color("#FFFFFF"); };
            Color.red = function() { return new Color("#EF4444"); };
            Color.green = function() { return new Color("#22C55E"); };
            Color.blue = function() { return new Color("#3B82F6"); };
            Color.cyan = function() { return new Color("#06B6D4"); };
            Color.yellow = function() { return new Color("#EAB308"); };
            Color.orange = function() { return new Color("#F97316"); };
            Color.purple = function() { return new Color("#A855F7"); };
            Color.gray = function() { return new Color("#64748B"); };
            Color.lightGray = function() { return new Color("#CBD5E1"); };
            Color.darkGray = function() { return new Color("#334155"); };
            Color.clear = function() { return new Color("#000000", 0); };
            Color.dynamic = function(lightColor, darkColor) {
                return __host.isDarkMode() ? (darkColor || lightColor) : (lightColor || darkColor);
            };

            function __resolveColor(c, fallback) {
                if (!c) return fallback;
                if (typeof c === "string") return new Color(c).hex;
                if (c.hex) return c.hex;
                return fallback;
            }

            function Font(size, weight, monospace) {
                this.size = size || 14;
                this.weight = weight || "regular";
                this.monospace = !!monospace;
            }
            Font.systemFont = function(size) { return new Font(size, "regular", false); };
            Font.boldSystemFont = function(size) { return new Font(size, "bold", false); };
            Font.semiboldSystemFont = function(size) { return new Font(size, "semibold", false); };
            Font.mediumSystemFont = function(size) { return new Font(size, "medium", false); };
            Font.lightSystemFont = function(size) { return new Font(size, "light", false); };
            Font.ultraLightSystemFont = function(size) { return new Font(size, "light", false); };
            Font.monospacedSystemFont = function(size) { return new Font(size, "regular", true); };
            Font.boldMonospacedSystemFont = function(size) { return new Font(size, "bold", true); };
            Font.headline = function() { return new Font(16, "semibold", false); };
            Font.subheadline = function() { return new Font(14, "medium", false); };
            Font.title = function() { return new Font(24, "bold", false); };
            Font.title2 = function() { return new Font(20, "bold", false); };
            Font.title3 = function() { return new Font(18, "semibold", false); };
            Font.largeTitle = function() { return new Font(30, "bold", false); };
            Font.body = function() { return new Font(15, "regular", false); };
            Font.caption1 = function() { return new Font(12, "regular", false); };
            Font.caption2 = function() { return new Font(11, "regular", false); };
            Font.footnote = function() { return new Font(12, "medium", false); };

            function LinearGradient() {
                this.colors = [];
                this.locations = [];
                this.startPoint = { x: 0, y: 0 };
                this.endPoint = { x: 1, y: 1 };
            }
            LinearGradient.prototype.__toSpec = function() {
                var dx = (this.endPoint ? this.endPoint.x : 1) - (this.startPoint ? this.startPoint.x : 0);
                var dy = (this.endPoint ? this.endPoint.y : 1) - (this.startPoint ? this.startPoint.y : 0);
                var angle = Math.atan2(dy, dx) * (180 / Math.PI);
                return {
                    colors: (this.colors || []).map(function(c) { return __resolveColor(c, "#0F172A"); }),
                    locations: this.locations || [],
                    angleDegrees: isFinite(angle) ? angle : 135
                };
            };

            function WidgetText(text) {
                this.text = text === undefined || text === null ? "" : String(text);
                this.font = Font.systemFont(14);
                this.textColor = new Color("#F8FAFC");
                this.textOpacity = 1.0;
                this.lineLimit = 0;
                this.minimumScaleFactor = 1.0;
                this._align = "left";
                this.url = null;
                this.action = null;
            }
            __attachTapApi(WidgetText.prototype);
            WidgetText.prototype.leftAlignText = function() { this._align = "left"; return this; };
            WidgetText.prototype.centerAlignText = function() { this._align = "center"; return this; };
            WidgetText.prototype.rightAlignText = function() { this._align = "right"; return this; };
            WidgetText.prototype.__toSpec = function() {
                var f = this.font || Font.systemFont(14);
                return {
                    type: "text",
                    text: String(this.text),
                    fontSize: Number(f.size) || 14,
                    fontWeight: String(f.weight || "regular"),
                    isMonospace: !!f.monospace,
                    textColor: __resolveColor(this.textColor, "#F8FAFC"),
                    textOpacity: Number(this.textOpacity !== undefined ? this.textOpacity : 1.0),
                    lineLimit: Number(this.lineLimit) || 0,
                    align: this._align || "left",
                    url: this.url || null,
                    actionId: __resolveActionId(this, WidgetText.prototype)
                };
            };

            function WidgetDate(date) {
                this.date = date instanceof Date ? date : new Date();
                this.font = Font.mediumSystemFont(14);
                this.textColor = new Color("#F8FAFC");
                this.textOpacity = 1.0;
                this._style = "time";
                this._align = "left";
            }
            WidgetDate.prototype.applyTimeStyle = function() { this._style = "time"; return this; };
            WidgetDate.prototype.applyDateStyle = function() { this._style = "date"; return this; };
            WidgetDate.prototype.applyRelativeStyle = function() { this._style = "relative"; return this; };
            WidgetDate.prototype.applyTimerStyle = function() { this._style = "timer"; return this; };
            WidgetDate.prototype.applyOffsetStyle = function() { this._style = "offset"; return this; };
            WidgetDate.prototype.leftAlignText = function() { this._align = "left"; return this; };
            WidgetDate.prototype.centerAlignText = function() { this._align = "center"; return this; };
            WidgetDate.prototype.rightAlignText = function() { this._align = "right"; return this; };
            WidgetDate.prototype.__toSpec = function() {
                var f = this.font || Font.mediumSystemFont(14);
                var ms = (this.date && typeof this.date.getTime === "function") ? this.date.getTime() : Date.now();
                return {
                    type: "date",
                    epochMillis: Math.round(ms),
                    style: this._style || "time",
                    fontSize: Number(f.size) || 14,
                    fontWeight: String(f.weight || "medium"),
                    isMonospace: !!f.monospace,
                    textColor: __resolveColor(this.textColor, "#F8FAFC"),
                    textOpacity: Number(this.textOpacity !== undefined ? this.textOpacity : 1.0),
                    align: this._align || "left"
                };
            };

            function WidgetSpacer(length) {
                this.length = (length !== undefined && length !== null) ? Number(length) : null;
            }
            WidgetSpacer.prototype.__toSpec = function() {
                return { type: "spacer", length: this.length };
            };

            function WidgetProgress(value, max) {
                this.value = Number(value) || 0;
                this.max = (max !== undefined && max !== null) ? Number(max) : 100;
                this.color = new Color("#38BDF8");
                this.trackColor = new Color("#1E293B");
                this.height = 6;
            }
            WidgetProgress.prototype.__toSpec = function() {
                return {
                    type: "progress",
                    value: this.value,
                    max: this.max,
                    color: __resolveColor(this.color, "#38BDF8"),
                    trackColor: __resolveColor(this.trackColor, "#1E293B"),
                    height: Number(this.height) || 6
                };
            };

            function WidgetChip(text, bgColor, textColor) {
                this.text = String(text || "");
                this.backgroundColor = bgColor || new Color("#1E293B");
                this.textColor = textColor || new Color("#38BDF8");
                this.fontSize = 11;
                this.url = null;
                this.action = null;
            }
            __attachTapApi(WidgetChip.prototype);
            WidgetChip.prototype.__toSpec = function() {
                return {
                    type: "chip",
                    text: this.text,
                    backgroundColor: __resolveColor(this.backgroundColor, "#1E293B"),
                    textColor: __resolveColor(this.textColor, "#38BDF8"),
                    fontSize: Number(this.fontSize) || 11,
                    url: this.url || null,
                    actionId: __resolveActionId(this, WidgetChip.prototype)
                };
            };

            function WidgetButton(text, extra) {
                this.text = text === undefined || text === null ? "" : String(text);
                this.backgroundColor = new Color("#007AFF");
                this.textColor = new Color("#FFFFFF");
                this.borderColor = null;
                this.borderWidth = 0;
                this.cornerRadius = 10;
                this.font = Font.semiboldSystemFont(13);
                this.paddingHorizontal = 12;
                this.paddingVertical = 7;
                this.fillWidth = false;
                this.url = null;
                this.action = null;

                if (typeof extra === "function") {
                    this.onTap(extra);
                } else if (typeof extra === "string") {
                    if (extra.indexOf("://") >= 0) {
                        this.url = extra;
                    } else {
                        this.action = extra;
                    }
                } else if (extra && typeof extra === "object") {
                    if (extra.backgroundColor) this.backgroundColor = extra.backgroundColor;
                    if (extra.bgColor) this.backgroundColor = extra.bgColor;
                    if (extra.textColor) this.textColor = extra.textColor;
                    if (extra.borderColor) this.borderColor = extra.borderColor;
                    if (extra.borderWidth !== undefined) this.borderWidth = Number(extra.borderWidth) || 0;
                    if (extra.cornerRadius !== undefined) this.cornerRadius = Number(extra.cornerRadius) || 0;
                    if (extra.fillWidth !== undefined) this.fillWidth = !!extra.fillWidth;
                    if (extra.url) this.url = String(extra.url);
                    if (extra.action) this.action = String(extra.action);
                    if (typeof extra.onTap === "function") this.onTap(extra.onTap);
                }
            }
            __attachTapApi(WidgetButton.prototype);
            WidgetButton.prototype.setPadding = function(v, h) {
                this.paddingVertical = Number(v) || 0;
                this.paddingHorizontal = Number(h !== undefined ? h : v) || 0;
                return this;
            };
            WidgetButton.prototype.fullWidth = function() { this.fillWidth = true; return this; };
            WidgetButton.prototype.__toSpec = function() {
                var f = this.font || Font.semiboldSystemFont(13);
                return {
                    type: "button",
                    text: String(this.text),
                    backgroundColor: __resolveColor(this.backgroundColor, "#007AFF"),
                    textColor: __resolveColor(this.textColor, "#FFFFFF"),
                    borderColor: this.borderColor ? __resolveColor(this.borderColor, null) : null,
                    borderWidth: Number(this.borderWidth) || 0,
                    cornerRadius: Number(this.cornerRadius !== undefined ? this.cornerRadius : 10),
                    fontSize: Number(f.size) || 13,
                    fontWeight: String(f.weight || "semibold"),
                    paddingHorizontal: Number(this.paddingHorizontal !== undefined ? this.paddingHorizontal : 12),
                    paddingVertical: Number(this.paddingVertical !== undefined ? this.paddingVertical : 7),
                    fillWidth: !!this.fillWidth,
                    url: this.url || null,
                    actionId: __resolveActionId(this, WidgetButton.prototype)
                };
            };

            function WidgetDivider(color, thickness) {
                this.color = color || new Color("#334155");
                this.thickness = thickness || 1;
            }
            WidgetDivider.prototype.__toSpec = function() {
                return {
                    type: "divider",
                    color: __resolveColor(this.color, "#334155"),
                    thickness: Number(this.thickness) || 1
                };
            };

            function WidgetSvg(svgOrMarkup, w, h, iconName) {
                this.svg = svgOrMarkup ? String(svgOrMarkup) : "";
                this.iconName = iconName ? String(iconName) : null;
                this.width = (w !== undefined && w !== null) ? Number(w) : 28;
                this.height = (h !== undefined && h !== null) ? Number(h) : this.width;
                this.tintColor = null;
                this.color = null;
                this.backgroundColor = null;
                this.cornerRadius = 0;
                this.url = null;
                this.action = null;
            }
            __attachTapApi(WidgetSvg.prototype);
            WidgetSvg.prototype.setSize = function(w, h) {
                this.width = Number(w) || 28;
                this.height = Number(h !== undefined ? h : w) || this.width;
                return this;
            };
            WidgetSvg.prototype.__toSpec = function() {
                var w = Number(this.width) || 28;
                var h = Number(this.height) || w;
                var tintSrc = this.tintColor || this.color;
                var tint = tintSrc ? __resolveColor(tintSrc, null) : null;
                return {
                    type: "svg",
                    svg: String(this.svg || ""),
                    iconName: this.iconName || null,
                    width: Math.max(8, Math.min(360, w)),
                    height: Math.max(8, Math.min(360, h)),
                    tintColor: tint,
                    cornerRadius: Number(this.cornerRadius) || 0,
                    backgroundColor: this.backgroundColor ? __resolveColor(this.backgroundColor, null) : null,
                    url: this.url || null,
                    actionId: __resolveActionId(this, WidgetSvg.prototype)
                };
            };

            function __createSvgNode(markup, w, h) {
                var defW = (w !== undefined && w !== null) ? Number(w) : 44;
                var defH = (h !== undefined && h !== null) ? Number(h) : defW;
                return new WidgetSvg(markup, defW, defH, null);
            }

            function __createIconNode(name, colorOrSize, sizeOpt) {
                var sz = 24;
                var col = null;
                if (typeof colorOrSize === "number") {
                    sz = colorOrSize;
                } else if (colorOrSize !== undefined && colorOrSize !== null) {
                    col = colorOrSize;
                    if (typeof sizeOpt === "number") sz = sizeOpt;
                } else if (typeof sizeOpt === "number") {
                    sz = sizeOpt;
                }
                var n = new WidgetSvg("", sz, sz, String(name || "sparkle"));
                if (col) n.tintColor = col;
                return n;
            }

            var Svg = {
                icon: function(name) { return String(__host.resolveIconSvg(String(name || ""))); },
                icons: function() { return JSON.parse(String(__host.availableIconsJson())); }
            };

            function WidgetScroll() {
                this.maxHeight = null;
                this.weight = 0;
                this.spacing = 4;
                this.backgroundColor = null;
                this.cornerRadius = 0;
                this.borderWidth = 0;
                this.borderColor = null;
                this._padding = { top: 0, leading: 0, bottom: 0, trailing: 0 };
                this._children = [];
            }
            WidgetScroll.prototype.setPadding = function(top, leading, bottom, trailing) {
                this._padding = {
                    top: Number(top) || 0,
                    leading: Number(leading !== undefined ? leading : top) || 0,
                    bottom: Number(bottom !== undefined ? bottom : top) || 0,
                    trailing: Number(trailing !== undefined ? trailing : (leading !== undefined ? leading : top)) || 0
                };
                return this;
            };
            WidgetScroll.prototype.addText = function(t) { var n = new WidgetText(t); this._children.push(n); return n; };
            WidgetScroll.prototype.addDate = function(d) { var n = new WidgetDate(d); this._children.push(n); return n; };
            WidgetScroll.prototype.addSpacer = function(len) { var n = new WidgetSpacer(len); this._children.push(n); return n; };
            WidgetScroll.prototype.addStack = function() { var n = new WidgetStack(); this._children.push(n); return n; };
            WidgetScroll.prototype.addProgress = function(val, max) { var n = new WidgetProgress(val, max); this._children.push(n); return n; };
            WidgetScroll.prototype.addChip = function(t, bg, tc) { var n = new WidgetChip(t, bg, tc); this._children.push(n); return n; };
            WidgetScroll.prototype.addButton = function(t, extra) { var n = new WidgetButton(t, extra); this._children.push(n); return n; };
            WidgetScroll.prototype.addDivider = function(c, th) { var n = new WidgetDivider(c, th); this._children.push(n); return n; };
            WidgetScroll.prototype.addSvg = function(svg, w, h) { var n = __createSvgNode(svg, w, h); this._children.push(n); return n; };
            WidgetScroll.prototype.addIcon = function(name, c, sz) { var n = __createIconNode(name, c, sz); this._children.push(n); return n; };
            WidgetScroll.prototype.__toSpec = function() {
                return {
                    type: "scroll",
                    maxHeight: (this.maxHeight !== undefined && this.maxHeight !== null) ? Number(this.maxHeight) : null,
                    weight: Number(this.weight) || 0,
                    spacing: Number(this.spacing) || 0,
                    backgroundColor: this.backgroundColor ? __resolveColor(this.backgroundColor, null) : null,
                    cornerRadius: Number(this.cornerRadius) || 0,
                    borderWidth: Number(this.borderWidth) || 0,
                    borderColor: this.borderColor ? __resolveColor(this.borderColor, null) : null,
                    padding: this._padding,
                    children: this._children.map(function(c) { return c.__toSpec(); })
                };
            };

            function WidgetPage(title) {
                this.title = (title !== undefined && title !== null) ? String(title) : "";
                this.backgroundColor = null;
                this._padding = null;
                this.spacing = null;
                this._children = [];
            }
            WidgetPage.prototype.setPadding = function(top, leading, bottom, trailing) {
                this._padding = {
                    top: Number(top) || 0,
                    leading: Number(leading !== undefined ? leading : top) || 0,
                    bottom: Number(bottom !== undefined ? bottom : top) || 0,
                    trailing: Number(trailing !== undefined ? trailing : (leading !== undefined ? leading : top)) || 0
                };
                return this;
            };
            WidgetPage.prototype.addText = function(t) { var n = new WidgetText(t); this._children.push(n); return n; };
            WidgetPage.prototype.addDate = function(d) { var n = new WidgetDate(d); this._children.push(n); return n; };
            WidgetPage.prototype.addSpacer = function(len) { var n = new WidgetSpacer(len); this._children.push(n); return n; };
            WidgetPage.prototype.addStack = function() { var n = new WidgetStack(); this._children.push(n); return n; };
            WidgetPage.prototype.addProgress = function(val, max) { var n = new WidgetProgress(val, max); this._children.push(n); return n; };
            WidgetPage.prototype.addChip = function(t, bg, tc) { var n = new WidgetChip(t, bg, tc); this._children.push(n); return n; };
            WidgetPage.prototype.addButton = function(t, extra) { var n = new WidgetButton(t, extra); this._children.push(n); return n; };
            WidgetPage.prototype.addDivider = function(c, th) { var n = new WidgetDivider(c, th); this._children.push(n); return n; };
            WidgetPage.prototype.addSvg = function(svg, w, h) { var n = __createSvgNode(svg, w, h); this._children.push(n); return n; };
            WidgetPage.prototype.addIcon = function(name, c, sz) { var n = __createIconNode(name, c, sz); this._children.push(n); return n; };
            WidgetPage.prototype.addScroll = function() { var n = new WidgetScroll(); this._children.push(n); return n; };
            WidgetPage.prototype.__toSpec = function() {
                return {
                    title: String(this.title || ""),
                    backgroundColor: this.backgroundColor ? __resolveColor(this.backgroundColor, null) : null,
                    padding: this._padding,
                    spacing: (this.spacing !== undefined && this.spacing !== null) ? Number(this.spacing) : null,
                    children: this._children.map(function(c) { return c.__toSpec(); })
                };
            };

            function WidgetStack() {
                this._axis = "horizontal";
                this._align = "center";
                this.spacing = 6;
                this.backgroundColor = null;
                this.cornerRadius = 0;
                this.borderWidth = 0;
                this.borderColor = null;
                this._padding = { top: 0, leading: 0, bottom: 0, trailing: 0 };
                this.url = null;
                this.action = null;
                this.weight = 0;
                this._children = [];
            }
            __attachTapApi(WidgetStack.prototype);
            WidgetStack.prototype.layoutHorizontally = function() { this._axis = "horizontal"; return this; };
            WidgetStack.prototype.layoutVertically = function() { this._axis = "vertical"; return this; };
            WidgetStack.prototype.topAlignContent = function() { this._align = "top"; return this; };
            WidgetStack.prototype.centerAlignContent = function() { this._align = "center"; return this; };
            WidgetStack.prototype.bottomAlignContent = function() { this._align = "bottom"; return this; };
            WidgetStack.prototype.setPadding = function(top, leading, bottom, trailing) {
                this._padding = {
                    top: Number(top) || 0,
                    leading: Number(leading !== undefined ? leading : top) || 0,
                    bottom: Number(bottom !== undefined ? bottom : top) || 0,
                    trailing: Number(trailing !== undefined ? trailing : (leading !== undefined ? leading : top)) || 0
                };
                return this;
            };
            WidgetStack.prototype.addText = function(t) { var n = new WidgetText(t); this._children.push(n); return n; };
            WidgetStack.prototype.addDate = function(d) { var n = new WidgetDate(d); this._children.push(n); return n; };
            WidgetStack.prototype.addSpacer = function(len) { var n = new WidgetSpacer(len); this._children.push(n); return n; };
            WidgetStack.prototype.addStack = function() { var n = new WidgetStack(); this._children.push(n); return n; };
            WidgetStack.prototype.addProgress = function(val, max) { var n = new WidgetProgress(val, max); this._children.push(n); return n; };
            WidgetStack.prototype.addChip = function(t, bg, tc) { var n = new WidgetChip(t, bg, tc); this._children.push(n); return n; };
            WidgetStack.prototype.addButton = function(t, extra) { var n = new WidgetButton(t, extra); this._children.push(n); return n; };
            WidgetStack.prototype.addDivider = function(c, th) { var n = new WidgetDivider(c, th); this._children.push(n); return n; };
            WidgetStack.prototype.addSvg = function(svg, w, h) { var n = __createSvgNode(svg, w, h); this._children.push(n); return n; };
            WidgetStack.prototype.addIcon = function(name, c, sz) { var n = __createIconNode(name, c, sz); this._children.push(n); return n; };
            WidgetStack.prototype.addScroll = function() { var n = new WidgetScroll(); this._children.push(n); return n; };
            WidgetStack.prototype.__toSpec = function() {
                return {
                    type: "stack",
                    axis: this._axis,
                    alignContent: this._align,
                    spacing: Number(this.spacing) || 0,
                    backgroundColor: this.backgroundColor ? __resolveColor(this.backgroundColor, null) : null,
                    cornerRadius: Number(this.cornerRadius) || 0,
                    borderWidth: Number(this.borderWidth) || 0,
                    borderColor: this.borderColor ? __resolveColor(this.borderColor, null) : null,
                    padding: this._padding,
                    url: this.url || null,
                    actionId: __resolveActionId(this, WidgetStack.prototype),
                    weight: Number(this.weight) || 0,
                    children: this._children.map(function(c) { return c.__toSpec(); })
                };
            };

            function ListWidget() {
                this.backgroundColor = new Color("#0F172A");
                this.backgroundGradient = null;
                this._padding = { top: 14, leading: 14, bottom: 14, trailing: 14 };
                this.url = null;
                this.refreshAfterDate = null;
                this.spacing = 4;
                this.paged = false;
                this.scrollable = false;
                this.overflow = null;
                this.showPageBar = true;
                this._pages = [];
                this._children = [];
                __autoWidgetCandidate = this;
            }
            ListWidget.prototype.setPadding = function(top, leading, bottom, trailing) {
                this._padding = {
                    top: Number(top) || 0,
                    leading: Number(leading !== undefined ? leading : top) || 0,
                    bottom: Number(bottom !== undefined ? bottom : top) || 0,
                    trailing: Number(trailing !== undefined ? trailing : (leading !== undefined ? leading : top)) || 0
                };
                return this;
            };
            ListWidget.prototype.enablePaging = function(flag) {
                this.paged = (flag === undefined ? true : !!flag);
                return this;
            };
            ListWidget.prototype.enableScrolling = function(flag) {
                this.scrollable = (flag === undefined ? true : !!flag);
                return this;
            };
            ListWidget.prototype.addPage = function(title) {
                var p = new WidgetPage(title);
                this._pages.push(p);
                return p;
            };
            ListWidget.prototype.addText = function(t) { var n = new WidgetText(t); this._children.push(n); return n; };
            ListWidget.prototype.addDate = function(d) { var n = new WidgetDate(d); this._children.push(n); return n; };
            ListWidget.prototype.addSpacer = function(len) { var n = new WidgetSpacer(len); this._children.push(n); return n; };
            ListWidget.prototype.addStack = function() { var n = new WidgetStack(); this._children.push(n); return n; };
            ListWidget.prototype.addProgress = function(val, max) { var n = new WidgetProgress(val, max); this._children.push(n); return n; };
            ListWidget.prototype.addChip = function(t, bg, tc) { var n = new WidgetChip(t, bg, tc); this._children.push(n); return n; };
            ListWidget.prototype.addButton = function(t, extra) { var n = new WidgetButton(t, extra); this._children.push(n); return n; };
            ListWidget.prototype.addDivider = function(c, th) { var n = new WidgetDivider(c, th); this._children.push(n); return n; };
            ListWidget.prototype.addSvg = function(svg, w, h) { var n = __createSvgNode(svg, w, h); this._children.push(n); return n; };
            ListWidget.prototype.addIcon = function(name, c, sz) { var n = __createIconNode(name, c, sz); this._children.push(n); return n; };
            ListWidget.prototype.addScroll = function() { var n = new WidgetScroll(); this._children.push(n); return n; };
            ListWidget.prototype.__toSpec = function() {
                var refreshMins = null;
                if (this.refreshAfterDate instanceof Date) {
                    refreshMins = Math.max(15, Math.round((this.refreshAfterDate.getTime() - Date.now()) / 60000));
                }
                var resolvedOverflow = "auto";
                if (this.overflow === "pages" || this.paged) {
                    resolvedOverflow = "pages";
                } else if (this.overflow === "scroll" || this.scrollable) {
                    resolvedOverflow = "scroll";
                }
                return {
                    backgroundColor: this.backgroundColor ? __resolveColor(this.backgroundColor, "#0F172A") : null,
                    backgroundGradient: this.backgroundGradient && this.backgroundGradient.__toSpec ? this.backgroundGradient.__toSpec() : null,
                    padding: this._padding,
                    url: this.url || null,
                    refreshAfterMinutes: refreshMins,
                    spacing: Number(this.spacing) || 0,
                    overflowMode: resolvedOverflow,
                    showPageBar: this.showPageBar !== false,
                    pages: this._pages.map(function(p) { return p.__toSpec(); }),
                    children: this._children.map(function(c) { return c.__toSpec(); })
                };
            };

            function Request(url) {
                this.url = String(url);
                this.method = "GET";
                this.headers = {};
                this.body = null;
                this.timeoutInterval = 10;
            }
            Request.prototype.loadString = function() {
                var hJson = JSON.stringify(this.headers || {});
                var b = this.body !== null && this.body !== undefined ? (typeof this.body === "string" ? this.body : JSON.stringify(this.body)) : null;
                return String(__host.httpRequest(this.url, this.method || "GET", hJson, b));
            };
            Request.prototype.loadJSON = function() {
                var text = this.loadString();
                return JSON.parse(text);
            };

            function __parseTimeTarget(target) {
                if (target instanceof Date) return target.getTime();
                if (typeof target === "number" && isFinite(target)) {
                    return target < 100000000000 ? Math.round(target * 1000) : Math.round(target);
                }
                if (typeof target === "string") {
                    var s = target.trim();
                    var m = /^(\d{1,2}):(\d{2})(?::(\d{2}))?$/.exec(s);
                    if (m) {
                        var now = new Date();
                        now.setHours(Number(m[1]), Number(m[2]), m[3] ? Number(m[3]) : 0, 0);
                        return now.getTime();
                    }
                    var parsed = Date.parse(s);
                    if (!isNaN(parsed)) return parsed;
                }
                return Date.now();
            }

            function __pad2(n) {
                var v = Math.floor(Math.abs(n));
                return v < 10 ? "0" + v : String(v);
            }

            function __breakdownMs(diffMs) {
                var passed = diffMs < 0;
                var absMs = Math.abs(diffMs);
                var totalSeconds = Math.floor(absMs / 1000);
                var days = Math.floor(totalSeconds / 86400);
                var hours = Math.floor((totalSeconds % 86400) / 3600);
                var minutes = Math.floor((totalSeconds % 3600) / 60);
                var seconds = totalSeconds % 60;
                var totalMinutes = Math.floor(totalSeconds / 60);
                var totalHours = Math.floor(totalSeconds / 3600);
                var formatted = (days > 0 ? days + "д " : "") + __pad2(days > 0 ? hours : totalHours) + ":" + __pad2(minutes) + ":" + __pad2(seconds);
                return {
                    ms: diffMs,
                    absMs: absMs,
                    totalSeconds: totalSeconds,
                    totalMinutes: totalMinutes,
                    totalHours: totalHours,
                    days: days,
                    hours: hours,
                    minutes: minutes,
                    seconds: seconds,
                    passed: passed,
                    formatted: formatted
                };
            }

            var Time = {
                now: function() { return Date.now(); },
                unix: function() { return Math.floor(Date.now() / 1000); },
                date: function() { return new Date(); },
                hours: function() { return new Date().getHours(); },
                minutes: function() { return new Date().getMinutes(); },
                seconds: function() { return new Date().getSeconds(); },
                millis: function() { return new Date().getMilliseconds(); },
                day: function() { return new Date().getDate(); },
                month: function() { return new Date().getMonth() + 1; },
                year: function() { return new Date().getFullYear(); },
                weekday: function() { var d = new Date().getDay(); return d === 0 ? 7 : d; },
                weekdayName: function() {
                    var names = ["воскресенье", "понедельник", "вторник", "среда", "четверг", "пятница", "суббота"];
                    return names[new Date().getDay()];
                },
                weekdayShort: function() {
                    var names = ["вс", "пн", "вт", "ср", "чт", "пт", "сб"];
                    return names[new Date().getDay()];
                },
                monthName: function() {
                    var names = ["январь", "февраль", "март", "апрель", "май", "июнь", "июль", "август", "сентябрь", "октябрь", "ноябрь", "декабрь"];
                    return names[new Date().getMonth()];
                },
                dayOfYear: function(d) {
                    var ms = d !== undefined ? __parseTimeTarget(d) : Date.now();
                    return Number(__host.dayOfYear(ms));
                },
                weekOfYear: function(d) {
                    var ms = d !== undefined ? __parseTimeTarget(d) : Date.now();
                    return Number(__host.weekOfYear(ms));
                },
                isWeekend: function(d) {
                    var dt = d !== undefined ? new Date(__parseTimeTarget(d)) : new Date();
                    var wd = dt.getDay();
                    return wd === 0 || wd === 6;
                },
                format: function(pattern, target) {
                    var ms = target !== undefined ? __parseTimeTarget(target) : Date.now();
                    return String(__host.formatDate(Math.round(ms), pattern ? String(pattern) : "HH:mm"));
                },
                formatDuration: function(msOrSeconds, isSeconds) {
                    var ms = Number(msOrSeconds) || 0;
                    if (isSeconds) ms = ms * 1000;
                    return __breakdownMs(ms).formatted;
                },
                parseTimeToday: function(hhmm) { return __parseTimeTarget(String(hhmm || "00:00")); },
                since: function(target) {
                    var tMs = __parseTimeTarget(target);
                    return __breakdownMs(Math.max(0, Date.now() - tMs));
                },
                until: function(target) {
                    var tMs = __parseTimeTarget(target);
                    return __breakdownMs(tMs - Date.now());
                },
                diff: function(a, b) {
                    var msA = __parseTimeTarget(a);
                    var msB = b !== undefined ? __parseTimeTarget(b) : Date.now();
                    return __breakdownMs(msB - msA);
                },
                todayProgress: function() {
                    var now = new Date();
                    var start = new Date(now.getFullYear(), now.getMonth(), now.getDate()).getTime();
                    return Math.max(0, Math.min(1, (now.getTime() - start) / 86400000));
                },
                yearProgress: function() {
                    var now = new Date();
                    var start = new Date(now.getFullYear(), 0, 1).getTime();
                    var end = new Date(now.getFullYear() + 1, 0, 1).getTime();
                    return Math.max(0, Math.min(1, (now.getTime() - start) / (end - start)));
                },
                timerStart: function(name) {
                    var key = "__timer_" + (name ? String(name) : "default");
                    var now = Date.now();
                    Storage.set(key + "_start", String(now));
                    Storage.set(key + "_running", "1");
                    return now;
                },
                timerElapsed: function(name) {
                    var key = "__timer_" + (name ? String(name) : "default");
                    var acc = Number(Storage.get(key + "_acc") || 0);
                    var running = Storage.get(key + "_running") === "1";
                    var start = Number(Storage.get(key + "_start") || 0);
                    var ms = acc + (running && start > 0 ? Math.max(0, Date.now() - start) : 0);
                    var res = __breakdownMs(ms);
                    res.running = running;
                    return res;
                },
                timerStop: function(name) {
                    var key = "__timer_" + (name ? String(name) : "default");
                    var info = Time.timerElapsed(name);
                    Storage.set(key + "_acc", String(info.absMs));
                    Storage.set(key + "_running", "0");
                    info.running = false;
                    return info;
                },
                timerReset: function(name) {
                    var key = "__timer_" + (name ? String(name) : "default");
                    Storage.remove(key + "_start");
                    Storage.remove(key + "_acc");
                    Storage.remove(key + "_running");
                },
                isTimerRunning: function(name) {
                    var key = "__timer_" + (name ? String(name) : "default");
                    return Storage.get(key + "_running") === "1";
                },
                timezone: function() { return String(__host.timezoneId()); },
                utcOffsetMinutes: function() { return Number(__host.utcOffsetMinutes()); },
                uptimeMs: function() { return Number(__host.uptimeMs()); },
                uptimeSeconds: function() { return Math.floor(Number(__host.uptimeMs()) / 1000); },
                uptimeFormatted: function() { return String(__host.uptimeFormatted()); }
            };

            var Sensors = {
                accelerometer: function() { return JSON.parse(String(__host.readSensorJson("accelerometer"))); },
                linearAcceleration: function() { return JSON.parse(String(__host.readSensorJson("linear_acceleration"))); },
                gravity: function() { return JSON.parse(String(__host.readSensorJson("gravity"))); },
                gyroscope: function() { return JSON.parse(String(__host.readSensorJson("gyroscope"))); },
                magnetometer: function() { return JSON.parse(String(__host.readSensorJson("magnetometer"))); },
                compass: function() { return JSON.parse(String(__host.readSensorJson("compass"))); },
                orientation: function() { return JSON.parse(String(__host.readSensorJson("orientation"))); },
                light: function() { return JSON.parse(String(__host.readSensorJson("light"))); },
                lux: function() { return Number(this.light().lux || 0); },
                pressure: function() { return JSON.parse(String(__host.readSensorJson("pressure"))); },
                proximity: function() { return JSON.parse(String(__host.readSensorJson("proximity"))); },
                steps: function() { return JSON.parse(String(__host.readSensorJson("steps"))); },
                stepCounter: function() { return JSON.parse(String(__host.readSensorJson("steps"))); },
                stepDetector: function() { return JSON.parse(String(__host.readSensorJson("step_detector"))); },
                activity: function() { return JSON.parse(String(__host.readActivityJson(true))); },
                hasActivityPermission: function() { return Boolean(__host.hasActivityPermission()); },
                available: function() { return JSON.parse(String(__host.availableSensorsJson())); }
            };

            var Activity = {
                summary: function() { return JSON.parse(String(__host.readActivityJson(true))); },
                current: function() { return JSON.parse(String(__host.readActivityJson(true))); },
                steps: function() { return JSON.parse(String(__host.readActivityJson(false))); },
                todaySteps: function() { return Number(this.steps().today || 0); },
                totalSteps: function() { return Number(this.steps().sinceBoot || 0); },
                sinceBoot: function() { return Number(this.steps().sinceBoot || 0); },
                distanceMeters: function() { return Number(this.steps().distanceMeters || 0); },
                distanceKm: function() { return Number(this.steps().distanceKm || 0); },
                calories: function() { return Number(this.steps().calories || 0); },
                activeMinutes: function() { return Number(this.steps().activeMinutes || 0); },
                cadence: function() { return Number(this.summary().cadence || 0); },
                state: function() { return String(this.summary().state || "still"); },
                stateName: function() { return String(this.summary().stateName || "покой"); },
                isMoving: function() { return Boolean(this.summary().isMoving); },
                motionIntensity: function() { return Number(this.summary().motionIntensity || 0); },
                goal: function(target) {
                    var v = (target !== undefined && target !== null && Number(target) > 0) ? Number(target) : -1;
                    return Number(__host.activityGoal(v));
                },
                progress: function() { return Number(this.steps().progress || 0); },
                percent: function() { return Number(this.steps().percent || 0); },
                resetToday: function() { __host.resetTodaySteps(); },
                hasPermission: function() { return Boolean(__host.hasActivityPermission()); }
            };

            var Device = {
                batteryLevel: function() { return Number(__host.getBatteryLevel()); },
                isCharging: function() { return Boolean(__host.isCharging()); },
                batteryTemperature: function() { return Number(__host.batteryTemperature()); },
                batteryVoltage: function() { return Number(__host.batteryVoltage()); },
                batteryHealth: function() { return String(__host.batteryHealth()); },
                chargePlug: function() { return String(__host.chargePlug()); },
                model: function() { return String(__host.deviceModel()); },
                brand: function() { return String(__host.deviceBrand()); },
                hardware: function() { return String(__host.deviceHardware()); },
                sdkInt: function() { return Number(__host.sdkInt()); },
                systemName: function() { return String(__host.systemName()); },
                systemVersion: function() { return String(__host.systemVersion()); },
                name: function() { return String(__host.deviceName()); },
                isDarkMode: function() { return Boolean(__host.isDarkMode()); },
                ramTotalMb: function() { return Number(__host.ramTotalMb()); },
                ramAvailableMb: function() { return Number(__host.ramAvailableMb()); },
                ramUsedPercent: function() { return Number(__host.ramUsedPercent()); },
                storageTotalGb: function() { return Number(__host.storageTotalGb()); },
                storageFreeGb: function() { return Number(__host.storageFreeGb()); },
                storageUsedPercent: function() { return Number(__host.storageUsedPercent()); },
                networkType: function() { return String(__host.networkType()); },
                isOnline: function() { return Boolean(__host.isOnline()); },
                isMetered: function() { return Boolean(__host.isMetered()); },
                screenWidth: function() { return Number(__host.screenWidth()); },
                screenHeight: function() { return Number(__host.screenHeight()); },
                screenDensity: function() { return Number(__host.screenDensity()); },
                screenBrightness: function() { return Number(__host.screenBrightness()); },
                volume: function() { return Number(__host.mediaVolume()); },
                isMuted: function() { return Boolean(__host.isMuted()); },
                isPowerSaveMode: function() { return Boolean(__host.isPowerSaveMode()); },
                locale: function() { return String(__host.localeTag()); },
                language: function() { return String(__host.languageCode()); },
                country: function() { return String(__host.countryCode()); },
                timezone: function() { return String(__host.timezoneId()); },
                is24HourFormat: function() { return Boolean(__host.is24HourFormat()); },
                uptimeMs: function() { return Number(__host.uptimeMs()); },
                uptimeFormatted: function() { return String(__host.uptimeFormatted()); },
                vibrate: function(ms) { __host.vibrate(Math.round(Number(ms) || 35)); },
                accelerometer: function() { return Sensors.accelerometer(); },
                gyroscope: function() { return Sensors.gyroscope(); },
                compass: function() { return Sensors.compass(); },
                orientation: function() { return Sensors.orientation(); },
                lightLux: function() { return Sensors.lux(); },
                pressureHpa: function() { return Number(Sensors.pressure().hpa || 0); }
            };

            var Storage = {
                get: function(key) {
                    var v = __host.storageGet(String(key));
                    return v === null ? null : String(v);
                },
                set: function(key, val) {
                    __host.storageSet(String(key), String(val));
                },
                contains: function(key) {
                    return Boolean(__host.storageContains(String(key)));
                },
                remove: function(key) {
                    __host.storageRemove(String(key));
                }
            };
            var Keychain = Storage;

            var Script = {
                setWidget: function(w) {
                    if (w && typeof w.__toSpec === "function") {
                        __host.setWidgetJson(JSON.stringify(w.__toSpec()));
                    } else {
                        throw new Error("Script.setWidget ждёт экземпляр ListWidget");
                    }
                },
                complete: function() {}
            };

            function __formatArgs(args) {
                var parts = [];
                for (var i = 0; i < args.length; i++) {
                    var a = args[i];
                    if (typeof a === "object" && a !== null) {
                        try { parts.push(JSON.stringify(a)); } catch (e) { parts.push(String(a)); }
                    } else {
                        parts.push(String(a));
                    }
                }
                return parts.join(" ");
            }
            var console = {
                log: function() { __host.log("info", __formatArgs(arguments)); },
                info: function() { __host.log("info", __formatArgs(arguments)); },
                warn: function() { __host.log("warn", __formatArgs(arguments)); },
                error: function() { __host.log("error", __formatArgs(arguments)); }
            };
        """.trimIndent()
    }
}
