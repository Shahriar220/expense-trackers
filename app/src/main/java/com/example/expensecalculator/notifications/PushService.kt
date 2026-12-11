package com.example.expensecalculator.notifications

import com.example.expensecalculator.container
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * Receives instant pushes sent by the optional Cloud Function in /functions.
 * Without that function the app still notifies through [SyncWorker].
 */
class PushService : FirebaseMessagingService() {
    override fun onNewToken(token: String) {
        CoroutineScope(Dispatchers.IO).launch { applicationContext.container.auth.registerFcmToken(token) }
    }

    override fun onMessageReceived(message: RemoteMessage) {
        val data = message.data
        val title = data["title"] ?: message.notification?.title ?: return
        val body = data["body"] ?: message.notification?.body ?: ""
        val bookId = data["bookId"]
        CoroutineScope(Dispatchers.IO).launch {
            if (!applicationContext.container.settings.current().notifyNewTransactions) return@launch
            NotificationHelper.show(
                applicationContext, NotificationHelper.CH_ACTIVITY,
                (data["txId"] ?: title).hashCode(), title, body, bookId,
            )
        }
    }
}
