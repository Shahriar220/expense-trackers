package com.example.expensecalculator.ui.recurring

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Autorenew
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.expensecalculator.data.Book
import com.example.expensecalculator.data.Frequency
import com.example.expensecalculator.data.PAYMENT_METHODS
import com.example.expensecalculator.data.RecurringRule
import com.example.expensecalculator.data.TxType
import com.example.expensecalculator.ui.MainViewModel
import com.example.expensecalculator.ui.components.AppCard
import com.example.expensecalculator.ui.components.CategoryBadge
import com.example.expensecalculator.ui.components.EmptyState
import com.example.expensecalculator.ui.components.amountColor
import com.example.expensecalculator.util.currencySymbol
import com.example.expensecalculator.util.formatMoney
import com.example.expensecalculator.util.fullLabel
import com.example.expensecalculator.util.parseAmount
import java.time.LocalDate
import com.example.expensecalculator.util.tr

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RecurringScreen(vm: MainViewModel, onBack: () -> Unit) {
    val book by vm.currentBook.collectAsStateWithLifecycle()
    val rules by vm.rules.collectAsStateWithLifecycle()
    val b = book ?: return
    var editing by remember { mutableStateOf<RecurringRule?>(null) }

    editing?.let { r -> RuleDialog(b, r, onSave = { vm.saveRule(it); editing = null }, onDelete = { vm.deleteRule(r); editing = null }, onDismiss = { editing = null }) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(tr("Recurring")) },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, tr("Back")) } },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
            )
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = {
                    editing = RecurringRule("", "", 0.0, TxType.EXPENSE, "bills", "Bank", Frequency.MONTHLY, LocalDate.now(), true, "")
                },
                icon = { Icon(Icons.Filled.Add, null) }, text = { Text(tr("Add")) },
            )
        },
        containerColor = MaterialTheme.colorScheme.background,
    ) { pad ->
        if (rules.isEmpty()) {
            EmptyState(
                Icons.Filled.Autorenew, tr("No recurring transactions"),
                tr("Add rent, bills, subscriptions or salary once — they'll be added automatically on schedule for everyone."),
                Modifier.padding(pad),
            )
            return@Scaffold
        }
        LazyColumn(
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = pad.calculateTopPadding(), bottom = 96.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            items(rules, key = { it.id }) { r ->
                val c = b.category(r.categoryId)
                AppCard(onClick = { editing = r }) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        CategoryBadge(c)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(r.title.ifBlank { c.label }, style = MaterialTheme.typography.titleSmall)
                            Text(
                                if (r.active) "${r.frequency.label} · " + tr("next {0}", r.nextDate.fullLabel()) else tr("Paused"),
                                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Text(formatMoney(r.amount, b.currency), color = amountColor(r.type), style = MaterialTheme.typography.titleSmall)
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RuleDialog(b: Book, rule: RecurringRule, onSave: (RecurringRule) -> Unit, onDelete: () -> Unit, onDismiss: () -> Unit) {
    var title by remember { mutableStateOf(rule.title) }
    var amount by remember { mutableStateOf(if (rule.amount > 0) rule.amount.toString().removeSuffix(".0") else "") }
    var type by remember { mutableStateOf(rule.type) }
    var cat by remember { mutableStateOf(rule.categoryId) }
    var freq by remember { mutableStateOf(rule.frequency) }
    var payment by remember { mutableStateOf(rule.paymentMethod) }
    var active by remember { mutableStateOf(rule.active) }
    var startOffset by remember { mutableStateOf(0) } // days from today for new rules
    val isNew = rule.id.isBlank()

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (isNew) tr("New recurring") else tr("Edit recurring")) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(type == TxType.EXPENSE, { type = TxType.EXPENSE; cat = "bills" }, { Text(tr("Expense")) })
                    FilterChip(type == TxType.INCOME, { type = TxType.INCOME; cat = "salary" }, { Text(tr("Income")) })
                }
                OutlinedTextField(title, { title = it }, label = { Text(tr("Title (e.g. Rent)")) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(
                    amount, { amount = it }, label = { Text(tr("Amount")) }, singleLine = true,
                    prefix = { Text(currencySymbol(b.currency)) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.fillMaxWidth(),
                )
                Text(tr("Category"), style = MaterialTheme.typography.labelLarge)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    b.categories.filter { it.forIncome == (type == TxType.INCOME) }.forEach { c ->
                        FilterChip(cat == c.id, { cat = c.id }, { Text(c.label) })
                    }
                }
                Text(tr("Repeats"), style = MaterialTheme.typography.labelLarge)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Frequency.entries.forEach { f -> FilterChip(freq == f, { freq = f }, { Text(f.label) }) }
                }
                Text(tr("Paid with"), style = MaterialTheme.typography.labelLarge)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    PAYMENT_METHODS.forEach { p -> FilterChip(payment == p, { payment = p }, { Text(tr(p)) }) }
                }
                if (isNew) {
                    Text(tr("First one"), style = MaterialTheme.typography.labelLarge)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        FilterChip(startOffset == 0, { startOffset = 0 }, { Text(tr("Today")) })
                        FilterChip(startOffset == 1, { startOffset = 1 }, { Text(tr("Tomorrow")) })
                        FilterChip(startOffset == -1, { startOffset = -1 }, { Text(when (freq) {
                            Frequency.DAILY -> tr("Next day")
                            Frequency.WEEKLY -> tr("Next week")
                            Frequency.MONTHLY -> tr("Next month")
                            Frequency.YEARLY -> tr("Next year")
                        }) })
                    }
                } else {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(tr("Active"), Modifier.weight(1f))
                        Switch(active, { active = it })
                    }
                    Text(tr("Next: {0}", rule.nextDate.fullLabel()), style = MaterialTheme.typography.bodySmall)
                }
                Spacer(Modifier.height(4.dp))
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val a = parseAmount(amount) ?: return@Button
                    val next = if (!isNew) rule.nextDate else when (startOffset) {
                        0 -> LocalDate.now()
                        1 -> LocalDate.now().plusDays(1)
                        else -> freq.next(LocalDate.now())
                    }
                    onSave(rule.copy(title = title.trim(), amount = a, type = type, categoryId = cat, frequency = freq,
                        paymentMethod = payment, active = active, nextDate = next))
                },
                enabled = parseAmount(amount) != null,
            ) { Text(tr("Save")) }
        },
        dismissButton = {
            Row {
                if (!isNew) IconButton(onClick = onDelete) { Icon(Icons.Filled.Delete, tr("Delete"), tint = MaterialTheme.colorScheme.error) }
                TextButton(onClick = onDismiss) { Text(tr("Cancel")) }
            }
        },
    )
}
