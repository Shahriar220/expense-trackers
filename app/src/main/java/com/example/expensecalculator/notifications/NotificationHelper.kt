package com.example.expensecalculator.notifications

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.example.expensecalculator.MainActivity
import com.example.expensecalculator.R

object NotificationHelper {
    const val CH_ACTIVITY = "activity"
    const val CH_BUDGET = "budget"
    const val CH_REMINDER = "reminder"
    const val CH_RECURRING = "recurring"

    const val EXTRA_BOOK_ID = "book_id"
    const val EXTRA_OPEN_ADD = "open_add"

    fun createChannels(context: Context) {
        val nm = context.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannels(
            listOf(
                NotificationChannel(CH_ACTIVITY, "Shared activity", NotificationManager.IMPORTANCE_DEFAULT)
                    .apply { description = "When someone you share a book with adds a transaction" },
                NotificationChannel(CH_BUDGET, "Budget alerts", NotificationManager.IMPORTANCE_HIGH)
                    .apply { description = "When spending gets close to or over a budget" },
                NotificationChannel(CH_RECURRING, "Recurring bills", NotificationManager.IMPORTANCE_DEFAULT)
                    .apply { description = "When a recurring transaction is added automatically" },
                NotificationChannel(CH_REMINDER, "Daily reminder", NotificationManager.IMPORTANCE_LOW)
                    .apply { description = "A daily nudge to log your expenses" },
            )
        )
    }

    fun canPost(context: Context): Boolean =
        Build.VERSION.SDK_INT < 33 || ContextCompat.checkSelfPermission(
            context, Manifest.permission.POST_NOTIFICATIONS
        ) == PackageManager.PERMISSION_GRANTED

    fun show(
        context: Context,
        channel: String,
        id: Int,
        title: String,
        text: String,
        bookId: String? = null,
        openAdd: Boolean = false,
    ) {
        if (!canPost(context)) return
        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            bookId?.let { putExtra(EXTRA_BOOK_ID, it) }
            putExtra(EXTRA_OPEN_ADD, openAdd)
        }
        val pi = PendingIntent.getActivity(
            context, id, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val n = NotificationCompat.Builder(context, channel)
            .setSmallIcon(R.drawable.ic_notification)
            .setColor(0xFF0E7C86.toInt())
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setContentIntent(pi)
            .setAutoCancel(true)
            .setPriority(
                if (channel == CH_BUDGET) NotificationCompat.PRIORITY_HIGH else NotificationCompat.PRIORITY_DEFAULT
            )
            .build()
        try {
            NotificationManagerCompat.from(context).notify(id, n)
        } catch (_: SecurityException) {
        }
    }
}
