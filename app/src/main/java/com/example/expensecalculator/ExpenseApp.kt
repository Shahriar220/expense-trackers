package com.example.expensecalculator

import android.app.Application
import android.content.Context
import com.example.expensecalculator.assistant.AssistantController
import com.example.expensecalculator.data.AuthRepository
import com.example.expensecalculator.data.BookRepository
import com.example.expensecalculator.data.SettingsRepository
import com.example.expensecalculator.data.TaskRepository
import com.example.expensecalculator.data.TransactionRepository
import com.example.expensecalculator.notifications.NotificationHelper
import com.example.expensecalculator.notifications.WorkScheduler
import com.example.expensecalculator.security.AppLock
import com.example.expensecalculator.util.Language
import com.google.firebase.FirebaseApp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreSettings
import com.google.firebase.firestore.PersistentCacheSettings
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/** Simple manual dependency container. */
class AppContainer(context: Context, scope: CoroutineScope) {
    val firebaseReady: Boolean = FirebaseApp.getApps(context).isNotEmpty()

    val settings = SettingsRepository(context)

    private val db: FirebaseFirestore by lazy {
        FirebaseFirestore.getInstance().apply {
            firestoreSettings = FirebaseFirestoreSettings.Builder()
                .setLocalCacheSettings(
                    PersistentCacheSettings.newBuilder().setSizeBytes(100L * 1024 * 1024).build()
                )
                .build()
        }
    }

    val auth by lazy { AuthRepository(FirebaseAuth.getInstance(), db) }
    val books by lazy { BookRepository(db) }
    val transactions by lazy { TransactionRepository(db) }
    val tasks by lazy { TaskRepository(db) }

    /** The on-device assistant. Created on first use; the model itself loads only on the assistant screen. */
    val assistant by lazy { AssistantController(context, scope, transactions) }
}

class ExpenseApp : Application() {
    lateinit var container: AppContainer
        private set

    val appScope = CoroutineScope(SupervisorJob())

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this, appScope)
        Language.apply(this)
        Language.onChange = ::onLanguageChange
        onLanguageChange()
        AppLock.install()
        // Keep the lock's settings in sync without blocking start-up.
        appScope.launch {
            container.settings.settings.collect {
                AppLock.enabled = it.appLock
                AppLock.lockAfterMillis = it.lockAfterSeconds * 1000L
            }
        }
        if (container.firebaseReady) {
            appScope.launch {
                val s = container.settings.current()
                WorkScheduler.scheduleSync(this@ExpenseApp)
                WorkScheduler.scheduleReminder(this@ExpenseApp, s.dailyReminder, s.reminderHour, s.reminderMinute)
            }
        }
    }

    /** What others show for the app: notification channels in the system settings, and Firebase's sign-in emails. */
    private fun onLanguageChange() {
        NotificationHelper.createChannels(this)
        if (container.firebaseReady) FirebaseAuth.getInstance().setLanguageCode(Language.current.code)
    }
}

val Context.container: AppContainer get() = (applicationContext as ExpenseApp).container
