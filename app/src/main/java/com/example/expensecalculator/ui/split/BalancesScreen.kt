package com.example.expensecalculator.ui.split

import com.example.expensecalculator.data.Permission
import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Celebration
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Handshake
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.expensecalculator.data.Analytics
import com.example.expensecalculator.data.Book
import com.example.expensecalculator.data.PAYMENT_METHODS
import com.example.expensecalculator.data.PersonBalance
import com.example.expensecalculator.data.Settlement
import com.example.expensecalculator.data.Transaction
import com.example.expensecalculator.data.TxType
import com.example.expensecalculator.ui.MainViewModel
import com.example.expensecalculator.ui.components.AnimatedMoney
import com.example.expensecalculator.ui.components.AppCard
import com.example.expensecalculator.ui.components.AppSheet
import com.example.expensecalculator.ui.components.Avatar
import com.example.expensecalculator.ui.components.SectionTitle
import com.example.expensecalculator.ui.components.SheetLabel
import com.example.expensecalculator.ui.components.settledLabel
import com.example.expensecalculator.ui.theme.LocalHeroGradient
import com.example.expensecalculator.ui.theme.LocalMoneyColors
import com.example.expensecalculator.util.formatMoney
import com.example.expensecalculator.util.fullLabel
import com.example.expensecalculator.util.parseAmount
import kotlin.math.abs
import com.example.expensecalculator.util.asciiDigits
import com.example.expensecalculator.util.tr

private fun Book.label(id: String, myUid: String) = if (id == myUid) tr("You") else memberName(id).substringBefore(' ')

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BalancesScreen(vm: MainViewModel, onBack: () -> Unit, onOpenTx: (String) -> Unit) {
    val book by vm.currentBook.collectAsStateWithLifecycle()
    val balances by vm.balances.collectAsStateWithLifecycle()
    val all by vm.allTxs.collectAsStateWithLifecycle()
    val user by vm.user.collectAsStateWithLifecycle()
    val b = book ?: return
    val myUid = user?.uid ?: ""
    val context = LocalContext.current

    val plan = Analytics.settlements(balances)
    val canSettle = b.canAdd(myUid, TxType.EXPENSE)
    val canPeople = b.can(myUid, Permission.MANAGE_BOOK)
    val totalSpent = all.orEmpty().filter { it.type == TxType.EXPENSE }.sumOf { it.amount }
    val payments = all.orEmpty().filter { it.type == TxType.SETTLEMENT }

    var settle by remember { mutableStateOf<Settlement?>(null) }
    var addPerson by remember { mutableStateOf(false) }
    var removeGuest by remember { mutableStateOf<String?>(null) }

    settle?.let { s -> SettleSheet(vm, b, myUid, s) { settle = null } }
    if (addPerson) AddPersonSheet(onAdd = vm::addGuest) { addPerson = false }
    removeGuest?.let { id ->
        AlertDialog(
            onDismissRequest = { removeGuest = null },
            title = { Text(tr("Remove {0}?", b.memberName(id))) },
            text = { Text(tr("Only possible when they aren't part of any expense.")) },
            confirmButton = { TextButton({ vm.removeGuest(id); removeGuest = null }) { Text(tr("Remove"), color = MaterialTheme.colorScheme.error) } },
            dismissButton = { TextButton({ removeGuest = null }) { Text(tr("Cancel")) } },
        )
    }

    Column(Modifier.fillMaxSize()) {
        TopAppBar(
            title = { Text(tr("Balances")) },
            navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, tr("Back")) } },
            actions = {
                IconButton(onClick = {
                    val text = summaryText(b, balances, plan, totalSpent)
                    context.startActivity(
                        Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text), tr("Share balances"))
                    )
                }) { Icon(Icons.Filled.Share, tr("Share summary")) }
            },
            colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
        )
        LazyColumn(
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item { BalanceHero(b, balances, myUid, totalSpent) }

            item {
                SectionTitle(tr("Settle up"))
                if (plan.isEmpty()) {
                    AppCard {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Filled.Celebration, null, tint = MaterialTheme.colorScheme.primary)
                            Spacer(Modifier.width(12.dp))
                            Text(
                                if (totalSpent > 0) tr("Everyone is settled up.") else tr("Add a group expense and balances show up here."),
                                style = MaterialTheme.typography.bodyMedium,
                            )
                        }
                    }
                } else AppCard(padding = PaddingValues(vertical = 6.dp)) {
                    Column {
                        plan.forEach { s -> SettlementRow(b, s, myUid, if (canSettle) ({ settle = s }) else null) }
                    }
                }
            }

            item {
                SectionTitle(tr("Everyone")) {
                    if (canPeople) TextButton(onClick = { addPerson = true }) {
                        Icon(Icons.Filled.PersonAdd, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text(tr("Add person"))
                    }
                }
                AppCard(padding = PaddingValues(vertical = 6.dp)) {
                    Column {
                        balances.forEach { p ->
                            PersonRow(b, p, myUid, onRemove = if (p.isGuest && canPeople) ({ removeGuest = p.id }) else null)
                        }
                    }
                }
                Text(
                    tr("Add friends who don't use the app by name. Only you and other members see them."),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = 8.dp, top = 6.dp),
                )
            }

            if (canSettle) item {
                OutlinedButton(
                    onClick = { settle = Settlement(myUid, b.peopleIds.firstOrNull { it != myUid } ?: myUid, 0.0) },
                    modifier = Modifier.fillMaxWidth().height(52.dp), shape = MaterialTheme.shapes.medium,
                ) { Icon(Icons.Filled.Handshake, null); Spacer(Modifier.width(8.dp)); Text(tr("Record a payment")) }
            }

            if (payments.isNotEmpty()) {
                item { SectionTitle(tr("Payments")) }
                items(payments.take(20), key = { it.id }) { t ->
                    AppCard(onClick = { onOpenTx(t.id) }, padding = PaddingValues(horizontal = 14.dp, vertical = 12.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Filled.Handshake, null, tint = MaterialTheme.colorScheme.primary)
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text(settledLabel(t, b, myUid), style = MaterialTheme.typography.titleSmall)
                                Text("${t.date.fullLabel()} · ${tr(t.paymentMethod)}", style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Text(formatMoney(t.amount, b.currency), style = MaterialTheme.typography.titleSmall)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun BalanceHero(b: Book, balances: List<PersonBalance>, myUid: String, totalSpent: Double) {
    val me = balances.firstOrNull { it.id == myUid }
    val net = me?.net ?: 0.0
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(28.dp))
            .background(Brush.linearGradient(LocalHeroGradient.current)).padding(20.dp),
    ) {
        Text(
            when {
                net > 0.009 -> tr("You're owed")
                net < -0.009 -> tr("You owe")
                else -> tr("You're all settled up")
            },
            color = Color.White.copy(alpha = 0.9f), style = MaterialTheme.typography.titleMedium,
        )
        if (abs(net) > 0.009) AnimatedMoney(abs(net), b.currency, MaterialTheme.typography.displaySmall, Color.White)
        else Text("🎉", style = MaterialTheme.typography.displaySmall)
        Spacer(Modifier.height(14.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            HeroChip(tr("Group spent"), formatMoney(totalSpent, b.currency), Modifier.weight(1f))
            HeroChip(tr("You paid"), formatMoney(me?.paid ?: 0.0, b.currency), Modifier.weight(1f))
            HeroChip(tr("Your share"), formatMoney(me?.share ?: 0.0, b.currency), Modifier.weight(1f))
        }
    }
}

@Composable
private fun HeroChip(label: String, value: String, modifier: Modifier) {
    Column(modifier.clip(RoundedCornerShape(14.dp)).background(Color.White.copy(alpha = 0.16f)).padding(10.dp)) {
        Text(label, color = Color.White.copy(alpha = 0.85f), style = MaterialTheme.typography.labelSmall)
        Text(value, color = Color.White, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun SettlementRow(b: Book, s: Settlement, myUid: String, onSettle: (() -> Unit)?) {
    val involvesMe = s.fromUid == myUid || s.toUid == myUid
    val money = LocalMoneyColors.current
    Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Avatar(b.memberName(s.fromUid), 36.dp)
        Icon(
            Icons.AutoMirrored.Filled.ArrowForward, null, Modifier.padding(horizontal = 4.dp).size(16.dp),
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Avatar(b.memberName(s.toUid), 36.dp)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                when (myUid) {
                    s.fromUid -> tr("You pay {0}", b.label(s.toUid, myUid))
                    s.toUid -> tr("{0} pays you", b.label(s.fromUid, myUid))
                    else -> tr("{0} pays {1}", b.label(s.fromUid, myUid), b.label(s.toUid, myUid))
                },
                style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            Text(
                formatMoney(s.amount, b.currency), style = MaterialTheme.typography.bodyMedium,
                color = when {
                    s.fromUid == myUid -> money.expense
                    s.toUid == myUid -> money.income
                    else -> MaterialTheme.colorScheme.onSurfaceVariant
                },
            )
        }
        if (onSettle != null) {
            if (involvesMe) Button(onClick = onSettle, contentPadding = PaddingValues(horizontal = 16.dp)) { Text(tr("Settle")) }
            else FilledTonalButton(onClick = onSettle, contentPadding = PaddingValues(horizontal = 16.dp)) { Text(tr("Settle")) }
        }
    }
}

@Composable
private fun PersonRow(b: Book, p: PersonBalance, myUid: String, onRemove: (() -> Unit)?) {
    val money = LocalMoneyColors.current
    val cs = MaterialTheme.colorScheme
    Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Avatar(p.name, 40.dp)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    if (p.id == myUid) tr("You") else p.name, style = MaterialTheme.typography.titleSmall,
                    maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, false),
                )
                if (p.isGuest) {
                    Spacer(Modifier.width(6.dp))
                    Text(
                        tr("no app"), style = MaterialTheme.typography.labelSmall, color = cs.onSecondaryContainer,
                        modifier = Modifier.clip(CircleShape).background(cs.secondaryContainer).padding(horizontal = 6.dp, vertical = 1.dp),
                    )
                }
            }
            Text(
                tr("Paid {0} · share {1}", formatMoney(p.paid, b.currency), formatMoney(p.share, b.currency)),
                style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.width(8.dp))
        Column(horizontalAlignment = Alignment.End) {
            when {
                p.net > 0.009 -> {
                    Text(tr("gets back"), style = MaterialTheme.typography.labelSmall, color = money.income)
                    Text(formatMoney(p.net, b.currency), style = MaterialTheme.typography.titleSmall, color = money.income)
                }
                p.net < -0.009 -> {
                    Text(tr("owes"), style = MaterialTheme.typography.labelSmall, color = money.expense)
                    Text(formatMoney(-p.net, b.currency), style = MaterialTheme.typography.titleSmall, color = money.expense)
                }
                else -> Text(tr("settled"), style = MaterialTheme.typography.labelLarge, color = cs.onSurfaceVariant)
            }
        }
        if (onRemove != null) IconButton(onClick = onRemove, modifier = Modifier.size(36.dp)) {
            Icon(Icons.Outlined.Close, tr("Remove"), Modifier.size(18.dp), tint = cs.onSurfaceVariant)
        }
    }
}

// ------------------------------------------------------------------ Sheets

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun SettleSheet(vm: MainViewModel, b: Book, myUid: String, initial: Settlement, onDismiss: () -> Unit) {
    var from by remember { mutableStateOf(initial.fromUid) }
    var to by remember { mutableStateOf(initial.toUid) }
    var amountText by remember {
        mutableStateOf(if (initial.amount > 0) com.example.expensecalculator.util.amountText(initial.amount) else "")
    }
    var method by remember { mutableStateOf(PAYMENT_METHODS.first()) }
    var error by remember { mutableStateOf<String?>(null) }

    AppSheet(
        title = tr("Record a payment"),
        subtitle = tr("Money paid back outside the app — cash, bKash, bank transfer…"),
        onDismiss = onDismiss,
    ) { close ->
        SheetLabel(tr("Who paid"))
        PaidByPicker(b.people, from, myUid) { from = it; error = null }
        SheetLabel(tr("Who received"))
        PaidByPicker(b.people.filter { it.id != from }, to, myUid) { to = it; error = null }
        SheetLabel(tr("Amount"))
        OutlinedTextField(
            amountText, { amountText = asciiDigits(it).filter { c -> c in "0123456789.," }; error = null },
            prefix = { Text(com.example.expensecalculator.util.currencySymbol(b.currency) + " ") },
            singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            modifier = Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.medium,
            textStyle = MaterialTheme.typography.headlineSmall,
        )
        SheetLabel(tr("Paid with"))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PAYMENT_METHODS.forEach { m -> FilterChip(method == m, { method = m }, { Text(tr(m)) }) }
        }
        error?.let { Text(it, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(top = 8.dp)) }
        Spacer(Modifier.height(20.dp))
        Button(
            onClick = {
                val a = parseAmount(amountText)
                when {
                    a == null -> error = tr("Enter an amount")
                    from == to -> error = tr("Pick two different people.")
                    else -> { vm.recordSettlement(from, to, a, method); close() }
                }
            },
            modifier = Modifier.fillMaxWidth().height(54.dp), shape = MaterialTheme.shapes.medium,
        ) {
            Icon(Icons.Filled.Handshake, null); Spacer(Modifier.width(8.dp))
            Text(tr("Record payment"), style = MaterialTheme.typography.titleMedium)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddPersonSheet(onAdd: (String) -> Unit, onDismiss: () -> Unit) {
    var name by remember { mutableStateOf("") }
    AppSheet(
        title = tr("Add a person"),
        subtitle = tr("For friends who don't have the app. You can split expenses with them and track what they owe."),
        onDismiss = onDismiss,
    ) { close ->
        OutlinedTextField(
            name, { name = it.take(40) }, placeholder = { Text(tr("Name")) }, singleLine = true,
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words),
            modifier = Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.medium,
        )
        Spacer(Modifier.height(20.dp))
        Button(
            onClick = { onAdd(name.trim()); close() }, enabled = name.isNotBlank(),
            modifier = Modifier.fillMaxWidth().height(54.dp), shape = MaterialTheme.shapes.medium,
        ) { Icon(Icons.Filled.PersonAdd, null); Spacer(Modifier.width(8.dp)); Text(tr("Add")) }
    }
}

// ------------------------------------------------------------------ Settlement detail (opened from lists)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettlementDetail(vm: MainViewModel, b: Book, tx: Transaction, myUid: String, onDone: () -> Unit) {
    var confirm by remember { mutableStateOf(false) }
    if (confirm) AlertDialog(
        onDismissRequest = { confirm = false },
        title = { Text(tr("Delete this payment?")) },
        text = { Text(tr("Balances go back to how they were before it.")) },
        confirmButton = { TextButton({ vm.deleteTransaction(tx); confirm = false; onDone() }) { Text(tr("Delete"), color = MaterialTheme.colorScheme.error) } },
        dismissButton = { TextButton({ confirm = false }) { Text(tr("Cancel")) } },
    )
    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        TopAppBar(
            title = { Text(tr("Payment")) },
            navigationIcon = { IconButton(onClick = onDone) { Icon(Icons.AutoMirrored.Filled.ArrowBack, tr("Back")) } },
            actions = { if (b.canDelete(myUid, tx)) IconButton(onClick = { confirm = true }) { Icon(Icons.Filled.Delete, tr("Delete")) } },
            colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
        )
        Column(
            Modifier.fillMaxWidth().padding(20.dp).clip(RoundedCornerShape(28.dp))
                .background(Brush.linearGradient(LocalHeroGradient.current)).padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.border(3.dp, Color.White.copy(alpha = 0.6f), CircleShape)) { Avatar(b.memberName(tx.paidBy), 56.dp) }
                Icon(Icons.AutoMirrored.Filled.ArrowForward, null, Modifier.padding(horizontal = 12.dp), tint = Color.White)
                Box(Modifier.border(3.dp, Color.White.copy(alpha = 0.6f), CircleShape)) { Avatar(b.memberName(tx.settledTo), 56.dp) }
            }
            Spacer(Modifier.height(14.dp))
            Text(
                settledLabel(tx, b, myUid),
                color = Color.White, style = MaterialTheme.typography.titleMedium,
            )
            Text(formatMoney(tx.amount, b.currency), color = Color.White, style = MaterialTheme.typography.displaySmall)
            Spacer(Modifier.height(6.dp))
            Text(
                "${tx.date.fullLabel()} · ${tr(tx.paymentMethod)}" +
                    if (tx.createdByName.isNotBlank()) " · " + tr("recorded by {0}", if (tx.createdBy == myUid) tr("you") else tx.createdByName) else "",
                color = Color.White.copy(alpha = 0.85f), style = MaterialTheme.typography.bodySmall,
            )
        }
    }
}

// ------------------------------------------------------------------ Home card

/** Compact "who owes whom" card for the Home screen of split books. */
@Composable
fun BalanceSummaryCard(b: Book, balances: List<PersonBalance>, myUid: String, onOpen: () -> Unit) {
    val money = LocalMoneyColors.current
    val net = balances.firstOrNull { it.id == myUid }?.net ?: 0.0
    val plan = Analytics.settlements(balances).filter { it.fromUid == myUid || it.toUid == myUid }.take(3)
    AppCard(onClick = onOpen) {
        Column {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier.size(40.dp).clip(RoundedCornerShape(12.dp)).background(MaterialTheme.colorScheme.primaryContainer),
                    contentAlignment = Alignment.Center,
                ) { Icon(Icons.Filled.Handshake, null, tint = MaterialTheme.colorScheme.onPrimaryContainer) }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(tr("Balances"), style = MaterialTheme.typography.titleSmall)
                    Text(
                        when {
                            net > 0.009 -> tr("You're owed {0}", formatMoney(net, b.currency))
                            net < -0.009 -> tr("You owe {0}", formatMoney(-net, b.currency))
                            else -> tr("You're all settled up")
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = when {
                            net > 0.009 -> money.income
                            net < -0.009 -> money.expense
                            else -> MaterialTheme.colorScheme.onSurfaceVariant
                        },
                    )
                }
                TextButton(onClick = onOpen) { Text(tr("Settle up")) }
            }
            plan.forEach { s ->
                val iOwe = s.fromUid == myUid
                Text(
                    if (iOwe) tr("You owe {0} {1}", b.memberName(s.toUid), formatMoney(s.amount, b.currency))
                    else tr("{0} owes you {1}", b.memberName(s.fromUid), formatMoney(s.amount, b.currency)),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = 52.dp, top = 4.dp),
                )
            }
        }
    }
}

private fun summaryText(b: Book, balances: List<PersonBalance>, plan: List<Settlement>, total: Double): String = buildString {
    appendLine("${b.emoji} ${b.name} — ${tr("Balances")}")
    appendLine(tr("Total spent: {0}", formatMoney(total, b.currency)))
    appendLine()
    balances.forEach { p ->
        val state = when {
            p.net > 0.009 -> tr("gets back {0}", formatMoney(p.net, b.currency))
            p.net < -0.009 -> tr("owes {0}", formatMoney(-p.net, b.currency))
            else -> tr("settled")
        }
        appendLine("• " + tr("{0}: paid {1}, share {2}", p.name, formatMoney(p.paid, b.currency), formatMoney(p.share, b.currency)) + " → $state")
    }
    if (plan.isNotEmpty()) {
        appendLine()
        appendLine(tr("To settle up:"))
        plan.forEach { appendLine("• ${b.memberName(it.fromUid)} → ${b.memberName(it.toUid)}: ${formatMoney(it.amount, b.currency)}") }
    }
    appendLine()
    append(tr("Sent from Expense Tracker"))
}
