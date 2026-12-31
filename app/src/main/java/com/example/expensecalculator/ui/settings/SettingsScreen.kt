package com.example.expensecalculator.ui.settings

import androidx.compose.foundation.shape.RoundedCornerShape
import com.example.expensecalculator.assistant.ASSISTANT_NAME
import androidx.compose.animation.animateColorAsState
import android.app.TimePickerDialog
import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.compose.foundation.clickable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Check
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.Autorenew
import androidx.compose.material.icons.filled.Category
import androidx.compose.material.icons.filled.CloudSync
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material.icons.filled.Group
import androidx.compose.material.icons.filled.TaskAlt
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Savings
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.expensecalculator.data.ThemeMode
import com.example.expensecalculator.data.displayNameOrEmail
import com.example.expensecalculator.notifications.NotificationHelper
import com.example.expensecalculator.ui.MainViewModel
import com.example.expensecalculator.ui.components.AppCard
import com.example.expensecalculator.ui.components.Avatar
import com.example.expensecalculator.ui.components.LanguagePicker
import com.example.expensecalculator.ui.components.SectionTitle
import com.example.expensecalculator.ui.theme.AppPalette
import com.example.expensecalculator.security.AppLock
import com.example.expensecalculator.security.findFragmentActivity
import androidx.compose.material.icons.filled.Fingerprint
import com.example.expensecalculator.util.formatTime
import com.example.expensecalculator.util.tr
import com.example.expensecalculator.util.trn

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    vm: MainViewModel,
    onShare: () -> Unit,
    onBudgets: () -> Unit,
    onRecurring: () -> Unit,
    onCategories: () -> Unit,
    onAssistant: () -> Unit = {},
    onTasks: () -> Unit = {},
) {
    val user by vm.user.collectAsStateWithLifecycle()
    val s by vm.settings.collectAsStateWithLifecycle()
    val book by vm.currentBook.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val settings = s ?: return
    var editName by remember { mutableStateOf(false) }
    var confirmSignOut by remember { mutableStateOf(false) }

    if (editName) {
        var name by remember { mutableStateOf(user?.displayNameOrEmail ?: "") }
        AlertDialog(
            onDismissRequest = { editName = false },
            title = { Text(tr("Your name")) },
            text = { OutlinedTextField(name, { name = it }, singleLine = true, supportingText = { Text(tr("Shown to people you share books with.")) }) },
            confirmButton = { Button(onClick = { vm.updateName(name); editName = false }, enabled = name.isNotBlank()) { Text(tr("Save")) } },
            dismissButton = { TextButton(onClick = { editName = false }) { Text(tr("Cancel")) } },
        )
    }
    if (confirmSignOut) {
        AlertDialog(
            onDismissRequest = { confirmSignOut = false },
            title = { Text(tr("Sign out?")) },
            text = { Text(tr("Your data stays safe in the cloud. Sign back in anytime.")) },
            confirmButton = { TextButton(onClick = { vm.signOut(context); confirmSignOut = false }) { Text(tr("Sign out")) } },
            dismissButton = { TextButton(onClick = { confirmSignOut = false }) { Text(tr("Cancel")) } },
        )
    }

    Column(Modifier.fillMaxSize()) {
        TopAppBar(
            title = { Text(tr("More")) },
            colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
        )
        LazyColumn(contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 96.dp)) {
            item {
                AppCard {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Avatar(user?.displayNameOrEmail ?: "?", 52.dp)
                        Spacer(Modifier.width(14.dp))
                        Column(Modifier.weight(1f)) {
                            Text(user?.displayNameOrEmail ?: "", style = MaterialTheme.typography.titleMedium)
                            Text(user?.email ?: "", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        IconButton(onClick = { editName = true }) { Icon(Icons.Filled.Edit, tr("Edit name")) }
                    }
                }
            }
            book?.let { b ->
                item {
                    SectionTitle("${b.emoji} ${b.name}")
                    AppCard(padding = PaddingValues(vertical = 4.dp)) {
                        Column {
                            NavRow(Icons.Filled.AutoAwesome, ASSISTANT_NAME, tr("Ask about spending, or add entries in plain words"), onAssistant)
                            NavRow(Icons.Filled.TaskAlt, tr("Tasks"), tr("Shared to-dos with due dates and owners"), onTasks)
                            NavRow(Icons.Filled.Group, tr("Share & members"), trn("{0} member · roles and invites", "{0} members · roles and invites", b.memberIds.size), onShare)
                            NavRow(Icons.Filled.Savings, tr("Budgets"), tr("Monthly and per-category limits"), onBudgets)
                            NavRow(Icons.Filled.Autorenew, tr("Recurring"), tr("Rent, bills, salary, subscriptions"), onRecurring)
                            NavRow(Icons.Filled.Category, tr("Categories"), tr("Create your own categories"), onCategories)
                            NavRow(Icons.Filled.FileDownload, tr("Export all to CSV"), tr("Share to Gmail, Drive, Sheets…")) { vm.exportCsv(context, true) }
                        }
                    }
                }
            }
            item {
                SectionTitle(tr("Notifications"))
                AppCard(padding = PaddingValues(vertical = 4.dp)) {
                    Column {
                        if (!NotificationHelper.canPost(context) && Build.VERSION.SDK_INT >= 33) {
                            NavRow(Icons.Filled.NotificationsActive, tr("Notifications are off"), tr("Tap to allow them in system settings")) {
                                context.startActivity(
                                    Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                                )
                            }
                        }
                        ToggleRow(tr("When others add transactions"), tr("Know when your partner spends"), settings.notifyNewTransactions, vm::setNotifyNew)
                        ToggleRow(tr("Budget alerts"), tr("At 80% and 100% of a budget"), settings.notifyBudget, vm::setNotifyBudget)
                        ToggleRow(tr("Recurring added"), tr("When a bill is added automatically"), settings.notifyRecurring, vm::setNotifyRecurring)
                        ToggleRow(
                            tr("Daily reminder"),
                            tr("At {0} if you haven't logged anything", formatTime(settings.reminderHour, settings.reminderMinute)),
                            settings.dailyReminder,
                            onChange = { vm.setDailyReminder(it, settings.reminderHour, settings.reminderMinute) },
                        )
                        if (settings.dailyReminder) {
                            NavRow(Icons.Filled.Schedule, tr("Reminder time"), formatTime(settings.reminderHour, settings.reminderMinute)) {
                                TimePickerDialog(context, { _, h, m -> vm.setDailyReminder(true, h, m) },
                                    settings.reminderHour, settings.reminderMinute, false).show()
                            }
                        }
                        HorizontalDivider(Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.outlineVariant)
                        ToggleRow(
                            tr("Instant push (Cloud Functions)"),
                            tr("Turn on only after deploying the functions/ folder. Otherwise the app checks every ~15 minutes."),
                            settings.serverPush, vm::setServerPush, Icons.Filled.CloudSync,
                        )
                    }
                }
            }
            item {
                SectionTitle(tr("Security"))
                SecurityCard(settings.appLock, settings.lockAfterSeconds, vm)
            }
            item {
                SectionTitle(tr("Language"))
                AppCard { LanguagePicker() }
            }
            item {
                SectionTitle(tr("Appearance"))
                AppCard {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Filled.Palette, null, tint = MaterialTheme.colorScheme.primary)
                            Spacer(Modifier.width(12.dp))
                            Text(tr("Theme"), style = MaterialTheme.typography.titleSmall)
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            ThemeMode.entries.forEach { m ->
                                FilterChip(settings.themeMode == m, { vm.setTheme(m) }, { Text(when (m) {
                                    ThemeMode.SYSTEM -> tr("System")
                                    ThemeMode.LIGHT -> tr("Light")
                                    ThemeMode.DARK -> tr("Dark")
                                }) })
                            }
                        }
                        Spacer(Modifier.height(4.dp))
                        Text(tr("Color palette"), style = MaterialTheme.typography.titleSmall)
                        PalettePicker(
                            selected = if (settings.dynamicColor) null else AppPalette.from(settings.palette),
                            onSelect = { vm.setPalette(it.name) },
                        )
                        if (Build.VERSION.SDK_INT >= 31) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(tr("Use wallpaper colors instead"), Modifier.weight(1f))
                                Switch(settings.dynamicColor, vm::setDynamicColor)
                            }
                        }
                    }
                }
            }
            item {
                Spacer(Modifier.height(16.dp))
                AppCard(padding = PaddingValues(vertical = 4.dp)) {
                    NavRow(Icons.AutoMirrored.Filled.Logout, tr("Sign out"), null) { confirmSignOut = true }
                }
                Text(
                    tr("Expense Tracker 1.0 · data synced with Firebase"),
                    style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(16.dp),
                )
            }
        }
    }
}

@Composable
private fun NavRow(icon: ImageVector, title: String, subtitle: String?, onClick: () -> Unit) {
    ListItem(
        headlineContent = { Text(title) },
        supportingContent = subtitle?.let { { Text(it) } },
        leadingContent = { Icon(icon, null, tint = MaterialTheme.colorScheme.primary) },
        trailingContent = { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null) },
        colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surface),
        modifier = Modifier.padding(horizontal = 4.dp).clickable(onClick = onClick),
    )
}

@Composable
private fun ToggleRow(title: String, subtitle: String, checked: Boolean, onChange: (Boolean) -> Unit, icon: ImageVector? = null) {
    ListItem(
        headlineContent = { Text(title) },
        supportingContent = { Text(subtitle) },
        leadingContent = icon?.let { { Icon(it, null, tint = MaterialTheme.colorScheme.primary) } },
        trailingContent = { Switch(checked, onChange) },
        colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surface),
        modifier = Modifier.padding(horizontal = 4.dp).clickable { onChange(!checked) },
    )
}

/** Gradient swatches; the selected one grows and shows a check. */
@Composable
private fun PalettePicker(selected: AppPalette?, onSelect: (AppPalette) -> Unit) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        AppPalette.entries.forEach { p ->
            val isSel = p == selected
            val scale by animateFloatAsState(if (isSel) 1.12f else 1f, spring(dampingRatio = 0.5f), label = "swatch")
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.clip(MaterialTheme.shapes.medium).clickable { onSelect(p) }.padding(6.dp),
            ) {
                Box(
                    Modifier.size(44.dp).scale(scale).clip(CircleShape)
                        .background(Brush.linearGradient(p.gradient))
                        .then(
                            if (isSel) Modifier.border(3.dp, MaterialTheme.colorScheme.onSurface.copy(alpha = 0.8f), CircleShape)
                            else Modifier
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    if (isSel) Icon(Icons.Filled.Check, null, tint = Color.White, modifier = Modifier.size(22.dp))
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    p.label, style = MaterialTheme.typography.labelSmall,
                    color = if (isSel) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun SecurityCard(enabled: Boolean, lockAfter: Int, vm: MainViewModel) {
    val context = LocalContext.current
    val hasFingerprint = remember { AppLock.hasBiometrics(context) }
    var problem by remember { mutableStateOf<String?>(null) }

    fun toggle(on: Boolean) {
        problem = null
        val activity = context.findFragmentActivity() ?: return
        when (AppLock.availability(context)) {
            AppLock.Availability.READY -> AppLock.prompt(
                activity,
                if (on) tr("Turn on fingerprint lock") else tr("Turn off fingerprint lock"),
                tr("Confirm it's you"),
                onSuccess = { vm.setAppLock(on) },
                onError = { problem = it },
            )
            AppLock.Availability.NOT_ENROLLED, AppLock.Availability.NO_HARDWARE, AppLock.Availability.UNAVAILABLE ->
                if (on) problem = tr("Set up a fingerprint or screen lock in your phone's Settings first.")
                else vm.setAppLock(false)
        }
    }

    AppCard(padding = PaddingValues(vertical = 4.dp)) {
        Column {
            ToggleRow(
                if (hasFingerprint) tr("Fingerprint lock") else tr("App lock"),
                if (hasFingerprint) tr("Ask for your fingerprint when opening the app (phone PIN works too)")
                else tr("Ask for your phone's PIN when opening the app"),
                enabled, onChange = ::toggle, icon = Icons.Filled.Fingerprint,
            )
            problem?.let {
                Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp))
            }
            if (enabled) {
                Text(tr("Lock again after leaving the app"), style = MaterialTheme.typography.labelLarge,
                    modifier = Modifier.padding(start = 20.dp, top = 4.dp))
                // Equal-width segments so all four options always fit, even on small phones.
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)
                        .clip(RoundedCornerShape(14.dp)).background(MaterialTheme.colorScheme.surfaceVariant)
                        .padding(3.dp),
                ) {
                    listOf(0 to tr("Instantly"), 30 to tr("30 sec"), 60 to tr("1 min"), 300 to tr("5 min")).forEach { (sec, label) ->
                        val sel = lockAfter == sec
                        val bg by animateColorAsState(
                            if (sel) MaterialTheme.colorScheme.surface else MaterialTheme.colorScheme.surfaceVariant, label = "lockSeg",
                        )
                        Box(
                            Modifier.weight(1f).clip(RoundedCornerShape(11.dp)).background(bg)
                                .clickable { vm.setLockAfter(sec) }.padding(vertical = 10.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                label, maxLines = 1, softWrap = false,
                                style = MaterialTheme.typography.labelMedium,
                                color = if (sel) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }
    }
}
