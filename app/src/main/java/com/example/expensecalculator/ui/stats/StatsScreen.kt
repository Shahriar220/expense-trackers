package com.example.expensecalculator.ui.stats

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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Handshake
import androidx.compose.material.icons.filled.PieChart
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.expensecalculator.data.Analytics
import com.example.expensecalculator.data.TxType
import com.example.expensecalculator.ui.MainViewModel
import com.example.expensecalculator.ui.components.AppCard
import com.example.expensecalculator.ui.components.Avatar
import com.example.expensecalculator.ui.components.BarChart
import com.example.expensecalculator.ui.components.BarGroup
import com.example.expensecalculator.ui.components.CategoryBadge
import com.example.expensecalculator.ui.components.ChartSlice
import com.example.expensecalculator.ui.components.DonutChart
import com.example.expensecalculator.ui.components.EmptyState
import com.example.expensecalculator.ui.components.LegendDot
import com.example.expensecalculator.ui.components.MonthSwitcher
import com.example.expensecalculator.ui.components.SectionTitle
import com.example.expensecalculator.ui.components.StatPill
import com.example.expensecalculator.ui.components.colorValue
import com.example.expensecalculator.ui.theme.LocalMoneyColors
import com.example.expensecalculator.util.formatCompact
import com.example.expensecalculator.util.formatMoney
import com.example.expensecalculator.util.shortLabel
import com.example.expensecalculator.util.formatDecimal
import com.example.expensecalculator.util.formatSigned
import com.example.expensecalculator.util.localDigits
import com.example.expensecalculator.util.tr
import com.example.expensecalculator.util.trn

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StatsScreen(vm: MainViewModel) {
    val book by vm.currentBook.collectAsStateWithLifecycle()
    val month by vm.month.collectAsStateWithLifecycle()
    val txs by vm.monthTxs.collectAsStateWithLifecycle()
    val range by vm.rangeTxs.collectAsStateWithLifecycle()
    val user by vm.user.collectAsStateWithLifecycle()
    var type by rememberSaveable { mutableStateOf(TxType.EXPENSE) }
    val b = book ?: return
    val money = LocalMoneyColors.current

    val cats = Analytics.byCategory(b, txs, type)
    val total = cats.sumOf { it.amount }
    val summary = Analytics.summary(txs)
    val trend = Analytics.monthlyTrend(range.orEmpty(), month, 6)
    val shares = Analytics.memberShares(b, txs)
    val settlements = Analytics.settlements(shares)
    val avgDaily = if (txs.isEmpty()) 0.0 else summary.expense /
        (if (month == java.time.YearMonth.now()) java.time.LocalDate.now().dayOfMonth else month.lengthOfMonth())
    val savingsRate = if (summary.income > 0) (summary.balance / summary.income * 100).toInt() else null

    Column(Modifier.fillMaxSize()) {
        TopAppBar(
            title = { Text(tr("Insights")) },
            colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
        )
        MonthSwitcher(month, vm::shiftMonth, Modifier.align(Alignment.CenterHorizontally))
        LazyColumn(contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 96.dp)) {
            item {
                AppCard {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        StatPill(tr("Spent"), formatMoney(summary.expense, b.currency), money.expense)
                        StatPill(tr("Avg / day"), formatMoney(avgDaily, b.currency), MaterialTheme.colorScheme.onSurface)
                        StatPill(
                            tr("Savings"), savingsRate?.let { localDigits("$it%") } ?: "—",
                            if ((savingsRate ?: 0) >= 0) money.income else money.expense,
                        )
                    }
                }
            }
            item {
                Row(Modifier.padding(top = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(type == TxType.EXPENSE, { type = TxType.EXPENSE }, { Text(tr("Spending")) })
                    FilterChip(type == TxType.INCOME, { type = TxType.INCOME }, { Text(tr("Income")) })
                }
            }
            if (cats.isEmpty()) {
                item {
                    EmptyState(Icons.Filled.PieChart, tr("No data yet"), tr("Add some transactions to see where your money goes."))
                }
            } else {
                item {
                    Spacer(Modifier.height(12.dp))
                    AppCard {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            DonutChart(
                                cats.map { ChartSlice(it.amount.toFloat(), it.category.colorValue) },
                                size = 200.dp,
                            ) {
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    Text(tr("Total"), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    Text(formatMoney(total, b.currency), style = MaterialTheme.typography.titleLarge)
                                }
                            }
                            Spacer(Modifier.height(16.dp))
                            cats.forEachIndexed { i, ct ->
                                if (i > 0) HorizontalDivider(Modifier.padding(vertical = 8.dp), color = MaterialTheme.colorScheme.outlineVariant)
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    CategoryBadge(ct.category, 36.dp)
                                    Spacer(Modifier.width(12.dp))
                                    Column(Modifier.weight(1f)) {
                                        Text(ct.category.label, style = MaterialTheme.typography.titleSmall)
                                        Text(trn("{0} transaction", "{0} transactions", ct.count),
                                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                    Column(horizontalAlignment = Alignment.End) {
                                        Text(formatMoney(ct.amount, b.currency), style = MaterialTheme.typography.titleSmall)
                                        Text("${formatDecimal(ct.share * 100.0, 1)}%", style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                }
                            }
                        }
                    }
                }
            }
            item {
                SectionTitle(tr("Last 6 months"))
                AppCard {
                    Column {
                        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                            LegendDot(money.income, tr("Income"))
                            LegendDot(money.expense, tr("Expense"))
                        }
                        Spacer(Modifier.height(12.dp))
                        BarChart(
                            trend.map { (m, s) -> BarGroup(m.shortLabel(), listOf(s.income.toFloat(), s.expense.toFloat())) },
                            listOf(money.income, money.expense),
                            valueLabel = { formatCompact(it.toDouble()) },
                        )
                    }
                }
            }
            if (b.memberIds.size > 1 && summary.expense > 0) {
                item {
                    SectionTitle(tr("Who paid"))
                    AppCard {
                        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            shares.forEach { s ->
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Avatar(s.name)
                                    Spacer(Modifier.width(12.dp))
                                    Column(Modifier.weight(1f)) {
                                        Text(if (s.uid == user?.uid) tr("You") else s.name, style = MaterialTheme.typography.titleSmall)
                                        Text(tr("Paid {0} · share {1}", formatMoney(s.paid, b.currency), formatMoney(s.fairShare, b.currency)),
                                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                    Text(
                                        formatSigned(if (s.balance >= 0) "+" else "", s.balance, b.currency),
                                        color = if (s.balance >= 0) money.income else money.expense,
                                        style = MaterialTheme.typography.titleSmall,
                                    )
                                }
                            }
                            if (settlements.isNotEmpty()) {
                                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(Icons.Filled.Handshake, null, tint = MaterialTheme.colorScheme.primary)
                                    Spacer(Modifier.width(8.dp))
                                    Text(tr("To split equally"), style = MaterialTheme.typography.titleSmall)
                                }
                                settlements.forEach { st ->
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Text(if (st.fromUid == user?.uid) tr("You") else b.memberName(st.fromUid), Modifier.weight(1f))
                                        Icon(Icons.AutoMirrored.Filled.ArrowForward, null, Modifier.padding(horizontal = 8.dp))
                                        Text(if (st.toUid == user?.uid) tr("You") else b.memberName(st.toUid), Modifier.weight(1f))
                                        Text(formatMoney(st.amount, b.currency), style = MaterialTheme.typography.titleSmall)
                                    }
                                }
                            }
                        }
                    }
                }
            }
            val byMethod = txs.filter { it.type == TxType.EXPENSE }.groupBy { it.paymentMethod }
                .mapValues { (_, l) -> l.sumOf { it.amount } }.toList().sortedByDescending { it.second }
            if (byMethod.isNotEmpty()) {
                item {
                    SectionTitle(tr("By payment method"))
                    AppCard {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            byMethod.forEach { (m, v) ->
                                Row {
                                    Text(m, Modifier.weight(1f))
                                    Text(formatMoney(v, b.currency), style = MaterialTheme.typography.titleSmall)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
