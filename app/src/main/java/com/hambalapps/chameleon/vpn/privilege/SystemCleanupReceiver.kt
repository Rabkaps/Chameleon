package com.hambalapps.chameleon.vpn.privilege

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import com.hambalapps.chameleon.MainActivity
import com.hambalapps.chameleon.R

class SystemCleanupReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        when (action) {
            Intent.ACTION_SHUTDOWN,
            "android.intent.action.QUICKBOOT_POWEROFF" -> {
                val pendingResult = goAsync()
                kotlin.concurrent.thread(name = "chameleon-adb-shutdown-cleanup") {
                    try {
                        GlobalProxyController.clearIfManagedBlocking(context.applicationContext)
                        PrivateDnsController.restoreIfManagedBlocking(context.applicationContext)
                    } catch (t: Throwable) {
                        android.util.Log.w("Chameleon", "Shutdown ADB cleanup failed: ${t.message}")
                    } finally {
                        pendingResult.finish()
                    }
                }
            }

            Intent.ACTION_BOOT_COMPLETED -> {
                val hasDirtyProxy = GlobalProxyController.hasStaleManagedState(context)
                val hasDirtyDns = PrivateDnsController.hasStaleManagedState(context)
                if (hasDirtyProxy || hasDirtyDns) {
                    postRecoveryNotification(context, hasDirtyProxy, hasDirtyDns)
                }
            }
        }
    }

    private fun postRecoveryNotification(
        context: Context,
        dirtyProxy: Boolean,
        dirtyDns: Boolean
    ) {
        try {
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
            val channelId = "vpn_service_channel_v2"
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val existing = nm.getNotificationChannel(channelId)
                if (existing == null) {
                    val channel = NotificationChannel(
                        channelId,
                        "Chameleon VPN Service",
                        NotificationManager.IMPORTANCE_DEFAULT
                    )
                    nm.createNotificationChannel(channel)
                }
            }

            val message = when {
                dirtyProxy && dirtyDns ->
                    "System proxy and Private DNS were not reset before shutdown. Open Chameleon after starting Shevery to restore them."
                dirtyProxy ->
                    "System HTTP proxy is still set from before shutdown. Open Chameleon after starting Shevery to clear it."
                else ->
                    "Private DNS was not restored before shutdown. Open Chameleon after starting Shevery to restore it."
            }

            val openIntent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            }
            val pendingIntent = PendingIntent.getActivity(
                context,
                9101,
                openIntent,
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            )

            val notification = NotificationCompat.Builder(context, channelId)
                .setSmallIcon(R.drawable.ic_chameleon_monochrome)
                .setContentTitle("Chameleon recovery needed")
                .setContentText(message)
                .setStyle(NotificationCompat.BigTextStyle().bigText(message))
                .setContentIntent(pendingIntent)
                .setAutoCancel(true)
                .build()

            nm.notify(9101, notification)
        } catch (t: Throwable) {
            android.util.Log.w("Chameleon", "Failed to post recovery notification: ${t.message}")
        }
    }
}
