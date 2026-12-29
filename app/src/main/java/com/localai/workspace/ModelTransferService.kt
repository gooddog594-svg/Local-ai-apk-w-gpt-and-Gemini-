package com.localai.workspace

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

/** Foreground priority for explicit file transfers, not idle local inference.
 * Transfer ownership remains with the activity; this never restarts work after process death.
 */
internal class ModelTransferService : Service() {
    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val manager = getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(NotificationChannel(CHANNEL, "Model transfers", NotificationManager.IMPORTANCE_LOW))
        val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val notification = Notification.Builder(this, CHANNEL)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle("Local AI model transfer")
            .setContentText("Open Local AI to view progress or cancel")
            .setContentIntent(open).setOngoing(true).setOnlyAlertOnce(true).build()
        if (Build.VERSION.SDK_INT >= 29) startForeground(NOTIFICATION, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        else startForeground(NOTIFICATION, notification)
        instance = this
        if (!requested) finishTransfer()
        return START_NOT_STICKY
    }

    override fun onTimeout(startId: Int, fgsType: Int) {
        val callback = timeoutCallback
        requested = false
        timeoutCallback = null
        try { callback?.invoke() } finally { finishTransfer() }
    }

    private fun finishTransfer() {
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        if (instance === this) instance = null
        super.onDestroy()
    }

    companion object {
        private const val CHANNEL = "model-transfers"
        private const val NOTIFICATION = 301
        private var requested = false
        private var instance: ModelTransferService? = null
        private var timeoutCallback: (() -> Unit)? = null

        /** Call on the main thread from a visible user-initiated operation. */
        fun begin(context: Context, onTimeout: () -> Unit): Boolean {
            requested = true
            timeoutCallback = onTimeout
            return try {
                context.startForegroundService(Intent(context, ModelTransferService::class.java))
                true
            } catch (_: Exception) {
                requested = false
                timeoutCallback = null
                false
            }
        }

        /** If startup is still queued, onStartCommand will foreground then immediately stop. */
        fun end() {
            requested = false
            timeoutCallback = null
            instance?.finishTransfer()
        }
    }
}
