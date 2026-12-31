package com.example.expensecalculator.ui.home

import androidx.compose.foundation.background
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import com.example.expensecalculator.assistant.ASSISTANT_NAME
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ReceiptLong
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.MenuBook
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material.icons.filled.TaskAlt
import androidx.compose.material3.Button
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.expensecalculator.data.Analytics
import com.example.expensecalculator.data.Book
import com.example.expensecalculator.ui.MainViewModel
import com.example.expensecalculator.ui.books.BookEditorDialog
import com.example.expensecalculator.ui.books.BookSwitcherSheet
import com.example.expensecalculator.ui.books.ConfirmEmailCard
import com.example.expensecalculator.ui.books.InviteBanner
import com.example.expensecalculator.ui.books.JoinBookDialog
import com.example.expensecalculator.ui.components.AnimatedMoney
import com.example.expensecalculator.ui.components.AppLogoLoader
import com.example.expensecalculator.ui.split.BalanceSummaryCard
import com.example.expensecalculator.ui.components.AppCard
import com.example.expensecalculator.ui.components.Avatar
import com.example.expensecalculator.ui.components.BudgetBar
import com.example.expensecalculator.ui.components.CategoryBadge
import com.example.expensecalculator.ui.components.DailySpark
import com.example.expensecalculator.ui.components.EmptyState
import com.example.expensecalculator.ui.components.SectionTitle
import com.example.expensecalculator.ui.components.TransactionRow
import com.example.expensecalculator.ui.components.colorValue
import com.example.expensecalculator.ui.theme.LocalHeroGradient
import com.example.expensecalculator.ui.theme.LightStatusBarIcons
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.statusBars
import androidx.compose.runtime.derivedStateOf
import androidx.compose.ui.platform.LocalDensity
import com.example.expensecalculator.util.formatMoney
import com.example.expensecalculator.util.label
import java.time.YearMonth
import com.example.expensecalculator.util.tr

@Composable
fun HomeScreen(
    vm: MainViewModel,
    onOpenTx: (String) -> Unit,
    onSeeAll: () -> Unit,
    onShare: () -> Unit,
    onBudgets: () -> Unit,
    onAdd: () -> Unit,
    onBalances: () -> Unit = {},
    onAssistant: () -> Unit = {},
    onTasks: () -> Unit = {},
) {
    val books by vm.books.collectAsStateWithLifecycle()
    val book by vm.currentBook.collectAsStateWithLifecycle()
    val invites by vm.invites.collectAsStateWithLifecycle()
    val emailConfirmed by vm.emailConfirmed.collectAsStateWithLifecycle()
    val month by vm.month.collectAsStateWithLifecycle()
    val txs by vm.monthTxs.collectAsStateWithLifecycle()
    val user by vm.user.collectAsStateWithLifecycle()
    val balances by vm.balances.collectAsStateWithLifecycle()
    val tasks by vm.tasks.collectAsStateWithLifecycle()

    var showSwitcher by rememberSaveable { mutableStateOf(false) }
    var showCreate by rememberSaveable { mutableStateOf(false) }
    var showJoin by rememberSaveable { mutableStateOf(false) }

    val unconfirmedEmail = user?.email?.takeIf { emailConfirmed == false && it.isNotBlank() }
    if (showSwitcher) BookSwitcherSheet(
        books.orEmpty(), book?.id, vm::selectBook, { showCreate = true }, { showJoin = true }, { showSwitcher = false },
        myUid = user?.uid, invites = invites, onAcceptInvite = vm::acceptInvite,
        unconfirmedEmail = unconfirmedEmail, onSendConfirmation = vm::sendConfirmation, onCheckConfirmation = vm::checkConfirmation,
    )
    if (showCreate) BookEditorDialog(tr("New book"), showType = true, showInvites = true, onConfirm = vm::createBook, onDismiss = { showCreate = false })
    if (showJoin) JoinBookDialog(onJoin = { vm.joinWithCode(it) }, onDismiss = { showJoin = false })

    val b = book
    if (b == null && books == null && invites.isEmpty()) {
        AppLogoLoader(tr("Loading your books…"))
        return
    }
    if (b == null) {
        Column(Modifier.fillMaxSize().statusBarsPadding().padding(16.dp)) {
            invites.forEach { inv ->
                InviteBanner(inv, { vm.acceptInvite(inv) }, { vm.declineInvite(inv) })
                Spacer(Modifier.height(12.dp))
            }
            unconfirmedEmail?.let { ConfirmEmailCard(it, vm::sendConfirmation, vm::checkConfirmation) }
            if (books == null) {
                LinearProgressIndicator(Modifier.fillMaxWidth().padding(top = 24.dp))
            } else {
                EmptyState(
                    Icons.Filled.MenuBook, tr("Create your first book"),
                    tr("A book is a shared expense sheet. Make one for your household and invite your partner, or join one with a code."),
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Button(onClick = { showCreate = true }) { Text(tr("Create a book")) }
                        Spacer(Modifier.height(8.dp))
                        OutlinedButton(onClick = { showJoin = true }) { Text(tr("Join with invite code")) }
                    }
                }
            }
        }
        return
    }

    val summary = Analytics.summary(txs)
    val budget = Analytics.budgetStatus(b, txs)
    val topCats = Analytics.byCategory(b, txs).take(4)
    val projected = Analytics.projectedSpend(txs, month)

    // White status bar icons only while the gradient header is behind the status bar.
    val listState = rememberLazyListState()
    val statusBarPx = WindowInsets.statusBars.getTop(LocalDensity.current)
    val heroUnderStatusBar by remember {
        derivedStateOf {
            val first = listState.layoutInfo.visibleItemsInfo.firstOrNull()
            first == null || (first.index == 0 && first.offset + first.size > statusBarPx)
        }
    }
    LightStatusBarIcons(heroUnderStatusBar)

    Box(Modifier.fillMaxSize()) {
    LazyColumn(
        Modifier.fillMaxSize(),
        state = listState,
        contentPadding = PaddingValues(bottom = 96.dp),
    ) {
        item {
            Hero(
                b, month, summary.balance, summary.income, summary.expense, budget.budget, budget.ratio,
                onSwitch = { showSwitcher = true }, onShare = onShare, onShift = vm::shiftMonth,
            )
        }
        items(invites, key = { "inv" + it.id }) { inv ->
            Box(Modifier.padding(horizontal = 16.dp, vertical = 6.dp)) {
                InviteBanner(inv, { vm.acceptInvite(inv) }, { vm.declineInvite(inv) })
            }
        }
        if (b.splitMode) {
            item {
                Box(Modifier.padding(horizontal = 16.dp, vertical = 6.dp)) {
                    BalanceSummaryCard(b, balances, user?.uid ?: "", onBalances)
                }
            }
        }
        if (b.memberIds.size == 1 && b.guests.isEmpty()) {
            item {
                Box(Modifier.padding(horizontal = 16.dp, vertical = 6.dp)) {
                    AppCard(onClick = onShare) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Filled.PersonAdd, null, tint = MaterialTheme.colorScheme.primary)
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text(tr("Share this book"), style = MaterialTheme.typography.titleSmall)
                                Text(
                                    tr("Invite your spouse or family — expenses sync to everyone instantly."),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }
            }
        }
        item {
            Box(Modifier.padding(horizontal = 16.dp, vertical = 6.dp)) {
                TasksSummaryCard(tasks.orEmpty(), onTasks)
            }
        }
        if (txs.isNotEmpty()) {
            item {
                Column(Modifier.padding(horizontal = 16.dp)) {
                    SectionTitle(tr("Daily spending")) {
                        projected?.let {
                            Text(
                                tr("On track for {0}", formatMoney(it, b.currency)),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    AppCard {
                        DailySpark(Analytics.dailyExpenses(txs, month), MaterialTheme.colorScheme.primary)
                    }
                }
            }
        }
        if (topCats.isNotEmpty()) {
            item {
                Column(Modifier.padding(horizontal = 16.dp)) {
                    SectionTitle(tr("Top categories")) {
                        TextButton(onClick = onBudgets) { Text(tr("Budgets")) }
                    }
                    AppCard {
                        Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                            topCats.forEach { ct ->
                                val limit = b.categoryBudgets[ct.category.id]
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    CategoryBadge(ct.category, 36.dp)
                                    Spacer(Modifier.width(12.dp))
                                    Column(Modifier.weight(1f)) {
                                        Row {
                                            Text(ct.category.label, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                                            Text(formatMoney(ct.amount, b.currency), style = MaterialTheme.typography.titleSmall)
                                        }
                                        Spacer(Modifier.height(6.dp))
                                        if (limit != null && limit > 0) {
                                            BudgetBar((ct.amount / limit).toFloat(), height = 6.dp)
                                        } else {
                                            LinearProgressIndicator(
                                                progress = { ct.share },
                                                modifier = Modifier.fillMaxWidth().height(6.dp).clip(CircleShape),
                                                color = ct.category.colorValue,
                                                trackColor = MaterialTheme.colorScheme.surfaceVariant,
                                                strokeCap = StrokeCap.Round, gapSize = 0.dp, drawStopIndicator = {},
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
        item {
            SectionTitle(
                tr("Recent"), Modifier.padding(horizontal = 16.dp),
            ) { if (txs.isNotEmpty()) TextButton(onClick = onSeeAll) { Text(tr("See all")) } }
        }
        if (txs.isEmpty()) {
            item {
                EmptyState(
                    Icons.AutoMirrored.Filled.ReceiptLong, tr("No transactions in {0}", month.label()),
                    tr("Tap + to add your first expense. Everyone in this book will see it."),
                ) { Button(onClick = onAdd) { Text(tr("Add expense")) } }
            }
        } else {
            item {
                Box(Modifier.padding(horizontal = 16.dp)) {
                    AppCard(padding = PaddingValues(4.dp)) {
                        Column {
                            txs.take(6).forEach { tx ->
                                TransactionRow(tx, b, user?.uid) { onOpenTx(tx.id) }
                            }
                        }
                    }
                }
            }
        }
    }
    // Shows its name at the top of the list and shrinks to the icon once the user scrolls.
    val atTop by remember { derivedStateOf { !listState.canScrollBackward } }
    ExtendedFloatingActionButton(
        onClick = onAssistant,
        expanded = atTop,
        icon = { Icon(Icons.Filled.AutoAwesome, null) },
        text = { Text(tr("Ask {0}", ASSISTANT_NAME)) },
        modifier = Modifier.align(Alignment.BottomEnd).padding(16.dp).semantics { contentDescription = tr("Ask {0}", ASSISTANT_NAME) },
    )
    }
}

@Composable
private fun Hero(
    book: Book, month: YearMonth, balance: Double, income: Double, expense: Double,
    budget: Double, ratio: Float, onSwitch: () -> Unit, onShare: () -> Unit, onShift: (Long) -> Unit,
) {
    Box(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(bottomStart = 32.dp, bottomEnd = 32.dp))
            .background(Brush.linearGradient(LocalHeroGradient.current))
            .statusBarsPadding()
            .padding(horizontal = 20.dp, vertical = 12.dp)
    ) {
        Column {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Row(
                    Modifier.weight(1f).clip(RoundedCornerShape(12.dp)).clickable(onClick = onSwitch).padding(vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        "${book.emoji} ${book.name}", color = Color.White,
                        style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, false),
                    )
                    Icon(Icons.Filled.KeyboardArrowDown, tr("Switch book"), tint = Color.White)
                }
                Row(Modifier.clickable(onClick = onShare), verticalAlignment = Alignment.CenterVertically) {
                    book.memberIds.take(3).forEachIndexed { i, uid ->
                        Box(Modifier.offset(x = (-8 * i).dp)) {
                            Avatar(book.memberName(uid), 32.dp, Color.White.copy(alpha = 0.9f))
                        }
                    }
                    IconButton(onClick = onShare, modifier = Modifier.offset(x = (-8 * (book.memberIds.take(3).size - 1)).dp)) {
                        Icon(Icons.Filled.PersonAdd, tr("Share"), tint = Color.White)
                    }
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "‹", color = Color.White, style = MaterialTheme.typography.headlineSmall,
                    modifier = Modifier.clip(CircleShape).clickable { onShift(-1) }.padding(horizontal = 8.dp),
                )
                Text(month.label(), color = Color.White.copy(alpha = 0.9f), style = MaterialTheme.typography.labelLarge)
                if (month < YearMonth.now()) {
                    Text(
                        "›", color = Color.White, style = MaterialTheme.typography.headlineSmall,
                        modifier = Modifier.clip(CircleShape).clickable { onShift(1) }.padding(horizontal = 8.dp),
                    )
                }
            }
            Spacer(Modifier.height(4.dp))
            Text(tr("Balance"), color = Color.White.copy(alpha = 0.8f), style = MaterialTheme.typography.labelLarge)
            AnimatedMoney(balance, book.currency, MaterialTheme.typography.displaySmall, Color.White)
            Spacer(Modifier.height(16.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                HeroStat(Icons.Filled.ArrowDownward, tr("Income"), income, book.currency, Modifier.weight(1f))
                HeroStat(Icons.Filled.ArrowUpward, tr("Spent"), expense, book.currency, Modifier.weight(1f))
            }
            if (budget > 0) {
                Spacer(Modifier.height(16.dp))
                Row {
                    Text(tr("Budget {0}% used", (ratio * 100).toInt()), color = Color.White, style = MaterialTheme.typography.labelMedium, modifier = Modifier.weight(1f))
                    Text(
                        if (expense <= budget) tr("{0} left", formatMoney(budget - expense, book.currency))
                        else tr("{0} over", formatMoney(expense - budget, book.currency)),
                        color = Color.White, style = MaterialTheme.typography.labelMedium,
                    )
                }
                Spacer(Modifier.height(6.dp))
                LinearProgressIndicator(
                    progress = { ratio.coerceIn(0f, 1f) },
                    modifier = Modifier.fillMaxWidth().height(8.dp).clip(CircleShape),
                    color = if (ratio >= 1f) Color(0xFFFFE4E6) else Color.White,
                    trackColor = Color.White.copy(alpha = 0.25f),
                    strokeCap = StrokeCap.Round, gapSize = 0.dp, drawStopIndicator = {},
                )
            }
            Spacer(Modifier.height(12.dp))
        }
    }
}

@Composable
private fun HeroStat(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, value: Double, currency: String, modifier: Modifier) {
    Row(
        modifier.clip(RoundedCornerShape(16.dp)).background(Color.White.copy(alpha = 0.15f)).padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(32.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.2f)), contentAlignment = Alignment.Center) {
            Icon(icon, null, tint = Color.White, modifier = Modifier.size(18.dp))
        }
        Spacer(Modifier.width(10.dp))
        Column {
            Text(label, color = Color.White.copy(alpha = 0.8f), style = MaterialTheme.typography.labelSmall)
            AnimatedMoney(value, currency, MaterialTheme.typography.titleSmall, Color.White)
        }
    }
}

/** One line about the book's tasks, opening the Tasks screen. */
@Composable
private fun TasksSummaryCard(tasks: List<com.example.expensecalculator.data.WorkTask>, onClick: () -> Unit) {
    val today = java.time.LocalDate.now()
    val c = com.example.expensecalculator.data.TaskQueries.counts(tasks, today, com.example.expensecalculator.ui.tasks.localFirstDay())
    val cs = MaterialTheme.colorScheme
    AppCard(onClick = onClick) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Filled.TaskAlt, null, tint = cs.primary)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(tr("Tasks"), style = MaterialTheme.typography.titleSmall)
                Text(
                    when {
                        tasks.isEmpty() -> tr("Plan to-dos with everyone in this book")
                        c.open == 0 -> tr("All done")
                        else -> buildList {
                            add(tr("{0} open", c.open))
                            if (c.dueToday > 0) add(tr("{0} due today", c.dueToday))
                        }.joinToString(" · ")
                    },
                    style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant,
                )
            }
            if (c.overdue > 0) Text(
                tr("{0} overdue", c.overdue), style = MaterialTheme.typography.labelMedium, color = cs.error,
            )
        }
    }
}
