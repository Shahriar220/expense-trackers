package com.example.expensecalculator.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.draw.scale
import androidx.compose.ui.text.TextStyle
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.TrendingUp
import androidx.compose.material.icons.filled.AccountBalance
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.ChildCare
import androidx.compose.material.icons.filled.Coffee
import androidx.compose.material.icons.filled.DirectionsCar
import androidx.compose.material.icons.filled.ElectricBolt
import androidx.compose.material.icons.filled.FitnessCenter
import androidx.compose.material.icons.filled.Flight
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Label
import androidx.compose.material.icons.filled.LocalHospital
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material.icons.filled.Pets
import androidx.compose.material.icons.filled.Redeem
import androidx.compose.material.icons.filled.Restaurant
import androidx.compose.material.icons.filled.Savings
import androidx.compose.material.icons.filled.School
import androidx.compose.material.icons.filled.ShoppingBag
import androidx.compose.material.icons.filled.ShoppingCart
import androidx.compose.material.icons.filled.Smartphone
import androidx.compose.material.icons.filled.Spa
import androidx.compose.material.icons.filled.Store
import androidx.compose.material.icons.filled.Work
import androidx.compose.material.icons.filled.Autorenew
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.expensecalculator.data.Book
import com.example.expensecalculator.data.Category
import com.example.expensecalculator.data.Transaction
import com.example.expensecalculator.data.TxType
import com.example.expensecalculator.data.Analytics
import androidx.compose.material.icons.filled.Handshake
import com.example.expensecalculator.ui.theme.LocalMoneyColors
import com.example.expensecalculator.util.formatMoney
import com.example.expensecalculator.util.label
import java.time.YearMonth
import com.example.expensecalculator.util.tr

fun categoryIcon(key: String): ImageVector = when (key) {
    "restaurant" -> Icons.Filled.Restaurant
    "cart" -> Icons.Filled.ShoppingCart
    "car" -> Icons.Filled.DirectionsCar
    "bolt" -> Icons.Filled.ElectricBolt
    "home" -> Icons.Filled.Home
    "bag" -> Icons.Filled.ShoppingBag
    "health" -> Icons.Filled.LocalHospital
    "school" -> Icons.Filled.School
    "movie" -> Icons.Filled.Movie
    "flight" -> Icons.Filled.Flight
    "child" -> Icons.Filled.ChildCare
    "gift" -> Icons.Filled.Redeem
    "spa" -> Icons.Filled.Spa
    "work" -> Icons.Filled.Work
    "store" -> Icons.Filled.Store
    "trending" -> Icons.AutoMirrored.Filled.TrendingUp
    "savings" -> Icons.Filled.Savings
    "pets" -> Icons.Filled.Pets
    "fitness" -> Icons.Filled.FitnessCenter
    "phone" -> Icons.Filled.Smartphone
    "coffee" -> Icons.Filled.Coffee
    "build" -> Icons.Filled.Build
    "bank" -> Icons.Filled.AccountBalance
    "label" -> Icons.Filled.Label
    else -> Icons.Filled.MoreHoriz
}

val Category.colorValue: Color get() = Color(color)

/** Who paid whom, for a settle-up payment. */
fun settledLabel(tx: Transaction, book: Book, myUid: String?): String = when (myUid) {
    tx.paidBy -> tr("You paid {0}", book.memberName(tx.settledTo))
    tx.settledTo -> tr("{0} paid you", book.memberName(tx.paidBy))
    else -> tr("{0} paid {1}", book.memberName(tx.paidBy), book.memberName(tx.settledTo))
}

@Composable
fun CategoryBadge(category: Category, size: Dp = 44.dp) {
    Box(
        modifier = Modifier
            .size(size)
            .clip(RoundedCornerShape(size * 0.32f))
            .background(category.colorValue.copy(alpha = 0.16f)),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            categoryIcon(category.icon), contentDescription = null,
            tint = category.colorValue, modifier = Modifier.size(size * 0.5f)
        )
    }
}

@Composable
fun Avatar(name: String, size: Dp = 36.dp, color: Color = MaterialTheme.colorScheme.primaryContainer) {
    Box(
        Modifier.size(size).clip(CircleShape).background(color),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            name.trim().split(" ").filter { it.isNotBlank() }.take(2)
                .joinToString("") { it.first().uppercase() }.ifBlank { "?" },
            style = if (size > 40.dp) MaterialTheme.typography.titleMedium else MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onPrimaryContainer,
        )
    }
}

@Composable
fun amountColor(type: TxType): Color =
    if (type == TxType.INCOME) LocalMoneyColors.current.income else MaterialTheme.colorScheme.onSurface

@Composable
fun TransactionRow(tx: Transaction, book: Book, myUid: String?, onClick: () -> Unit) {
    val cat = book.category(tx.categoryId)
    val cs = MaterialTheme.colorScheme
    val money = LocalMoneyColors.current
    fun who(id: String?) = if (id == myUid) tr("You") else book.memberName(id)
    val settlement = tx.type == TxType.SETTLEMENT
    // In split books, show what this expense means for me, Splitwise-style.
    val myPart: Pair<String, Color>? = if (book.splitMode && tx.type == TxType.EXPENSE && myUid != null) {
        val mine = Analytics.shareOf(tx, book.peopleIds)[myUid] ?: 0.0
        when {
            tx.paidBy == myUid && tx.amount - mine > 0.009 -> tr("you lent {0}", formatMoney(tx.amount - mine, book.currency)) to money.income
            tx.paidBy != myUid && mine > 0.009 -> tr("you owe {0}", formatMoney(mine, book.currency)) to money.expense
            tx.paidBy != myUid -> tr("not involved") to cs.onSurfaceVariant
            else -> null
        }
    } else null

    Row(
        Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.medium)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (settlement) {
            Box(
                Modifier.size(44.dp).clip(RoundedCornerShape(14.dp)).background(cs.primaryContainer),
                contentAlignment = Alignment.Center,
            ) { Icon(Icons.Filled.Handshake, null, tint = cs.onPrimaryContainer) }
        } else CategoryBadge(cat)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    if (settlement) settledLabel(tx, book, myUid) else tx.title.ifBlank { cat.label },
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, false),
                )
                if (tx.recurringId != null) {
                    Spacer(Modifier.width(4.dp))
                    Icon(
                        Icons.Filled.Autorenew, tr("Recurring"), Modifier.size(14.dp),
                        tint = cs.onSurfaceVariant,
                    )
                }
            }
            val sub = buildList {
                if (settlement) add(tr("Settle up"))
                else {
                    add(cat.label)
                    if (book.splitMode) add(tr("paid by {0}", if (tx.paidBy == myUid) tr("you") else book.memberName(tx.paidBy))) else if (book.memberIds.size > 1) add(who(tx.paidBy))
                }
                add(tr(tx.paymentMethod))
            }.joinToString(" · ")
            Text(
                sub, style = MaterialTheme.typography.bodySmall,
                color = cs.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.width(8.dp))
        Column(horizontalAlignment = Alignment.End) {
            Text(
                when (tx.type) {
                    TxType.INCOME -> "+"
                    TxType.EXPENSE -> "-"
                    TxType.SETTLEMENT -> ""
                } + formatMoney(tx.amount, book.currency),
                style = MaterialTheme.typography.titleSmall,
                color = if (settlement) cs.onSurfaceVariant else amountColor(tx.type),
            )
            myPart?.let { (text, color) -> Text(text, style = MaterialTheme.typography.labelSmall, color = color) }
        }
    }
}

@Composable
fun MonthSwitcher(month: YearMonth, onShift: (Long) -> Unit, modifier: Modifier = Modifier) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = { onShift(-1) }) {
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, tr("Previous month"))
        }
        Text(
            month.label(), style = MaterialTheme.typography.titleMedium,
            textAlign = TextAlign.Center, modifier = Modifier.width(150.dp),
        )
        IconButton(onClick = { onShift(1) }, enabled = month < YearMonth.now()) {
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, tr("Next month"))
        }
    }
}

@Composable
fun SectionTitle(text: String, modifier: Modifier = Modifier, trailing: @Composable (() -> Unit)? = null) {
    Row(
        modifier.fillMaxWidth().padding(top = 20.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(text, style = MaterialTheme.typography.titleMedium)
        trailing?.invoke()
    }
}

@Composable
fun AppCard(
    modifier: Modifier = Modifier,
    padding: PaddingValues = PaddingValues(16.dp),
    onClick: (() -> Unit)? = null,
    content: @Composable () -> Unit,
) {
    val colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    val shape = MaterialTheme.shapes.large
    if (onClick != null) {
        // Cards gently squish when pressed so taps feel responsive.
        val interaction = remember { MutableInteractionSource() }
        val pressed by interaction.collectIsPressedAsState()
        val scale by animateFloatAsState(if (pressed) 0.97f else 1f, spring(dampingRatio = 0.6f), label = "press")
        Card(
            onClick = onClick, modifier = modifier.fillMaxWidth().scale(scale), shape = shape, colors = colors,
            interactionSource = interaction,
        ) {
            Box(Modifier.padding(padding)) { content() }
        }
    } else {
        Card(modifier = modifier.fillMaxWidth(), shape = shape, colors = colors) {
            Box(Modifier.padding(padding)) { content() }
        }
    }
}

/** Money text that counts up/down to its new value instead of jumping. */
@Composable
fun AnimatedMoney(
    amount: Double,
    currency: String,
    style: TextStyle,
    color: Color = Color.Unspecified,
    prefix: String = "",
    modifier: Modifier = Modifier,
) {
    val anim = remember { Animatable(0f) }
    LaunchedEffect(amount) { anim.animateTo(amount.toFloat(), tween(700, easing = FastOutSlowInEasing)) }
    val shown = if (anim.isRunning) anim.value.toDouble() else amount
    Text(prefix + formatMoney(shown, currency), style = style, color = color, modifier = modifier, maxLines = 1)
}

@Composable
fun BudgetBar(ratio: Float, modifier: Modifier = Modifier, height: Dp = 8.dp) {
    val money = LocalMoneyColors.current
    val color = when {
        ratio >= 1f -> money.expense
        ratio >= 0.8f -> money.warning
        else -> MaterialTheme.colorScheme.primary
    }
    val animColor by animateColorAsState(color, tween(400), label = "budgetColor")
    val animRatio by animateFloatAsState(ratio.coerceIn(0f, 1f), tween(700, easing = FastOutSlowInEasing), label = "budget")
    LinearProgressIndicator(
        progress = { animRatio },
        modifier = modifier.fillMaxWidth().height(height).clip(CircleShape),
        color = animColor,
        trackColor = MaterialTheme.colorScheme.surfaceVariant,
        strokeCap = StrokeCap.Round,
        gapSize = 0.dp,
        drawStopIndicator = {},
    )
}

@Composable
fun EmptyState(icon: ImageVector, title: String, message: String, modifier: Modifier = Modifier, action: @Composable (() -> Unit)? = null) {
    Column(
        modifier.fillMaxWidth().padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            Modifier.size(72.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primaryContainer),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, null, Modifier.size(36.dp), tint = MaterialTheme.colorScheme.primary)
        }
        Spacer(Modifier.height(16.dp))
        Text(title, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
        Spacer(Modifier.height(6.dp))
        Text(
            message, style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (action != null) {
            Spacer(Modifier.height(16.dp))
            action()
        }
    }
}

@Composable
fun StatPill(label: String, value: String, color: Color, modifier: Modifier = Modifier) {
    Column(modifier) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.titleMedium, color = color, fontWeight = FontWeight.Bold)
    }
}
