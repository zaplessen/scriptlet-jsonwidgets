package com.example.mcp

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.glance.appwidget.updateAll
import com.example.MainActivity
import com.example.R
import com.example.data.local.ScriptletDatabase
import com.example.data.repository.ScriptRepository
import com.example.engine.ScriptWidgetEngine
import com.example.engine.SensorSnapshotReader
import com.example.widget.ScriptletGlanceWidget
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

object ScriptletMcpRuntime {
    @Volatile
    private var server: ScriptletMcpServer? = null

    fun ensureStarted(context: Context): Int {
        val appCtx = context.applicationContext
        val current = server
        if (current != null && current.isRunning) {
            return ScriptletMcpBridge.status.value.port
        }
        synchronized(this) {
            val existing = server
            if (existing != null && existing.isRunning) {
                return ScriptletMcpBridge.status.value.port
            }
            val dao = ScriptletDatabase.getInstance(appCtx).scriptDao()
            val repo = ScriptRepository(dao, appCtx)
            val engine = ScriptWidgetEngine(appCtx)
            val created = ScriptletMcpServer(appCtx, repo, engine)
            val port = created.start()
            server = created
            return port
        }
    }

    fun stop() {
        synchronized(this) {
            server?.stop()
            server = null
        }
    }
}

class ScriptletMcpService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var refreshJob: Job? = null

    @Volatile
    private var activePort: Int = McpServerStatus.DEFAULT_PORT

    @Volatile
    private var lastNotifyUpdateMs: Long = 0L

    @Volatile
    private var lastWidgetStepRefreshMs: Long = 0L

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            BackgroundHelper.setBackgroundEnabled(this, false)
            _isServiceRunning.value = false
            SensorSnapshotReader.setOnStepChangedListener(null)
            refreshJob?.cancel()
            ScriptletMcpRuntime.stop()
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
            return START_NOT_STICKY
        }

        BackgroundHelper.setBackgroundEnabled(this, true)
        activePort = ScriptletMcpRuntime.ensureStarted(this)
        ensureChannel()

        val hasActivityPerm = SensorSnapshotReader.hasActivityPermission(this)
        if (hasActivityPerm) {
            SensorSnapshotReader.ensureContinuousTracking(this)
        }

        val initialSteps = SensorSnapshotReader.getCachedTodaySteps(this)
        val notification = buildNotification(activePort, initialSteps, hasActivityPerm)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            val fgsType = if (hasActivityPerm) {
                ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC or ServiceInfo.FOREGROUND_SERVICE_TYPE_HEALTH
            } else {
                ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
            }
            startForeground(NOTIFICATION_ID, notification, fgsType)
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }

        _isServiceRunning.value = true
        attachStepUpdates()
        startWidgetRefreshTicker()
        return START_STICKY
    }

    private fun attachStepUpdates() {
        SensorSnapshotReader.setOnStepChangedListener { todaySteps ->
            val now = System.currentTimeMillis()
            if (now - lastNotifyUpdateMs >= 3_000L) {
                lastNotifyUpdateMs = now
                updateNotification(activePort, todaySteps, SensorSnapshotReader.hasActivityPermission(this))
            }
            if (now - lastWidgetStepRefreshMs >= 6_000L && isScreenInteractive()) {
                lastWidgetStepRefreshMs = now
                serviceScope.launch {
                    runCatching { ScriptletGlanceWidget().updateAll(applicationContext) }
                }
            }
        }
    }

    private fun startWidgetRefreshTicker() {
        if (refreshJob?.isActive == true) return
        refreshJob = serviceScope.launch {
            while (isActive) {
                delay(45_000L)
                if (SensorSnapshotReader.hasActivityPermission(applicationContext)) {
                    SensorSnapshotReader.ensureContinuousTracking(applicationContext)
                }
                if (isScreenInteractive()) {
                    runCatching { ScriptletGlanceWidget().updateAll(applicationContext) }
                }
            }
        }
    }

    private fun isScreenInteractive(): Boolean {
        val pm = getSystemService(Context.POWER_SERVICE) as? PowerManager ?: return true
        return pm.isInteractive
    }

    override fun onDestroy() {
        _isServiceRunning.value = false
        SensorSnapshotReader.setOnStepChangedListener(null)
        refreshJob?.cancel()
        serviceScope.cancel()
        super.onDestroy()
    }

    private fun ensureChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val mgr = getSystemService(NotificationManager::class.java) ?: return
            if (mgr.getNotificationChannel(CHANNEL_ID) == null) {
                val ch = NotificationChannel(
                    CHANNEL_ID,
                    "Фоновая работа Scriptlet",
                    NotificationManager.IMPORTANCE_LOW
                ).apply {
                    description = "Считает шаги, обновляет виджеты и держит локальный MCP-сервер"
                    setShowBadge(false)
                }
                mgr.createNotificationChannel(ch)
            }
        }
    }

    private fun updateNotification(port: Int, todaySteps: Int, hasActivityPerm: Boolean) {
        val mgr = getSystemService(NotificationManager::class.java) ?: return
        mgr.notify(NOTIFICATION_ID, buildNotification(port, todaySteps, hasActivityPerm))
    }

    private fun buildNotification(port: Int, todaySteps: Int, hasActivityPerm: Boolean): Notification {
        val openIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val openPending = PendingIntent.getActivity(
            this,
            100,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val stopIntent = Intent(this, ScriptletMcpService::class.java).apply {
            action = ACTION_STOP
        }
        val stopPending = PendingIntent.getService(
            this,
            101,
            stopIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val bodyText = if (hasActivityPerm) {
            "шаги сегодня: $todaySteps • MCP :$port"
        } else {
            "виджеты и MCP :$port"
        }

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle("Scriptlet работает в фоне")
            .setContentText(bodyText)
            .setOnlyAlertOnce(true)
            .setOngoing(true)
            .setContentIntent(openPending)
            .addAction(0, "остановить", stopPending)
            .build()
    }

    companion object {
        private const val CHANNEL_ID = "scriptlet_mcp_channel"
        private const val NOTIFICATION_ID = 4108
        private const val ACTION_STOP = "com.example.mcp.ACTION_STOP"

        private val _isServiceRunning = MutableStateFlow(false)
        val isServiceRunning: StateFlow<Boolean> = _isServiceRunning.asStateFlow()

        fun startForegroundMcp(context: Context) {
            val appCtx = context.applicationContext
            BackgroundHelper.setBackgroundEnabled(appCtx, true)
            SensorSnapshotReader.ensureContinuousTracking(appCtx)
            val intent = Intent(appCtx, ScriptletMcpService::class.java)
            runCatching {
                ContextCompat.startForegroundService(appCtx, intent)
            }.onFailure {
                ScriptletMcpRuntime.ensureStarted(appCtx)
            }
        }

        fun stopForegroundMcp(context: Context) {
            val appCtx = context.applicationContext
            BackgroundHelper.setBackgroundEnabled(appCtx, false)
            _isServiceRunning.value = false
            val stopIntent = Intent(appCtx, ScriptletMcpService::class.java).apply {
                action = ACTION_STOP
            }
            runCatching { appCtx.stopService(stopIntent) }
            ScriptletMcpRuntime.stop()
        }
    }
}
