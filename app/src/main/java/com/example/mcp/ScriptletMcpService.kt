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
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import com.example.data.local.ScriptletDatabase
import com.example.data.repository.ScriptRepository
import com.example.engine.ScriptWidgetEngine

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

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            ScriptletMcpRuntime.stop()
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
            return START_NOT_STICKY
        }

        val port = ScriptletMcpRuntime.ensureStarted(this)
        ensureChannel()
        val notification = buildNotification(port)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
        return START_STICKY
    }

    override fun onDestroy() {
        super.onDestroy()
    }

    private fun ensureChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val mgr = getSystemService(NotificationManager::class.java) ?: return
            if (mgr.getNotificationChannel(CHANNEL_ID) == null) {
                val ch = NotificationChannel(
                    CHANNEL_ID,
                    "MargyCode MCP-сервер",
                    NotificationManager.IMPORTANCE_LOW
                ).apply {
                    description = "Держит локальный MCP-сервер Scriptlet открытым для MargyCode"
                    setShowBadge(false)
                }
                mgr.createNotificationChannel(ch)
            }
        }
    }

    private fun buildNotification(port: Int): Notification {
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

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle("Scriptlet MCP для MargyCode")
            .setContentText("http://127.0.0.1:$port/mcp")
            .setOngoing(true)
            .setContentIntent(openPending)
            .addAction(0, "остановить", stopPending)
            .build()
    }

    companion object {
        private const val CHANNEL_ID = "scriptlet_mcp_channel"
        private const val NOTIFICATION_ID = 4108
        private const val ACTION_STOP = "com.example.mcp.ACTION_STOP"

        fun startForegroundMcp(context: Context) {
            val intent = Intent(context, ScriptletMcpService::class.java)
            runCatching {
                ContextCompat.startForegroundService(context, intent)
            }.onFailure {
                ScriptletMcpRuntime.ensureStarted(context)
            }
        }

        fun stopForegroundMcp(context: Context) {
            val stopIntent = Intent(context, ScriptletMcpService::class.java).apply {
                action = ACTION_STOP
            }
            runCatching { context.stopService(stopIntent) }
            ScriptletMcpRuntime.stop()
        }
    }
}
