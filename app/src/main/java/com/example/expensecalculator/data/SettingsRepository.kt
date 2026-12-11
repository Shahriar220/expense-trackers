package com.example.expensecalculator.data

import android.content.Context
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.dataStore by preferencesDataStore("settings")

enum class ThemeMode { SYSTEM, LIGHT, DARK }

data class AppSettings(
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val dynamicColor: Boolean = false,
    val palette: String = "OCEAN",
    val currentBookId: String? = null,
    val notifyNewTransactions: Boolean = true,
    val notifyBudget: Boolean = true,
    val notifyRecurring: Boolean = true,
    val dailyReminder: Boolean = true,
    val reminderHour: Int = 21,
    val reminderMinute: Int = 0,
    val serverPush: Boolean = false,
    val appLock: Boolean = false,
    /** Seconds the app may stay in the background before asking again. */
    val lockAfterSeconds: Int = 30,
)

class SettingsRepository(private val context: Context) {

    private object K {
        val theme = stringPreferencesKey("theme")
        val dynamic = booleanPreferencesKey("dynamic")
        val palette = stringPreferencesKey("palette")
        val book = stringPreferencesKey("current_book")
        val notifyNew = booleanPreferencesKey("notify_new")
        val notifyBudget = booleanPreferencesKey("notify_budget")
        val notifyRecurring = booleanPreferencesKey("notify_recurring")
        val reminder = booleanPreferencesKey("daily_reminder")
        val reminderHour = intPreferencesKey("reminder_hour")
        val reminderMinute = intPreferencesKey("reminder_minute")
        val serverPush = booleanPreferencesKey("server_push")
        val appLock = booleanPreferencesKey("app_lock")
        val lockAfter = intPreferencesKey("lock_after")
        val budgetAlerts = stringSetPreferencesKey("budget_alerts_sent")
        fun lastCheck(bookId: String) = longPreferencesKey("last_check_$bookId")
    }

    val settings: Flow<AppSettings> = context.dataStore.data.map { it.toSettings() }

    suspend fun current(): AppSettings = settings.first()

    private fun Preferences.toSettings() = AppSettings(
        themeMode = runCatching { ThemeMode.valueOf(this[K.theme] ?: "SYSTEM") }.getOrDefault(ThemeMode.SYSTEM),
        dynamicColor = this[K.dynamic] ?: false,
        palette = this[K.palette] ?: "OCEAN",
        currentBookId = this[K.book],
        notifyNewTransactions = this[K.notifyNew] ?: true,
        notifyBudget = this[K.notifyBudget] ?: true,
        notifyRecurring = this[K.notifyRecurring] ?: true,
        dailyReminder = this[K.reminder] ?: true,
        reminderHour = this[K.reminderHour] ?: 21,
        reminderMinute = this[K.reminderMinute] ?: 0,
        serverPush = this[K.serverPush] ?: false,
        appLock = this[K.appLock] ?: false,
        lockAfterSeconds = this[K.lockAfter] ?: 30,
    )

    suspend fun setTheme(mode: ThemeMode) = context.dataStore.edit { it[K.theme] = mode.name }
    suspend fun setDynamicColor(on: Boolean) = context.dataStore.edit { it[K.dynamic] = on }
    suspend fun setPalette(name: String) = context.dataStore.edit { it[K.palette] = name }
    suspend fun setCurrentBook(id: String?) = context.dataStore.edit {
        if (id == null) it.remove(K.book) else it[K.book] = id
    }
    suspend fun setNotifyNew(on: Boolean) = context.dataStore.edit { it[K.notifyNew] = on }
    suspend fun setNotifyBudget(on: Boolean) = context.dataStore.edit { it[K.notifyBudget] = on }
    suspend fun setNotifyRecurring(on: Boolean) = context.dataStore.edit { it[K.notifyRecurring] = on }
    suspend fun setAppLock(on: Boolean) = context.dataStore.edit { it[K.appLock] = on }
    suspend fun setLockAfter(seconds: Int) = context.dataStore.edit { it[K.lockAfter] = seconds }
    suspend fun setServerPush(on: Boolean) = context.dataStore.edit { it[K.serverPush] = on }
    suspend fun setDailyReminder(on: Boolean, hour: Int, minute: Int) = context.dataStore.edit {
        it[K.reminder] = on
        it[K.reminderHour] = hour
        it[K.reminderMinute] = minute
    }

    suspend fun lastCheck(bookId: String): Long? = context.dataStore.data.first()[K.lastCheck(bookId)]
    suspend fun setLastCheck(bookId: String, millis: Long) =
        context.dataStore.edit { it[K.lastCheck(bookId)] = millis }

    /** Returns true the first time it is called for [key]; used so each budget alert fires once. */
    suspend fun markAlertOnce(key: String): Boolean {
        var first = false
        context.dataStore.edit { prefs ->
            val set = prefs[K.budgetAlerts].orEmpty()
            if (key !in set) {
                first = true
                // keep the set small: only remember the latest 200 alerts
                prefs[K.budgetAlerts] = (set + key).toList().takeLast(200).toSet()
            }
        }
        return first
    }
}
