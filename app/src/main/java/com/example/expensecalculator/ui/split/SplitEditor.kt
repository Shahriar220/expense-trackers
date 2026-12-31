package com.example.expensecalculator.ui.split

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.expensecalculator.data.Person
import com.example.expensecalculator.data.SplitType
import com.example.expensecalculator.data.Transaction
import com.example.expensecalculator.data.TxType
import com.example.expensecalculator.data.Analytics
import com.example.expensecalculator.ui.components.Avatar
import com.example.expensecalculator.ui.theme.LocalMoneyColors
import com.example.expensecalculator.util.formatMoney
import com.example.expensecalculator.util.parseAmount
import kotlin.math.abs
import com.example.expensecalculator.util.amountText
import com.example.expensecalculator.util.tr
import com.example.expensecalculator.util.trn

/** Editable split of one expense. */
@Stable
class SplitState(people: List<Person>, existing: Transaction?) {
    var type by mutableStateOf(existing?.splitType ?: SplitType.EQUAL)
    val included = mutableStateMapOf<String, Boolean>()
    val exact = mutableStateMapOf<String, String>()
    val shares = mutableStateMapOf<String, Int>()

    init {
        val saved = existing?.splits.orEmpty()
        people.forEach { p ->
            val v = saved[p.id]
            included[p.id] = saved.isEmpty() || (v != null && v > 0)
            exact[p.id] = if (existing?.splitType == SplitType.EXACT && v != null) trim(v) else ""
            shares[p.id] = if (existing?.splitType == SplitType.SHARES && v != null) v.toInt().coerceAtLeast(0) else 1
        }
    }

    private fun trim(v: Double) = amountText(v)

    /** The splits map to store, or an error message to show. */
    fun result(amount: Double, people: List<Person>): Pair<Map<String, Double>, String?> = when (type) {
        SplitType.EQUAL -> {
            val ids = people.filter { included[it.id] == true }.map { it.id }
            when {
                ids.isEmpty() -> emptyMap<String, Double>() to tr("Pick at least one person to split with")
                // Everyone included: store empty so people added later aren't left out by accident.
                ids.size == people.size -> emptyMap<String, Double>() to null
                else -> ids.associateWith { 1.0 } to null
            }
        }
        SplitType.EXACT -> {
            val map = people.mapNotNull { p -> parseAmount(exact[p.id].orEmpty())?.takeIf { it > 0 }?.let { p.id to it } }.toMap()
            val diff = amount - map.values.sum()
            if (abs(diff) > 0.009) map to tr("Amounts must add up to the total") else map to null
        }
        SplitType.SHARES -> {
            val map = people.mapNotNull { p -> (shares[p.id] ?: 0).takeIf { it > 0 }?.let { p.id to it.toDouble() } }.toMap()
            if (map.isEmpty()) map to tr("Give at least one person a share") else map to null
        }
    }
}

/** "Paid by" row of avatar chips. */
@Composable
fun PaidByPicker(people: List<Person>, selected: String, myUid: String, onSelect: (String) -> Unit) {
    LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        items(people, key = { it.id }) { p ->
            val sel = p.id == selected
            val cs = MaterialTheme.colorScheme
            val border by animateColorAsState(if (sel) cs.primary else cs.outlineVariant, label = "paidBy")
            Column(
                Modifier.width(72.dp).clip(RoundedCornerShape(18.dp))
                    .background(if (sel) cs.primaryContainer.copy(alpha = 0.6f) else cs.surface)
                    .border(if (sel) 2.dp else 1.dp, border, RoundedCornerShape(18.dp))
                    .clickable { onSelect(p.id) }.padding(vertical = 10.dp, horizontal = 4.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box {
                    Avatar(p.name, 40.dp)
                    if (sel) Box(
                        Modifier.align(Alignment.BottomEnd).size(16.dp).clip(CircleShape).background(cs.primary),
                        contentAlignment = Alignment.Center,
                    ) { Icon(Icons.Filled.Check, null, Modifier.size(11.dp), tint = cs.onPrimary) }
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    if (p.id == myUid) tr("You") else p.name.substringBefore(' '),
                    style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
fun SplitEditor(state: SplitState, people: List<Person>, amount: Double?, currency: String, myUid: String) {
    val cs = MaterialTheme.colorScheme
    val money = LocalMoneyColors.current
    val total = amount ?: 0.0
    val (splits, _) = state.result(total, people)
    // Live preview of each person's part.
    val preview = if (total > 0) Analytics.shareOf(
        Transaction("", TxType.EXPENSE, total, "", "", "", "", java.time.LocalDate.now(), "", "", "", 0, null, state.type, splits),
        people.map { it.id },
    ) else emptyMap()

    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(cs.surface)
            .border(1.dp, cs.outlineVariant.copy(alpha = 0.6f), RoundedCornerShape(24.dp))
            .padding(12.dp).animateContentSize(),
    ) {
        // Segmented split type
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(cs.surfaceVariant).padding(3.dp),
        ) {
            SplitType.entries.forEach { t ->
                val sel = state.type == t
                val bg by animateColorAsState(if (sel) cs.surface else cs.surfaceVariant, label = "seg")
                Box(
                    Modifier.weight(1f).clip(RoundedCornerShape(11.dp)).background(bg)
                        .clickable { state.type = t }.padding(vertical = 9.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        t.label, style = MaterialTheme.typography.labelLarge,
                        color = if (sel) cs.primary else cs.onSurfaceVariant,
                    )
                }
            }
        }
        Spacer(Modifier.height(4.dp))
        if (state.type == SplitType.EQUAL) {
            val all = people.all { state.included[it.id] == true }
            Row(verticalAlignment = Alignment.CenterVertically) {
                val n = people.count { state.included[it.id] == true }
                Text(
                    if (n == 0) tr("Nobody selected") else trn("Split between {0} person", "Split between {0} people", n),
                    style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant,
                    modifier = Modifier.weight(1f).padding(start = 8.dp),
                )
                TextButton(onClick = { people.forEach { state.included[it.id] = !all } }) {
                    Text(if (all) tr("Clear all") else tr("Select all"))
                }
            }
        } else Spacer(Modifier.height(8.dp))

        people.forEach { p ->
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp))
                    .then(
                        if (state.type == SplitType.EQUAL)
                            Modifier.clickable { state.included[p.id] = state.included[p.id] != true }
                        else Modifier
                    )
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Avatar(p.name, 34.dp)
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        if (p.id == myUid) tr("You") else p.name, style = MaterialTheme.typography.bodyLarge,
                        maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                    if (state.type != SplitType.EXACT) {
                        val part = preview[p.id]
                        Text(
                            if (part != null && part > 0) formatMoney(part, currency) else "—",
                            style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant,
                        )
                    }
                }
                when (state.type) {
                    SplitType.EQUAL -> Checkbox(state.included[p.id] == true, { state.included[p.id] = it })
                    SplitType.EXACT -> AmountBox(state.exact[p.id].orEmpty()) { state.exact[p.id] = it }
                    SplitType.SHARES -> Stepper(state.shares[p.id] ?: 0) { state.shares[p.id] = it }
                }
            }
        }

        if (state.type == SplitType.EXACT && total > 0) {
            val left = total - splits.values.sum()
            val ok = abs(left) < 0.01
            Text(
                when {
                    ok -> tr("Adds up to {0} ✓", formatMoney(total, currency))
                    left > 0 -> tr("{0} left to assign", formatMoney(left, currency))
                    else -> tr("{0} too much", formatMoney(-left, currency))
                },
                color = if (ok) money.income else money.expense,
                style = MaterialTheme.typography.labelLarge, textAlign = TextAlign.End,
                modifier = Modifier.fillMaxWidth().padding(8.dp),
            )
        }
    }
}

@Composable
private fun AmountBox(value: String, onChange: (String) -> Unit) {
    val cs = MaterialTheme.colorScheme
    BasicTextField(
        value, { v -> onChange(v.filter { it.isDigit() || it == '.' }) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
        textStyle = TextStyle(color = cs.onSurface, textAlign = TextAlign.End, fontSize = MaterialTheme.typography.bodyLarge.fontSize),
        cursorBrush = SolidColor(cs.primary),
        modifier = Modifier.width(110.dp),
        decorationBox = { inner ->
            Box(
                Modifier.clip(RoundedCornerShape(12.dp)).background(cs.surfaceVariant.copy(alpha = 0.7f))
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                contentAlignment = Alignment.CenterEnd,
            ) {
                if (value.isEmpty()) Text("0", color = cs.outline)
                inner()
            }
        },
    )
}

@Composable
private fun Stepper(value: Int, onChange: (Int) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        FilledTonalIconButton(onClick = { onChange((value - 1).coerceAtLeast(0)) }, modifier = Modifier.size(34.dp)) {
            Icon(Icons.Filled.Remove, tr("Fewer shares"), Modifier.size(18.dp))
        }
        Text(
            value.toString(), style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center,
            modifier = Modifier.width(34.dp),
        )
        FilledTonalIconButton(onClick = { onChange((value + 1).coerceAtMost(99)) }, modifier = Modifier.size(34.dp)) {
            Icon(Icons.Filled.Add, tr("More shares"), Modifier.size(18.dp))
        }
    }
}
