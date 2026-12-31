package com.example.expensecalculator.ui.budget

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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
import com.example.expensecalculator.data.Analytics
import com.example.expensecalculator.data.TxType
import com.example.expensecalculator.ui.MainViewModel
import com.example.expensecalculator.ui.components.AppCard
import com.example.expensecalculator.ui.components.BudgetBar
import com.example.expensecalculator.ui.components.CategoryBadge
import com.example.expensecalculator.ui.components.SectionTitle
import com.example.expensecalculator.ui.theme.LocalMoneyColors
import com.example.expensecalculator.util.currencySymbol
import com.example.expensecalculator.util.formatMoney
import com.example.expensecalculator.util.label
import com.example.expensecalculator.util.parseAmount
import com.example.expensecalculator.util.amountText
import com.example.expensecalculator.util.tr

private data class BudgetEdit(val title: String, val current: Double?, val onSave: (Double?) -> Unit)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BudgetScreen(vm: MainViewModel, onBack: () -> Unit) {
    val book by vm.currentBook.collectAsStateWithLifecycle()
    val txs by vm.monthTxs.collectAsStateWithLifecycle()
    val month by vm.month.collectAsStateWithLifecycle()
    val b = book ?: return
    var editing by remember { mutableStateOf<BudgetEdit?>(null) }
    val money = LocalMoneyColors.current

    val spentByCat = txs.filter { it.type == TxType.EXPENSE }.groupBy { it.categoryId }
        .mapValues { (_, l) -> l.sumOf { it.amount } }
    val overall = Analytics.budgetStatus(b, txs)

    editing?.let { e ->
        var text by remember(e) { mutableStateOf(e.current?.takeIf { it > 0 }?.let { amountText(it) } ?: "") }
        AlertDialog(
            onDismissRequest = { editing = null },
            title = { Text(e.title) },
            text = {
                OutlinedTextField(
                    text, { text = it }, prefix = { Text(currencySymbol(b.currency)) },
                    label = { Text(tr("Monthly limit")) }, singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                )
            },
            confirmButton = { Button(onClick = { e.onSave(parseAmount(text)); editing = null }) { Text(tr("Save")) } },
            dismissButton = {
                Row {
                    if (e.current != null && e.current > 0) TextButton(onClick = { e.onSave(null); editing = null }) { Text(tr("Remove")) }
                    TextButton(onClick = { editing = null }) { Text(tr("Cancel")) }
                }
            },
        )
    }

    Column(Modifier.fillMaxSize()) {
        TopAppBar(
            title = { Text(tr("Budgets")) },
            navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, tr("Back")) } },
            colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
        )
        LazyColumn(contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 32.dp)) {
            item {
                Text(
                    tr("Budgets are shared by everyone in {0}. You'll get a notification at 80% and 100%.", b.name),
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                SectionTitle(tr("Overall · {0}", month.label()))
                AppCard(onClick = { editing = BudgetEdit(tr("Monthly budget"), b.monthlyBudget) { vm.setMonthlyBudget(it ?: 0.0) } }) {
                    Column {
                        if (b.monthlyBudget > 0) {
                            Row {
                                Text(formatMoney(overall.spent, b.currency), style = MaterialTheme.typography.headlineSmall, modifier = Modifier.weight(1f))
                                Text(tr("of {0}", formatMoney(b.monthlyBudget, b.currency)), style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.align(Alignment.Bottom))
                            }
                            Spacer(Modifier.height(10.dp))
                            BudgetBar(overall.ratio, height = 10.dp)
                            Spacer(Modifier.height(6.dp))
                            Text(
                                if (overall.remaining >= 0) tr("{0} left", formatMoney(overall.remaining, b.currency))
                                else tr("{0} over budget", formatMoney(-overall.remaining, b.currency)),
                                color = if (overall.remaining >= 0) money.income else money.expense,
                                style = MaterialTheme.typography.labelLarge,
                            )
                        } else {
                            Text(tr("Set a monthly budget"), style = MaterialTheme.typography.titleSmall)
                            Text(tr("Tap to choose a spending limit for the whole book."), style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
                SectionTitle(tr("By category"))
            }
            val cats = b.categories.filter { !it.forIncome }
                .sortedWith(compareByDescending<com.example.expensecalculator.data.Category> { b.categoryBudgets.containsKey(it.id) }
                    .thenByDescending { spentByCat[it.id] ?: 0.0 })
            items(cats, key = { it.id }) { c ->
                val limit = b.categoryBudgets[c.id]
                val spent = spentByCat[c.id] ?: 0.0
                Row(
                    Modifier.fillMaxWidth()
                        .clickable { editing = BudgetEdit(tr("{0} budget", c.label), limit) { vm.setCategoryBudget(c.id, it) } }
                        .padding(vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    CategoryBadge(c, 40.dp)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row {
                            Text(c.label, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                            Text(
                                if (limit != null) "${formatMoney(spent, b.currency)} / ${formatMoney(limit, b.currency)}"
                                else if (spent > 0) formatMoney(spent, b.currency) else tr("Set limit"),
                                style = MaterialTheme.typography.labelLarge,
                                color = if (limit == null) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                            )
                        }
                        if (limit != null) BudgetBar((spent / limit).toFloat(), height = 6.dp)
                    }
                }
            }
        }
    }
}
