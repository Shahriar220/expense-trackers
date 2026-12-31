package com.example.expensecalculator.ui.edit

import androidx.compose.material.icons.filled.Lock
import com.example.expensecalculator.data.Permission
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Notes
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.expensecalculator.assistant.QuickEntry
import com.example.expensecalculator.data.Frequency
import com.example.expensecalculator.data.PAYMENT_METHODS
import com.example.expensecalculator.data.RecurringRule
import com.example.expensecalculator.data.TxType
import com.example.expensecalculator.data.SplitType
import com.example.expensecalculator.ui.split.PaidByPicker
import com.example.expensecalculator.ui.split.SettlementDetail
import com.example.expensecalculator.ui.split.SplitEditor
import com.example.expensecalculator.ui.split.SplitState
import com.example.expensecalculator.ui.MainViewModel
import com.example.expensecalculator.ui.components.CategoryBadge
import com.example.expensecalculator.ui.components.colorValue
import com.example.expensecalculator.ui.components.rememberSpeechInput
import com.example.expensecalculator.ui.theme.LocalMoneyColors
import com.example.expensecalculator.util.currencySymbol
import com.example.expensecalculator.util.formatMoney
import com.example.expensecalculator.util.fullLabel
import com.example.expensecalculator.util.friendlyLabel
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import com.example.expensecalculator.util.asciiDigits
import com.example.expensecalculator.util.localDigits
import com.example.expensecalculator.util.plainNumber
import com.example.expensecalculator.util.tr

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun AddEditScreen(vm: MainViewModel, txId: String?, onDone: () -> Unit) {
    val book by vm.currentBook.collectAsStateWithLifecycle()
    val user by vm.user.collectAsStateWithLifecycle()
    val b = book ?: return
    val existing = remember(txId) { txId?.let { vm.findTransaction(it) } }
    // An entry the assistant prepared: it only fills the form; the user still taps Save.
    val draft = remember(txId) { if (txId == null) vm.takeDraft() else null }
    val myUid = user?.uid ?: ""
    if (existing?.type == TxType.SETTLEMENT) {
        SettlementDetail(vm, b, existing, myUid, onDone)
        return
    }
    val people = b.people
    val canExpense = b.canAdd(myUid, TxType.EXPENSE)
    val canIncome = b.canAdd(myUid, TxType.INCOME)
    val readOnly = existing != null && !b.canEdit(myUid, existing)
    val canDelete = existing != null && b.canDelete(myUid, existing)
    val canRecurring = b.can(myUid, Permission.MANAGE_BOOK)
    val splitState = remember(txId, people.size) { SplitState(people, existing) }

    var type by rememberSaveable {
        mutableStateOf(existing?.type ?: draft?.type ?: if (!canExpense && canIncome) TxType.INCOME else TxType.EXPENSE)
    }
    var amountText by rememberSaveable { mutableStateOf((existing?.amount ?: draft?.amount)?.let(::amountInput) ?: "") }
    var title by rememberSaveable { mutableStateOf(existing?.title ?: draft?.title ?: "") }
    var categoryId by rememberSaveable { mutableStateOf(existing?.categoryId ?: draft?.categoryId) }
    var note by rememberSaveable { mutableStateOf(existing?.note ?: "") }
    var payment by rememberSaveable { mutableStateOf(existing?.paymentMethod ?: draft?.paymentMethod ?: PAYMENT_METHODS.first()) }
    var dateEpochDay by rememberSaveable { mutableStateOf((existing?.date ?: draft?.date ?: LocalDate.now()).toEpochDay()) }
    var paidBy by rememberSaveable { mutableStateOf(existing?.paidBy ?: draft?.paidBy ?: myUid) }
    var recurring by rememberSaveable { mutableStateOf(false) }
    var frequency by rememberSaveable { mutableStateOf(Frequency.MONTHLY) }
    var showDate by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val date = LocalDate.ofEpochDay(dateEpochDay)

    val amount = evaluate(amountText)
    val categories = b.categories.filter { it.forIncome == (type == TxType.INCOME) || it.id == "other" }
    val money = LocalMoneyColors.current
    val accent = if (type == TxType.INCOME) money.income else money.expense
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { if (existing == null) runCatching { focus.requestFocus() } }

    // Fills the form from a spoken sentence, with the assistant's rules. The user still taps Save.
    val speak = rememberSpeechInput(tr("Say it: “lunch 350 taka yesterday”")) { text ->
        val d = QuickEntry.parse(text, b, myUid, LocalDate.now())
        if (d == null) {
            title = text
            error = tr("Didn't hear an amount. Type it, or say something like “lunch 350”.")
        } else {
            if (if (d.type == TxType.INCOME) canIncome else canExpense) {
                type = d.type
                categoryId = d.categoryId
            }
            amountText = amountInput(d.amount)
            title = d.title
            payment = d.paymentMethod
            dateEpochDay = d.date.toEpochDay()
            paidBy = d.paidBy ?: myUid
            error = null
        }
    }

    fun save() {
        val a = amount
        if (a == null || a <= 0) {
            error = tr("Enter an amount"); return
        }
        val cat = categoryId ?: categories.first().id
        val splitting = b.splitMode && type == TxType.EXPENSE
        val (splits, splitError) = if (splitting) splitState.result(a, people) else emptyMap<String, Double>() to null
        if (splitError != null) {
            error = splitError; return
        }
        vm.saveTransaction(
            existing, type, a, title, cat, note, payment, date, paidBy.ifBlank { myUid },
            if (splitting) splitState.type else SplitType.EQUAL, splits,
        )
        if (recurring && existing == null) {
            vm.saveRule(
                RecurringRule(
                    id = "", title = title.ifBlank { b.category(cat).label }, amount = a, type = type,
                    categoryId = cat, paymentMethod = payment, frequency = frequency,
                    nextDate = frequency.next(date), active = true, createdBy = paidBy.ifBlank { myUid },
                )
            )
        }
        onDone()
    }

    if (showDate) {
        val state = rememberDatePickerState(
            initialSelectedDateMillis = date.atStartOfDay().toInstant(ZoneOffset.UTC).toEpochMilli()
        )
        DatePickerDialog(
            onDismissRequest = { showDate = false },
            confirmButton = {
                TextButton(onClick = {
                    state.selectedDateMillis?.let {
                        dateEpochDay = Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate().toEpochDay()
                    }
                    showDate = false
                }) { Text(tr("OK")) }
            },
            dismissButton = { TextButton(onClick = { showDate = false }) { Text(tr("Cancel")) } },
        ) { DatePicker(state) }
    }
    if (confirmDelete && existing != null) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text(tr("Delete transaction?")) },
            text = { Text(tr("It will be removed for everyone in {0}. You can undo right after.", b.name)) },
            confirmButton = {
                TextButton(onClick = { vm.deleteTransaction(existing); confirmDelete = false; onDone() }) {
                    Text(tr("Delete"), color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text(tr("Cancel")) } },
        )
    }

    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).imePadding()) {
        TopAppBar(
            title = { Text(when { existing == null -> tr("New transaction"); readOnly -> tr("Transaction"); else -> tr("Edit transaction") }) },
            navigationIcon = { IconButton(onClick = onDone) { Icon(Icons.AutoMirrored.Filled.ArrowBack, tr("Back")) } },
            actions = {
                if (existing == null) IconButton(onClick = speak) { Icon(Icons.Filled.Mic, tr("Fill in by voice")) }
                if (canDelete) IconButton(onClick = { confirmDelete = true }) { Icon(Icons.Filled.Delete, tr("Delete")) }
            },
            colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
        )
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp),
        ) {
            // Expense / income toggle
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant).padding(4.dp)
            ) {
                listOf(TxType.EXPENSE to tr("Expense"), TxType.INCOME to tr("Income")).filter { (t, _) ->
                    // Only offer the kinds this role may add (always show the entry's own kind).
                    t == existing?.type || (if (t == TxType.INCOME) canIncome else canExpense)
                }.forEach { (t, label) ->
                    val sel = t == type
                    Box(
                        Modifier.weight(1f).clip(RoundedCornerShape(12.dp))
                            .background(if (sel) MaterialTheme.colorScheme.surface else Color.Transparent)
                            .clickable {
                                type = t
                                if (categoryId != null && b.category(categoryId).forIncome != (t == TxType.INCOME)) categoryId = null
                            }
                            .padding(vertical = 10.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            label, style = MaterialTheme.typography.labelLarge,
                            color = if (sel) (if (t == TxType.INCOME) money.income else money.expense)
                            else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            // Amount
            Spacer(Modifier.height(24.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                Text(currencySymbol(b.currency), fontSize = 32.sp, color = accent, fontWeight = FontWeight.Bold)
                Spacer(Modifier.width(6.dp))
                BasicTextField(
                    value = amountText,
                    onValueChange = { v -> amountText = asciiDigits(v).filter { it in "0123456789.,+-*/×÷" }; error = null },
                    textStyle = TextStyle(fontSize = 44.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface, textAlign = TextAlign.Start),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    cursorBrush = SolidColor(accent),
                    modifier = Modifier.width(IntrinsicWidthFor(amountText)).focusRequester(focus),
                    decorationBox = { inner ->
                        Box {
                            if (amountText.isEmpty()) Text(localDigits(0), fontSize = 44.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.outline)
                            inner()
                        }
                    },
                )
            }
            if (amountText.any { it in "+-*/×÷" } && amount != null) {
                Text("= ${formatMoney(amount, b.currency)}", Modifier.fillMaxWidth(), textAlign = TextAlign.Center,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            error?.let { Text(it, Modifier.fillMaxWidth(), color = MaterialTheme.colorScheme.error, textAlign = TextAlign.Center) }

            Spacer(Modifier.height(20.dp))
            OutlinedTextField(
                title, { title = it }, label = { Text(tr("What was it for?")) }, singleLine = true,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                modifier = Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.medium,
            )

            // Category grid
            Spacer(Modifier.height(20.dp))
            Text(tr("Category"), style = MaterialTheme.typography.titleSmall)
            Spacer(Modifier.height(8.dp))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                maxItemsInEachRow = 4,
            ) {
                categories.forEach { c ->
                    val sel = (categoryId ?: categories.first().id) == c.id
                    Column(
                        Modifier.weight(1f).clip(RoundedCornerShape(16.dp))
                            .then(if (sel) Modifier.border(BorderStroke(2.dp, c.colorValue), RoundedCornerShape(16.dp)) else Modifier)
                            .background(if (sel) c.colorValue.copy(alpha = 0.08f) else Color.Transparent)
                            .clickable { categoryId = c.id }
                            .padding(vertical = 10.dp, horizontal = 4.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        CategoryBadge(c, 40.dp)
                        Spacer(Modifier.height(4.dp))
                        Text(c.label, style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
                    }
                }
            }

            // Date
            Spacer(Modifier.height(20.dp))
            Row(
                Modifier.fillMaxWidth().clip(MaterialTheme.shapes.medium)
                    .background(MaterialTheme.colorScheme.surface).clickable { showDate = true }.padding(16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Filled.CalendarMonth, null, tint = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.width(12.dp))
                Text(if (date in LocalDate.now().minusDays(1)..LocalDate.now()) "${date.friendlyLabel()} · ${date.fullLabel()}" else date.fullLabel())
            }
            Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(date == LocalDate.now(), { dateEpochDay = LocalDate.now().toEpochDay() }, { Text(tr("Today")) })
                FilterChip(date == LocalDate.now().minusDays(1), { dateEpochDay = LocalDate.now().minusDays(1).toEpochDay() }, { Text(tr("Yesterday")) })
            }

            // Payment method
            Spacer(Modifier.height(16.dp))
            Text(tr("Paid with"), style = MaterialTheme.typography.titleSmall)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PAYMENT_METHODS.forEach { p -> FilterChip(payment == p, { payment = p }, { Text(tr(p)) }) }
            }

            // Split books: who paid, and how it's divided.
            if (b.splitMode && type == TxType.EXPENSE) {
                Spacer(Modifier.height(16.dp))
                Text(tr("Paid by"), style = MaterialTheme.typography.titleSmall)
                Spacer(Modifier.height(8.dp))
                PaidByPicker(people, paidBy, myUid) { paidBy = it }
                Spacer(Modifier.height(16.dp))
                Text(tr("Split"), style = MaterialTheme.typography.titleSmall)
                Spacer(Modifier.height(8.dp))
                SplitEditor(splitState, people, amount, b.currency, myUid)
                error?.let { Text(it, Modifier.padding(top = 6.dp), color = MaterialTheme.colorScheme.error) }
            } else if (b.memberIds.size > 1) {
                Spacer(Modifier.height(12.dp))
                Text(if (type == TxType.INCOME) tr("Received by") else tr("Paid by"), style = MaterialTheme.typography.titleSmall)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    b.memberIds.forEach { uid ->
                        FilterChip(paidBy == uid, { paidBy = uid }, { Text(if (uid == myUid) tr("Me") else b.memberName(uid)) })
                    }
                }
            }

            Spacer(Modifier.height(16.dp))
            OutlinedTextField(
                note, { note = it }, label = { Text(tr("Note (optional)")) },
                leadingIcon = { Icon(Icons.AutoMirrored.Filled.Notes, null) },
                modifier = Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.medium, minLines = 2,
            )

            if (existing == null && canRecurring) {
                Spacer(Modifier.height(16.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(tr("Repeat automatically"), style = MaterialTheme.typography.titleSmall)
                        Text(tr("For rent, bills, salary, subscriptions"), style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Switch(recurring, { recurring = it })
                }
                if (recurring) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Frequency.entries.forEach { f -> FilterChip(frequency == f, { frequency = f }, { Text(f.label) }) }
                    }
                }
            } else if (existing != null && existing.createdByName.isNotBlank()) {
                Spacer(Modifier.height(12.dp))
                Text(
                    tr("Added by {0}", if (existing.createdBy == myUid) tr("you") else existing.createdByName),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Spacer(Modifier.height(24.dp))
        }
        if (readOnly) {
            Row(
                Modifier.fillMaxWidth().navigationBarsPadding().padding(16.dp).clip(MaterialTheme.shapes.medium)
                    .background(MaterialTheme.colorScheme.surfaceVariant).padding(16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Filled.Lock, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.width(12.dp))
                Text(
                    tr("View only. Your role ({0}) can't change entries other people added.", b.accessOf(myUid).role.label),
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        } else Button(
            onClick = ::save,
            modifier = Modifier.fillMaxWidth().navigationBarsPadding().padding(16.dp).height(56.dp),
            shape = MaterialTheme.shapes.medium,
        ) { Text(if (existing == null) tr("Save") else tr("Update"), style = MaterialTheme.typography.titleMedium) }
    }
}

private fun amountInput(v: Double) = if (v % 1.0 == 0.0) v.toLong().toString() else v.toString()

private fun IntrinsicWidthFor(text: String) = (((text.length.coerceAtLeast(1)) * 28) + 8).coerceAtMost(280).dp

/** Evaluates simple expressions such as "120+35*2" so users can add up receipts while typing. */
fun evaluate(raw: String): Double? {
    val s = plainNumber(raw.replace('×', '*').replace('÷', '/')).trim()
    if (s.isEmpty()) return null
    return runCatching {
        val tokens = Regex("""\d+(\.\d+)?|\.\d+|[+\-*/]""").findAll(s).map { it.value }.toList()
        if (tokens.joinToString("") != s) return null
        // first pass: * and /
        val stack = mutableListOf<Any>()
        var i = 0
        while (i < tokens.size) {
            val t = tokens[i]
            if ((t == "*" || t == "/") && stack.isNotEmpty() && i + 1 < tokens.size) {
                val left = stack.removeAt(stack.lastIndex) as Double
                val right = tokens[i + 1].toDouble()
                stack += if (t == "*") left * right else left / right
                i += 2
            } else {
                stack += t.toDoubleOrNull() ?: t
                i++
            }
        }
        var result = (stack.firstOrNull() as? Double) ?: return null
        var j = 1
        while (j + 1 < stack.size) {
            val op = stack[j] as String
            val v = stack[j + 1] as Double
            result = if (op == "+") result + v else result - v
            j += 2
        }
        result.takeIf { it.isFinite() && it > 0 }
    }.getOrNull()
}
