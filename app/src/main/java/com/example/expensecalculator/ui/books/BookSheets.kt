package com.example.expensecalculator.ui.books

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.GroupAdd
import androidx.compose.material.icons.filled.MailOutline
import androidx.compose.material3.Button
import com.example.expensecalculator.data.Access
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.material3.IconButton
import androidx.compose.material.icons.filled.Close
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.expensecalculator.data.Book
import com.example.expensecalculator.ui.components.AppCard
import com.example.expensecalculator.ui.components.AppSheet
import com.example.expensecalculator.ui.components.Avatar
import com.example.expensecalculator.ui.components.SheetLabel
import com.example.expensecalculator.ui.theme.LocalHeroGradient
import com.example.expensecalculator.util.CURRENCIES
import com.example.expensecalculator.util.currencySymbol
import com.example.expensecalculator.util.defaultCurrencyCode
import com.example.expensecalculator.util.tr
import com.example.expensecalculator.util.trn

val BOOK_EMOJIS = listOf(
    "💰", "🏠", "👨‍👩‍👧", "❤️", "✈️", "🛒", "🎓", "💼", "🚗", "🎉", "🐾", "📒",
    "🍽️", "🏖️", "💍", "👶", "🏥", "🎁",
)

// ---------------------------------------------------------------- Book switcher

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BookSwitcherSheet(
    books: List<Book>,
    currentId: String?,
    onSelect: (String) -> Unit,
    onCreate: () -> Unit,
    onJoin: () -> Unit,
    onDismiss: () -> Unit,
    myUid: String? = null,
    invites: List<Book> = emptyList(),
    onAcceptInvite: (Book) -> Unit = {},
    unconfirmedEmail: String? = null,
    onSendConfirmation: () -> Unit = {},
    onCheckConfirmation: () -> Unit = {},
) {
    AppSheet(
        title = tr("Your books"),
        subtitle = tr("Each book is a shared sheet that syncs for everyone in it."),
        onDismiss = onDismiss,
    ) { close ->
        if (invites.isNotEmpty()) {
            SheetLabel(tr("Invitations"))
            invites.forEach { inv ->
                InviteRow(inv) { onAcceptInvite(inv); close() }
                Spacer(Modifier.height(8.dp))
            }
            SheetLabel(tr("Books"))
        }
        unconfirmedEmail?.let {
            ConfirmEmailCard(it, onSendConfirmation, onCheckConfirmation)
            Spacer(Modifier.height(12.dp))
        }
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            books.forEach { b ->
                BookRow(b, b.id == currentId, myUid) { onSelect(b.id); close() }
            }
        }
        Spacer(Modifier.height(20.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            FilledTonalButton(
                onClick = { close(); onCreate() },
                modifier = Modifier.weight(1f).height(52.dp), shape = MaterialTheme.shapes.medium,
            ) {
                Icon(Icons.Filled.Add, null); Spacer(Modifier.width(8.dp)); Text(tr("New book"))
            }
            OutlinedButton(
                onClick = { close(); onJoin() },
                modifier = Modifier.weight(1f).height(52.dp), shape = MaterialTheme.shapes.medium,
            ) {
                Icon(Icons.Filled.GroupAdd, null); Spacer(Modifier.width(8.dp)); Text(tr("Join"))
            }
        }
    }
}

/** Shown until the account's email address is confirmed: email invites stay hidden until then. */
@Composable
fun ConfirmEmailCard(email: String, onSend: () -> Unit, onCheck: () -> Unit) {
    AppCard {
        Column {
            Text(tr("Expecting an email invite?"), style = MaterialTheme.typography.titleSmall)
            Spacer(Modifier.height(4.dp))
            Text(
                tr("Confirm that {0} is yours to see invites sent to it. Invite codes work without this.", email),
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(Modifier.align(Alignment.End)) {
                TextButton(onClick = onCheck) { Text(tr("I've confirmed it")) }
                TextButton(onClick = onSend) { Text(tr("Send link")) }
            }
        }
    }
}

@Composable
private fun BookRow(book: Book, selected: Boolean, myUid: String?, onClick: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) 0.97f else 1f, spring(dampingRatio = 0.6f), label = "press")
    val container by animateColorAsState(
        if (selected) cs.primaryContainer.copy(alpha = 0.55f) else cs.surface, label = "bookBg",
    )
    val borderWidth by animateDpAsState(if (selected) 2.dp else 1.dp, label = "bookBorder")

    Surface(
        onClick = onClick,
        interactionSource = interaction,
        shape = RoundedCornerShape(22.dp),
        color = container,
        border = BorderStroke(borderWidth, if (selected) cs.primary else cs.outlineVariant),
        modifier = Modifier.fillMaxWidth().scale(scale),
    ) {
        Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
            // Emoji tile; the active book gets the palette gradient.
            Box(
                Modifier.size(52.dp).clip(RoundedCornerShape(16.dp)).then(
                    if (selected) Modifier.background(Brush.linearGradient(LocalHeroGradient.current))
                    else Modifier.background(cs.surfaceVariant)
                ),
                contentAlignment = Alignment.Center,
            ) { Text(book.emoji, fontSize = 26.sp) }
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    book.name, style = MaterialTheme.typography.titleMedium,
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(6.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    MemberStack(book)
                    Spacer(Modifier.width(8.dp))
                    Text(
                        membersLabel(book, myUid), style = MaterialTheme.typography.bodySmall,
                        color = cs.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, false),
                    )
                }
            }
            Spacer(Modifier.width(8.dp))
            Column(horizontalAlignment = Alignment.End) {
                Pill("${currencySymbol(book.currency)} ${book.currency}")
                Spacer(Modifier.height(6.dp))
                if (selected) Icon(Icons.Filled.CheckCircle, tr("Current book"), tint = cs.primary)
                else Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = cs.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun MemberStack(book: Book) {
    val ids = book.memberIds.take(3)
    Box(Modifier.width((20 + 14 * (ids.size - 1).coerceAtLeast(0)).dp).height(22.dp)) {
        ids.forEachIndexed { i, uid ->
            Box(
                Modifier.offset(x = (14 * i).dp).size(22.dp).clip(CircleShape)
                    .border(2.dp, MaterialTheme.colorScheme.surface, CircleShape)
            ) { Avatar(book.memberName(uid), 22.dp) }
        }
    }
}

private fun membersLabel(book: Book, myUid: String?): String {
    val others = book.memberIds.filter { it != myUid }.map { book.memberName(it).substringBefore(' ') }
    return when {
        others.isEmpty() -> tr("Only you")
        others.size == 1 -> tr("You & {0}", others[0])
        else -> trn("You & {0} other", "You & {0} others", others.size)
    }
}

@Composable
private fun Pill(text: String) {
    Text(
        text, style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSecondaryContainer,
        modifier = Modifier.clip(CircleShape).background(MaterialTheme.colorScheme.secondaryContainer)
            .padding(horizontal = 8.dp, vertical = 3.dp),
    )
}

@Composable
private fun InviteRow(book: Book, onJoin: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp))
            .background(cs.tertiaryContainer.copy(alpha = 0.6f)).padding(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(44.dp).clip(RoundedCornerShape(14.dp)).background(cs.surface),
            contentAlignment = Alignment.Center,
        ) { Icon(Icons.Filled.MailOutline, null, tint = cs.tertiary) }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text("${book.emoji} ${book.name}", style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                tr("From {0}", book.members[book.ownerId]?.name ?: tr("Someone")),
                style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant,
            )
        }
        Button(onClick = onJoin, contentPadding = PaddingValues(horizontal = 18.dp)) { Text(tr("Join")) }
    }
}

// ---------------------------------------------------------------- Create / edit book

@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable
fun BookEditorDialog(
    title: String,
    initialName: String = "",
    initialEmoji: String = BOOK_EMOJIS.first(),
    initialCurrency: String = defaultCurrencyCode(),
    confirmLabel: String = tr("Create"),
    initialSplit: Boolean = false,
    showType: Boolean = false,
    /** Lets the creator invite people (with roles) right away. */
    showInvites: Boolean = false,
    onConfirm: (name: String, emoji: String, currency: String, splitMode: Boolean, invites: List<Pair<String, Access>>) -> Unit,
    onDismiss: () -> Unit,
) {
    var split by remember { mutableStateOf(initialSplit) }
    val invites = remember { mutableStateListOf<Pair<String, Access>>() }
    var inviteEmail by remember { mutableStateOf("") }
    var inviteAccess by remember { mutableStateOf(Access.DEFAULT) }
    /** -1: the role for the next invite; otherwise the index of an added invite. */
    var editingRole by remember { mutableStateOf<Int?>(null) }
    editingRole?.let { i ->
        RoleSheet(
            if (i < 0) tr("Role for the invite") else tr("Role for {0}", invites[i].first),
            tr("Choose what they can do once they join. You can change it later."),
            if (i < 0) inviteAccess else invites[i].second, RoleAction.INVITE,
            onConfirm = { a -> if (i < 0) inviteAccess = a else invites[i] = invites[i].first to a },
            onDismiss = { editingRole = null },
        )
    }
    var name by remember { mutableStateOf(initialName) }
    var emoji by remember { mutableStateOf(initialEmoji) }
    var currency by remember { mutableStateOf(initialCurrency) }
    val cs = MaterialTheme.colorScheme

    AppSheet(title = title, onDismiss = onDismiss) { close ->
        // Live preview of the book card.
        Box(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp))
                .background(Brush.linearGradient(LocalHeroGradient.current)).padding(18.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier.size(56.dp).clip(RoundedCornerShape(18.dp)).background(Color.White.copy(alpha = 0.22f)),
                    contentAlignment = Alignment.Center,
                ) { Text(emoji, fontSize = 30.sp) }
                Spacer(Modifier.width(14.dp))
                Column {
                    Text(
                        name.ifBlank { tr("My Expenses") }, color = Color.White,
                        style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        "${currencySymbol(currency)} · ${CURRENCIES.firstOrNull { it.code == currency }?.name ?: currency}",
                        color = Color.White.copy(alpha = 0.85f), style = MaterialTheme.typography.bodyMedium,
                    )
                }
            }
        }

        if (showType) {
            SheetLabel(tr("What's this book for?"))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                TypeCard(
                    "🏠", tr("Everyday"), tr("One shared budget. Track spending together."),
                    selected = !split, modifier = Modifier.weight(1f),
                ) { split = false }
                TypeCard(
                    "✈️", tr("Split expenses"), tr("Trips, roommates, friends. See who owes whom."),
                    selected = split, modifier = Modifier.weight(1f),
                ) {
                    split = true
                    if (emoji == BOOK_EMOJIS.first()) emoji = "✈️"
                }
            }
        }

        SheetLabel(tr("Name"))
        OutlinedTextField(
            name, { name = it }, placeholder = { Text(if (split) tr("Sylhet trip, Flatmates…") else tr("Family, Home…")) }, singleLine = true,
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words),
            modifier = Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.medium,
        )

        SheetLabel(tr("Icon"))
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            maxItemsInEachRow = 6,
        ) {
            BOOK_EMOJIS.forEach { e ->
                val sel = e == emoji
                val s by animateFloatAsState(if (sel) 1.08f else 1f, spring(dampingRatio = 0.5f), label = "emoji")
                Box(
                    Modifier.weight(1f).aspectRatio(1f).scale(s).clip(RoundedCornerShape(16.dp))
                        .background(if (sel) cs.primaryContainer else cs.surface)
                        .border(if (sel) 2.dp else 1.dp, if (sel) cs.primary else cs.outlineVariant, RoundedCornerShape(16.dp))
                        .clickable { emoji = e },
                    contentAlignment = Alignment.Center,
                ) { Text(e, fontSize = 22.sp) }
            }
        }

        SheetLabel(tr("Currency"))
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(CURRENCIES) { c ->
                val sel = c.code == currency
                Column(
                    Modifier.width(76.dp).clip(RoundedCornerShape(16.dp))
                        .background(if (sel) cs.primaryContainer else cs.surface)
                        .border(if (sel) 2.dp else 1.dp, if (sel) cs.primary else cs.outlineVariant, RoundedCornerShape(16.dp))
                        .clickable { currency = c.code }.padding(vertical = 10.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(c.symbol, style = MaterialTheme.typography.titleMedium, color = if (sel) cs.primary else cs.onSurface)
                    Text(c.code, style = MaterialTheme.typography.labelSmall, color = cs.onSurfaceVariant)
                }
            }
        }

        if (showInvites) {
            SheetLabel(tr("Invite people (optional)"))
            Column(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(cs.surface)
                    .border(1.dp, cs.outlineVariant.copy(alpha = 0.6f), RoundedCornerShape(20.dp)).padding(12.dp),
            ) {
                val valid = android.util.Patterns.EMAIL_ADDRESS.matcher(inviteEmail).matches()
                fun add() {
                    if (valid && invites.none { it.first == inviteEmail.lowercase() }) invites += inviteEmail.lowercase() to inviteAccess
                    inviteEmail = ""
                }
                OutlinedTextField(
                    inviteEmail, { inviteEmail = it.trim() }, placeholder = { Text("name@gmail.com") }, singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email, imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { add() }),
                    modifier = Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.medium,
                )
                Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(tr("Invite as"), style = MaterialTheme.typography.bodyMedium)
                    RoleChip(inviteAccess.role) { editingRole = -1 }
                    Spacer(Modifier.weight(1f))
                    FilledTonalButton(onClick = ::add, enabled = valid) { Icon(Icons.Filled.Add, null); Spacer(Modifier.width(4.dp)); Text(tr("Add")) }
                }
                invites.forEachIndexed { idx, (e, a) ->
                    Row(Modifier.fillMaxWidth().padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Avatar(e, 32.dp)
                        Spacer(Modifier.width(10.dp))
                        Text(e, Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium)
                        RoleChip(a.role) { editingRole = idx }
                        IconButton(onClick = { invites.removeAt(idx) }, modifier = Modifier.size(36.dp)) {
                            Icon(Icons.Filled.Close, tr("Remove"), Modifier.size(18.dp))
                        }
                    }
                }
                Text(
                    tr("They'll see the invite when they sign in with that email. You can also share an invite code later."),
                    style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant, modifier = Modifier.padding(top = 8.dp),
                )
            }
        }

        Spacer(Modifier.height(24.dp))
        Button(
            onClick = {
                val pending = inviteEmail.lowercase().takeIf { android.util.Patterns.EMAIL_ADDRESS.matcher(it).matches() }
                    ?.let { listOf(it to inviteAccess) }.orEmpty()
                onConfirm(name.trim().ifBlank { if (split) tr("Group trip") else tr("My Expenses") }, emoji, currency, split, invites.toList() + pending)
                close()
            },
            modifier = Modifier.fillMaxWidth().height(54.dp), shape = MaterialTheme.shapes.medium,
        ) { Text(confirmLabel, style = MaterialTheme.typography.titleMedium) }
    }
}

@Composable
private fun TypeCard(emoji: String, title: String, text: String, selected: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    val bg by animateColorAsState(if (selected) cs.primaryContainer.copy(alpha = 0.6f) else cs.surface, label = "type")
    val scale by animateFloatAsState(if (selected) 1f else 0.97f, spring(dampingRatio = 0.6f), label = "typeScale")
    Column(
        modifier.scale(scale).clip(RoundedCornerShape(20.dp)).background(bg)
            .border(if (selected) 2.dp else 1.dp, if (selected) cs.primary else cs.outlineVariant, RoundedCornerShape(20.dp))
            .clickable(onClick = onClick).padding(14.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(emoji, fontSize = 24.sp, modifier = Modifier.weight(1f))
            if (selected) Icon(Icons.Filled.CheckCircle, null, tint = cs.primary, modifier = Modifier.size(20.dp))
        }
        Spacer(Modifier.height(8.dp))
        Text(title, style = MaterialTheme.typography.titleSmall)
        Spacer(Modifier.height(2.dp))
        Text(text, style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
    }
}

// ---------------------------------------------------------------- Join with code

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun JoinBookDialog(onJoin: (String) -> Unit, onDismiss: () -> Unit) {
    var code by remember { mutableStateOf("") }
    val focus = remember { FocusRequester() }
    val cs = MaterialTheme.colorScheme
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }

    AppSheet(
        title = tr("Join a shared book"),
        subtitle = tr("Enter the 6-character code from Share & members on your partner's phone."),
        onDismiss = onDismiss,
    ) { close ->
        Spacer(Modifier.height(12.dp))
        BasicTextField(
            value = code,
            onValueChange = { code = it.uppercase().filter { ch -> ch.isLetterOrDigit() }.take(6) },
            singleLine = true,
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters, imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { if (code.length == 6) { onJoin(code); close() } }),
            modifier = Modifier.fillMaxWidth().focusRequester(focus),
            decorationBox = {
                // One box per character, like a verification code.
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    repeat(6) { i ->
                        val ch = code.getOrNull(i)
                        val active = i == code.length
                        val borderColor by animateColorAsState(
                            when {
                                active -> cs.primary
                                ch != null -> cs.primary.copy(alpha = 0.5f)
                                else -> cs.outlineVariant
                            }, label = "codeBorder",
                        )
                        Box(
                            Modifier.weight(1f).aspectRatio(0.82f).clip(RoundedCornerShape(14.dp))
                                .background(if (ch != null) cs.primaryContainer.copy(alpha = 0.5f) else cs.surface)
                                .border(if (active) 2.dp else 1.dp, borderColor, RoundedCornerShape(14.dp)),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                ch?.toString() ?: "", fontFamily = FontFamily.Monospace,
                                style = MaterialTheme.typography.headlineSmall, color = cs.onSurface,
                            )
                        }
                    }
                }
            },
        )
        Spacer(Modifier.height(24.dp))
        Button(
            onClick = { onJoin(code); close() }, enabled = code.length == 6,
            modifier = Modifier.fillMaxWidth().height(54.dp), shape = MaterialTheme.shapes.medium,
        ) {
            Icon(Icons.Filled.GroupAdd, null); Spacer(Modifier.width(8.dp))
            Text(tr("Join book"), style = MaterialTheme.typography.titleMedium)
        }
    }
}

// ---------------------------------------------------------------- Invite banner (Home)

@Composable
fun InviteBanner(book: Book, onAccept: () -> Unit, onDecline: () -> Unit) {
    AppCard {
        Column {
            Text(book.emoji + " " + tr("You're invited to “{0}”", book.name), style = MaterialTheme.typography.titleSmall)
            val owner = book.members[book.ownerId]?.name ?: tr("Someone")
            Text(tr("{0} wants to share expenses with you.", owner), style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
            Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.End) {
                TextButton(onClick = onDecline) { Text(tr("Decline")) }
                Spacer(Modifier.width(8.dp))
                Button(onClick = onAccept) { Text(tr("Join")) }
            }
        }
    }
}
