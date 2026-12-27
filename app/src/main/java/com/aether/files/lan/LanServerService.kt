package com.aether.files.lan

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
import com.aether.files.MainActivity
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

class LanServerService : Service() {
    companion object {
        const val ACTION_START = "com.aether.files.lan.START"
        const val ACTION_STOP = "com.aether.files.lan.STOP"
        private const val EXTRA_CONFIG_JSON = "config_json"
        private const val CHANNEL_ID = "aether_lan_server"
        private const val NOTIFICATION_ID = 4201

        private val json = Json { ignoreUnknownKeys = true }
        private val _state = MutableStateFlow(LanServerState())
        val state: StateFlow<LanServerState> = _state.asStateFlow()

        fun start(context: Context, config: LanServerConfig) {
            val intent = Intent(context, LanServerService::class.java).apply {
                action = ACTION_START
                putExtra(EXTRA_CONFIG_JSON, json.encodeToString(config))
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }

        fun stop(context: Context) {
            val intent = Intent(context, LanServerService::class.java).apply {
                action = ACTION_STOP
            }
            context.startService(intent)
        }
    }

    private var server: LanFileServer? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                stopServer()
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_START -> {
                val raw = intent.getStringExtra(EXTRA_CONFIG_JSON)
                val config = raw?.let { runCatching { json.decodeFromString<LanServerConfig>(it) }.getOrNull() }
                if (config == null) {
                    _state.value = LanServerState(errorMessage = "區網伺服器設定無效")
                    stopSelf()
                    return START_NOT_STICKY
                }
                startServer(config)
            }
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        stopServer()
        super.onDestroy()
    }

    private fun startServer(config: LanServerConfig) {
        stopServer()
        ensureChannel()
        try {
            val instance = LanFileServer(config)
            val port = instance.start()
            server = instance
            val ip = LanFileServer.detectLocalIpv4Address() ?: "127.0.0.1"
            val url = "http://$ip:$port/"
            _state.value = LanServerState(
                isRunning = true,
                port = port,
                serverUrl = url,
                sharedRootPath = config.sharedRootPath,
                readOnly = config.readOnly,
                requiresAuth = config.requiresAuth
            )
            val notification = buildNotification(url, config.readOnly)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                startForeground(
                    NOTIFICATION_ID,
                    notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
                )
            } else {
                startForeground(NOTIFICATION_ID, notification)
            }
        } catch (e: Exception) {
            _state.value = LanServerState(
                isRunning = false,
                errorMessage = "啟動區網伺服器失敗：${e.message ?: e.javaClass.simpleName}"
            )
            stopSelf()
        }
    }

    private fun stopServer() {
        runCatching { server?.stop() }
        server = null
        _state.value = LanServerState(isRunning = false)
    }

    private fun ensureChannel() {
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        val channel = NotificationChannel(
            CHANNEL_ID,
            "區網傳檔伺服器",
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = "顯示區網傳檔服務狀態並提供一鍵停止"
        }
        manager.createNotificationChannel(channel)
    }

    private fun buildNotification(url: String, readOnly: Boolean): Notification {
        val openIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val stopIntent = PendingIntent.getService(
            this,
            1,
            Intent(this, LanServerService::class.java).apply { action = ACTION_STOP },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val modeText = if (readOnly) "唯讀" else "讀寫"
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_sys_upload_done)
            .setContentTitle("AetherFiles 區網傳檔運行中（$modeText）")
            .setContentText(url)
            .setOngoing(true)
            .setContentIntent(openIntent)
            .addAction(android.R.drawable.ic_menu_close_clear_cancel, "停止", stopIntent)
            .build()
    }
}
