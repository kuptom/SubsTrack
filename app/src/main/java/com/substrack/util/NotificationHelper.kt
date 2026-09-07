package com.substrack.util

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import com.substrack.MainActivity
import com.substrack.R
import com.substrack.data.Subscription
import com.substrack.data.daysUntilContractExpiry
import com.substrack.data.formatContractExpiryDate

object NotificationHelper {

    const val CHANNEL_ID = "prolongation_reminder"
    const val CHANNEL_NAME = "Reminder of subscription prolongation"

    fun createNotificationChannel(context: Context) {
        val channel = NotificationChannel(
            CHANNEL_ID,
            CHANNEL_NAME,
            NotificationManager.IMPORTANCE_DEFAULT
        ).apply {
            description = "Notifications about upcoming subscription prolongations"
        }
        val manager = context.getSystemService(NotificationManager::class.java)
        manager?.createNotificationChannel(channel)
    }

    fun sendProlongationReminder(context: Context, subscription: Subscription) {
        createNotificationChannel(context)

        val daysLeft = subscription.daysUntilContractExpiry()
        val nextDate = subscription.formatContractExpiryDate()

        val contentText = context.getString(
            R.string.notification_prolongation_content,
            subscription.name,
            daysLeft,
            nextDate
        )

        val openIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
        }
        val openPendingIntent = PendingIntent.getActivity(
            context,
            subscription.id.toInt(),
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        // Cancel action — opens MainActivity with a flag to scroll to this subscription
        val cancelIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra("EDIT_SUBSCRIPTION_ID", subscription.id)
        }
        val cancelPendingIntent = PendingIntent.getActivity(
            context,
            (subscription.id.toInt() + 1000),
            cancelIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(context.getString(R.string.notification_prolongation_title))
            .setContentText(contentText)
            .setStyle(NotificationCompat.BigTextStyle().bigText(contentText))
            .setAutoCancel(true)
            .setContentIntent(openPendingIntent)
            .addAction(0, context.getString(R.string.cancel), cancelPendingIntent)
            .build()

        val notificationManager = context.getSystemService(NotificationManager::class.java)
        notificationManager?.notify(subscription.id.toInt(), notification)
    }
}
