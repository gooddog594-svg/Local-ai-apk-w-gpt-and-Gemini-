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

/** Foreground priority for explicit model transfers and local repository processing.
 * Work is still owned by the activity; no automatic restart after process death.
 */
internal class ModelTransferService : Service() {
    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val manager = getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(NotificationChannel(CHANNEL, "Local AI active tasks", NotificationManager.IMPORTANCE_LOW))
        val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val notification = Notification.Builder(this, CHANNEL)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle(if (requestedOperation == REVIEW) "Local AI repository review" else "Local AI model transfer")
            .setContentText("Open Local AI to view progress or cancel")
            .setContentIntent(open).setOngoing(true).setOnlyAlertOnce(true).build()
        try {
            if (Build.VERSION.SDK_INT >= 29) startForeground(NOTIFICATION, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
            else startForeground(NOTIFICATION, notification)
        } catch (_: RuntimeException) {
            // Android can reject promotion (for example, exhausted data-sync allowance).
            val callback = timeoutCallback
            requestedOperation = null
            timeoutCallback = null
            try { callback?.invoke() } finally { stopSelf() }
            return START_NOT_STICKY
        }
        instance = this
        if (requestedOperation == null) finishTransfer()
        return START_NOT_STICKY
    }

    override fun onTimeout(startId: Int, fgsType: Int) {
        val callback = timeoutCallback
        requestedOperation = null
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
        private const val TRANSFER = "transfer"
        private const val REVIEW = "review"
        private var requestedOperation: String? = null
        private var instance: ModelTransferService? = null
        private var timeoutCallback: (() -> Unit)? = null

        /** Main thread only, from a visible user-initiated operation. */
        fun begin(context: Context, onTimeout: () -> Unit): Boolean = beginOperation(context, TRANSFER, onTimeout)
        fun beginReview(context: Context, onTimeout: () -> Unit): Boolean = beginOperation(context, REVIEW, onTimeout)
        private fun beginOperation(context: Context, operation: String, onTimeout: () -> Unit): Boolean {
            if (requestedOperation != null) return false
            requestedOperation = operation
            timeoutCallback = onTimeout
            return try {
                context.startForegroundService(Intent(context, ModelTransferService::class.java))
                true
            } catch (_: Exception) {
                requestedOperation = null
                timeoutCallback = null
                false
            }
        }

        /** A caller may release only its own operation, not another active job. */
        fun end() = endOperation(TRANSFER)
        fun endReview() = endOperation(REVIEW)
        private fun endOperation(operation: String) {
            if (requestedOperation != operation) return
            endAll()
        }
        internal fun isReviewForeground(): Boolean = instance != null && requestedOperation == REVIEW
        fun endAll() {
            requestedOperation = null
            timeoutCallback = null
            instance?.finishTransfer()
        }
    }
}
