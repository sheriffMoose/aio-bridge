package com.mosherif.aiobridge.core

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.util.Log
import com.mosherif.aiobridge.BuildConfig
import com.mosherif.aiobridge.tv.TvController

/** The modules plugins can use. Add a module here to expose it. */
object Modules {
    fun all(context: Context): List<BridgeModule> = listOf(TvController.get(context).module)
}

/** Keeps the localhost server alive while the phone is on (foreground service, started from the app or at boot). */
class BridgeService : Service() {
    private var server: BridgeServer? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        startForeground(NOTIFICATION_ID, notification(), foregroundType())
        TvController.get(this).connect()
        if (server == null) {
            server =
                BridgeServer(Router(Modules.all(this), BuildConfig.VERSION_NAME)).also {
                    try {
                        it.start(SOCKET_TIMEOUT_MS, false)
                    } catch (e: Exception) {
                        Log.e(TAG, "Could not start server on 127.0.0.1:8770", e)
                    }
                }
        }
        return START_STICKY
    }

    override fun onDestroy() {
        server?.stop()
        server = null
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun foregroundType() =
        if (Build.VERSION.SDK_INT >= 34) ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE else 0

    private fun notification(): Notification {
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CHANNEL, "AIO Bridge", NotificationManager.IMPORTANCE_LOW))
        return Notification.Builder(this, CHANNEL)
            .setContentTitle("AIO Bridge running")
            .setContentText("Glasses plugins can reach this phone on 127.0.0.1:8770")
            .setSmallIcon(android.R.drawable.stat_sys_data_bluetooth)
            .setOngoing(true)
            .build()
    }

    companion object {
        private const val TAG = "AioBridge"
        private const val CHANNEL = "bridge"
        private const val NOTIFICATION_ID = 1
        private const val SOCKET_TIMEOUT_MS = 5000

        fun start(context: Context) = context.startForegroundService(Intent(context, BridgeService::class.java))
    }
}
