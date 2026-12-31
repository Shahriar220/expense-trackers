package com.example.expensecalculator.ui.transactions

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SearchOff
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.expensecalculator.data.TxType
import com.example.expensecalculator.ui.MainViewModel
import com.example.expensecalculator.ui.components.AppCard
import com.example.expensecalculator.ui.components.CategoryBadge
import com.example.expensecalculator.ui.components.EmptyState
import com.example.expensecalculator.ui.components.MonthSwitcher
import com.example.expensecalculator.ui.components.TransactionRow
import com.example.expensecalculator.ui.theme.LocalMoneyColors
import com.example.expensecalculator.util.formatMoney
import com.example.expensecalculator.util.friendlyLabel
import com.example.expensecalculator.util.formatSigned
import com.example.expensecalculator.util.tr
import com.example.expensecalculator.util.trn

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TransactionsScreen(vm: MainViewModel, onOpenTx: (String) -> Unit) {
    val book by vm.currentBook.collectAsStateWithLifecycle()
    val month by vm.month.collectAsStateWithLifecycle()
    val txs by vm.monthTxs.collectAsStateWithLifecycle()
    val user by vm.user.collectAsStateWithLifecycle()
    val context = LocalContext.current

    var query by rememberSaveable { mutableStateOf("") }
    var type by rememberSaveable { mutableStateOf<String?>(null) }
    var categoryId by rememberSaveable { mutableStateOf<String?>(null) }
    var memberId by rememberSaveable { mutableStateOf<String?>(null) }
    var exportMenu by rememberSaveable { mutableStateOf(false) }

    val b = book ?: return
    val filtered = txs.filter { t ->
        (type == null || t.type.key == type) &&
            (categoryId == null || t.categoryId == categoryId) &&
            (memberId == null || t.paidBy == memberId) &&
            (query.isBlank() || listOf(t.title, t.note, b.category(t.categoryId).label, t.createdByName, t.paymentMethod, tr(t.paymentMethod))
                .any { it.contains(query.trim(), ignoreCase = true) } ||
                t.amount.toString().startsWith(query.trim()))
    }
    val usedCategories = txs.map { it.categoryId }.distinct().map { b.category(it) }
    val money = LocalMoneyColors.current

    Column(Modifier.fillMaxSize()) {
        TopAppBar(
            title = { Text(tr("Transactions")) },
            actions = {
                Box {
                    IconButton(onClick = { exportMenu = true }) { Icon(Icons.Filled.FileDownload, tr("Export")) }
                    DropdownMenu(exportMenu, { exportMenu = false }) {
                        DropdownMenuItem({ Text(tr("Export this month (CSV)")) }, { exportMenu = false; vm.exportCsv(context, false) })
                        DropdownMenuItem({ Text(tr("Export everything (CSV)")) }, { exportMenu = false; vm.exportCsv(context, true) })
                    }
                }
            },
            colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
        )
        MonthSwitcher(month, vm::shiftMonth, Modifier.align(Alignment.CenterHorizontally))
        OutlinedTextField(
            query, { query = it },
            placeholder = { Text(tr("Search title, note, category, person…")) },
            leadingIcon = { Icon(Icons.Filled.Search, null) },
            trailingIcon = { if (query.isNotEmpty()) IconButton(onClick = { query = "" }) { Icon(Icons.Filled.Clear, tr("Clear")) } },
            singleLine = true, shape = MaterialTheme.shapes.extraLarge,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
        )
        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            item { FilterChip(type == null, { type = null }, { Text(tr("All")) }) }
            item { FilterChip(type == TxType.EXPENSE.key, { type = TxType.EXPENSE.key }, { Text(tr("Expenses")) }) }
            item { FilterChip(type == TxType.INCOME.key, { type = TxType.INCOME.key }, { Text(tr("Income")) }) }
            if (b.memberIds.size > 1) {
                items(b.memberIds) { uid ->
                    FilterChip(
                        memberId == uid, { memberId = if (memberId == uid) null else uid },
                        { Text(if (uid == user?.uid) tr("Paid by me") else tr("Paid by {0}", b.memberName(uid).substringBefore(' '))) },
                    )
                }
            }
        }
        if (usedCategories.size > 1) {
            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(usedCategories, key = { it.id }) { c ->
                    FilterChip(
                        categoryId == c.id, { categoryId = if (categoryId == c.id) null else c.id },
                        { Text(c.label) }, leadingIcon = { CategoryBadge(c, 20.dp) },
                    )
                }
            }
        }

        if (filtered.isEmpty()) {
            EmptyState(
                Icons.Filled.SearchOff, tr("Nothing here"),
                if (txs.isEmpty()) tr("No transactions this month yet.") else tr("No transactions match your filters."),
            )
            return@Column
        }

        val total = filtered.sumOf { when (it.type) { TxType.INCOME -> it.amount; TxType.EXPENSE -> -it.amount; TxType.SETTLEMENT -> 0.0 } }
        Text(
            trn("{0} transaction · net {1}", "{0} transactions · net {1}", filtered.size, formatMoney(total, b.currency)),
            style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
        )
        LazyColumn(
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 96.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            filtered.groupBy { it.date }.forEach { (date, list) ->
                item(key = date.toString()) {
                    Column {
                        Row(Modifier.padding(horizontal = 4.dp, vertical = 6.dp)) {
                            Text(date.friendlyLabel(), style = MaterialTheme.typography.labelLarge, modifier = Modifier.weight(1f))
                            val dayOut = list.filter { it.type == TxType.EXPENSE }.sumOf { it.amount }
                            if (dayOut > 0) Text(
                                formatSigned("-", dayOut, b.currency),
                                style = MaterialTheme.typography.labelLarge, color = money.expense,
                            )
                        }
                        AppCard(padding = PaddingValues(4.dp)) {
                            Column { list.forEach { tx -> TransactionRow(tx, b, user?.uid) { onOpenTx(tx.id) } } }
                        }
                    }
                }
            }
        }
    }
}
