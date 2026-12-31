package com.example.expensecalculator.notifications

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import androidx.core.graphics.drawable.toBitmap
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
import androidx.core.graphics.createBitmap
import com.example.expensecalculator.util.tr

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
                NotificationChannel(CH_ACTIVITY, tr("Shared activity"), NotificationManager.IMPORTANCE_DEFAULT)
                    .apply { description = tr("When someone you share a book with adds a transaction") },
                NotificationChannel(CH_BUDGET, tr("Budget alerts"), NotificationManager.IMPORTANCE_HIGH)
                    .apply { description = tr("When spending gets close to or over a budget") },
                NotificationChannel(CH_RECURRING, tr("Recurring bills"), NotificationManager.IMPORTANCE_DEFAULT)
                    .apply { description = tr("When a recurring transaction is added automatically") },
                NotificationChannel(CH_REMINDER, tr("Daily reminder"), NotificationManager.IMPORTANCE_LOW)
                    .apply { description = tr("A daily nudge to log your expenses") },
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
            .setLargeIcon(logo(context))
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

    @Volatile private var logoBitmap: Bitmap? = null

    /** Full-colour app logo shown beside each notification (rendered once, then reused). */
    private fun logo(context: Context): Bitmap? = logoBitmap ?: runCatching {
        val size = (64 * context.resources.displayMetrics.density).toInt()
        val drawable = ContextCompat.getDrawable(context, R.drawable.ic_logo) ?: return null
        val square = drawable.toBitmap(size, size)
        // Round the corners like the launcher icon.
        val out = createBitmap(size, size)
        val canvas = Canvas(out)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { shader = BitmapShader(square, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP) }
        val r = size * 0.28f
        canvas.drawRoundRect(RectF(0f, 0f, size.toFloat(), size.toFloat()), r, r, paint)
        out
    }.getOrNull()?.also { logoBitmap = it }
}
