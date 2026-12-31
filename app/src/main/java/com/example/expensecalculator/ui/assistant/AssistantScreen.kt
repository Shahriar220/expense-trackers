package com.example.expensecalculator.ui.assistant

import com.example.expensecalculator.assistant.ASSISTANT_NAME
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.expensecalculator.assistant.AssistantModel
import com.example.expensecalculator.assistant.ChatItem
import com.example.expensecalculator.assistant.DraftEntry
import com.example.expensecalculator.assistant.EngineState
import com.example.expensecalculator.assistant.ModelState
import com.example.expensecalculator.data.Book
import com.example.expensecalculator.data.TxType
import com.example.expensecalculator.ui.MainViewModel
import com.example.expensecalculator.ui.components.AppCard
import com.example.expensecalculator.ui.components.CategoryBadge
import com.example.expensecalculator.ui.components.rememberSpeechInput
import com.example.expensecalculator.util.formatMoney
import com.example.expensecalculator.util.friendlyLabel
import com.example.expensecalculator.util.formatDecimal
import com.example.expensecalculator.util.formatSigned
import com.example.expensecalculator.util.msg
import com.example.expensecalculator.util.tr

/** An entry, so its translation is sent as it is; the rules read questions in English only. */
private val EXAMPLE_ENTRY = msg("lunch 350 bkash")

private val SUGGESTIONS = listOf(
    msg("How much did I spend this month?"),
    msg("Am I over budget?"),
    msg("Show my biggest expenses"),
    EXAMPLE_ENTRY,
    msg("How do I invite someone?"),
)

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun AssistantScreen(vm: MainViewModel, onBack: () -> Unit, onReviewDraft: () -> Unit) {
    val book by vm.currentBook.collectAsStateWithLifecycle()
    val user by vm.user.collectAsStateWithLifecycle()
    val a = vm.assistant
    val chat by a.chat.collectAsStateWithLifecycle()
    val busy by a.busy.collectAsStateWithLifecycle()
    val engine by a.engine.collectAsStateWithLifecycle()
    val model by a.models.state.collectAsStateWithLifecycle()
    val b = book ?: return

    // Load the model while the screen is open; release it a minute after leaving.
    LaunchedEffect(b.id, model) { a.open(b) }
    DisposableEffect(Unit) { onDispose { a.close() } }

    var input by rememberSaveable { mutableStateOf("") }
    var menu by remember { mutableStateOf(false) }
    var setup by remember { mutableStateOf(false) }
    val list = rememberLazyListState()
    // Keep the newest message (or the "Thinking…" row after it) in view.
    // Also when the keyboard opens, which would otherwise push the newest message out of sight.
    val keyboardOpen = WindowInsets.isImeVisible
    LaunchedEffect(chat.size, busy, keyboardOpen) { if (chat.isNotEmpty()) list.animateScrollToItem(chat.size - 1 + if (busy) 1 else 0) }

    fun send(text: String, shown: String = text) {
        if (text.isBlank() || busy) return
        a.send(text, b, user?.uid, shown)
        input = ""
    }

    val speak = rememberSpeechInput(tr("Ask, or say what you spent")) { send(it) }

    if (setup) ModelSetupDialog(vm, onDismiss = { setup = false })

    Column(Modifier.fillMaxSize().imePadding()) {
        TopAppBar(
            title = {
                Column {
                    Text(ASSISTANT_NAME)
                    Text(
                        when {
                            engine == EngineState.Ready -> tr("{0} · on this phone", (model as? ModelState.Ready)?.model?.label ?: tr("Model"))
                            engine == EngineState.Loading -> tr("Starting the model…")
                            else -> tr("Basic mode · on this phone")
                        },
                        style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            },
            navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, tr("Back")) } },
            actions = {
                Box {
                    IconButton(onClick = { menu = true }) { Icon(Icons.Filled.MoreVert, tr("More options")) }
                    DropdownMenu(menu, { menu = false }) {
                        DropdownMenuItem({ Text(tr("Clear chat")) }, onClick = { a.clear(); menu = false }, enabled = chat.isNotEmpty())
                        if (a.models.supported) DropdownMenuItem({ Text(tr("Model and storage")) }, onClick = { setup = true; menu = false })
                    }
                }
            },
            colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
        )

        ModelBanner(model, engine, supported = a.models.supported, onSetup = { setup = true })

        LazyColumn(
            state = list, modifier = Modifier.weight(1f).fillMaxWidth(),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (chat.isEmpty()) item { Welcome(b, onPick = ::send) }
            items(chat, key = { it.id }) { item ->
                Bubble(item, b, user?.uid, onReview = { d -> vm.openDraft(d); onReviewDraft() })
            }
            if (busy) item {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(4.dp)) {
                    CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                    Spacer(Modifier.size(10.dp))
                    Text(
                        if (engine == EngineState.Ready) tr("Thinking…") else tr("Working it out…"),
                        style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }

        HorizontalDivider()
        Row(Modifier.padding(horizontal = 8.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                input,
                // Enter sends (hardware keyboards, and keyboards that ignore the Send action); text stays one message.
                { v -> if (v.endsWith("\n") && !input.endsWith("\n")) send(v.trimEnd('\n')) else input = v },
                modifier = Modifier.weight(1f),
                placeholder = { Text(tr("Ask, or type “lunch 350”")) },
                maxLines = 4, shape = RoundedCornerShape(24.dp),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                keyboardActions = KeyboardActions(onSend = { send(input) }),
            )
            if (input.isBlank()) {
                IconButton(onClick = speak) { Icon(Icons.Filled.Mic, tr("Speak")) }
            } else {
                IconButton(onClick = { send(input) }, enabled = !busy) { Icon(Icons.AutoMirrored.Filled.Send, tr("Send")) }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Welcome(book: Book, onPick: (text: String, shown: String) -> Unit) {
    Column(Modifier.fillMaxWidth().padding(top = 24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Icon(Icons.Filled.AutoAwesome, null, Modifier.size(40.dp), tint = MaterialTheme.colorScheme.primary)
        Spacer(Modifier.height(12.dp))
        Text(tr("Hi, I'm {0}", ASSISTANT_NAME), style = MaterialTheme.typography.titleLarge)
        Spacer(Modifier.height(6.dp))
        Text(
            tr("Ask me about {0}: spending, budgets and balances. Tell me new entries in plain words, or ask how to use the app.", book.name),
            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
        )
        Spacer(Modifier.height(16.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally)) {
            SUGGESTIONS.forEach { s -> AssistChip(onClick = { onPick(if (s == EXAMPLE_ENTRY) tr(s) else s, tr(s)) }, label = { Text(tr(s)) }) }
        }
        Spacer(Modifier.height(16.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Filled.Lock, null, Modifier.size(14.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.size(6.dp))
            Text(
                tr("Runs on this phone. Your questions and data never leave it."),
                style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun Bubble(item: ChatItem, book: Book, myUid: String?, onReview: (DraftEntry) -> Unit) {
    val mine = item.fromUser
    Row(Modifier.fillMaxWidth(), horizontalArrangement = if (mine) Arrangement.End else Arrangement.Start) {
        Column(Modifier.widthIn(max = 320.dp), horizontalAlignment = if (mine) Alignment.End else Alignment.Start) {
            Text(
                item.text,
                modifier = Modifier
                    .background(
                        if (mine) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant,
                        RoundedCornerShape(18.dp, 18.dp, if (mine) 4.dp else 18.dp, if (mine) 18.dp else 4.dp),
                    )
                    .padding(horizontal = 14.dp, vertical = 10.dp)
                    .semantics { if (!mine) liveRegion = LiveRegionMode.Polite },
                color = if (mine) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodyLarge,
            )
            item.draft?.let { d ->
                Spacer(Modifier.height(8.dp))
                DraftCard(d, book, myUid, onReview)
            }
        }
    }
}

@Composable
private fun DraftCard(d: DraftEntry, book: Book, myUid: String?, onReview: (DraftEntry) -> Unit) {
    val cat = book.category(d.categoryId)
    AppCard(padding = androidx.compose.foundation.layout.PaddingValues(14.dp)) {
        Column {
            Row(verticalAlignment = Alignment.CenterVertically) {
                CategoryBadge(cat, 40.dp)
                Spacer(Modifier.size(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(d.title, style = MaterialTheme.typography.titleMedium)
                    Text(
                        listOfNotNull(
                            cat.label, tr(d.paymentMethod), d.date.friendlyLabel(),
                            d.paidBy?.let { tr("paid by {0}", if (it == myUid) tr("you") else book.memberName(it)) },
                        ).joinToString(" · "),
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Text(
                    formatSigned(if (d.type == TxType.INCOME) "+" else "", d.amount, book.currency),
                    style = MaterialTheme.typography.titleMedium,
                )
            }
            Spacer(Modifier.height(12.dp))
            Button(onClick = { onReview(d) }, modifier = Modifier.fillMaxWidth()) { Text(tr("Review and save")) }
        }
    }
}

/** Download progress, or an invitation to get the model, above the chat. */
@Composable
private fun ModelBanner(model: ModelState, engine: EngineState, supported: Boolean, onSetup: () -> Unit) {
    val show = model !is ModelState.Ready || engine is EngineState.Failed || engine == EngineState.Loading
    AnimatedVisibility(show) {
        AppCard(Modifier.padding(horizontal = 16.dp), padding = androidx.compose.foundation.layout.PaddingValues(14.dp)) {
            Column {
                when {
                    engine is EngineState.Failed -> {
                        Text(engine.reason, style = MaterialTheme.typography.bodyMedium)
                        TextButton(onClick = onSetup) { Text(tr("Model and storage")) }
                    }
                    engine == EngineState.Loading -> {
                        Text(tr("Starting the model… the first time takes a few seconds."), style = MaterialTheme.typography.bodyMedium)
                        Spacer(Modifier.height(8.dp))
                        LinearProgressIndicator(Modifier.fillMaxWidth())
                    }
                    model is ModelState.Downloading -> {
                        Text(
                            tr("Downloading {0}: {1} of {2}", model.model.label, formatDecimal(model.done / 1e9, 1), model.model.sizeLabel) +
                                if (model.waitingForWifi) " · " + tr("waiting for Wi-Fi") else "",
                            style = MaterialTheme.typography.bodyMedium,
                        )
                        Spacer(Modifier.height(8.dp))
                        LinearProgressIndicator({ model.progress }, Modifier.fillMaxWidth())
                        Text(
                            tr("Basic answers work in the meantime."), style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 6.dp),
                        )
                    }
                    model is ModelState.Checking -> {
                        Text(tr("Checking the downloaded file…"), style = MaterialTheme.typography.bodyMedium)
                        Spacer(Modifier.height(8.dp))
                        LinearProgressIndicator(Modifier.fillMaxWidth())
                    }
                    model is ModelState.Failed -> {
                        Text(model.reason, style = MaterialTheme.typography.bodyMedium)
                        TextButton(onClick = onSetup) { Text(tr("Try again")) }
                    }
                    !supported -> {
                        Text(tr("Basic mode"), style = MaterialTheme.typography.titleSmall)
                        Text(
                            tr("Quick entries and common questions work on this phone. The smarter on-device model needs a 64-bit phone."),
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    else -> {
                        Text(tr("Basic mode"), style = MaterialTheme.typography.titleSmall)
                        Text(
                            tr("Simple questions and quick entries work now. For smarter answers, download the on-device model once (Wi-Fi)."),
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(Modifier.height(8.dp))
                        FilledTonalButton(onClick = onSetup) { Text(tr("Get the model")) }
                    }
                }
            }
        }
    }
}

@Composable
private fun ModelSetupDialog(vm: MainViewModel, onDismiss: () -> Unit) {
    val models = vm.assistant.models
    val state by models.state.collectAsStateWithLifecycle()
    var pick by remember { mutableStateOf((state as? ModelState.Ready)?.model ?: AssistantModel.entries.first()) }
    var mobileData by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val installed = (state as? ModelState.Ready)?.model
    val downloading = state is ModelState.Downloading
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(tr("{0}'s model", ASSISTANT_NAME)) },
        text = {
            Column {
                Text(
                    tr("The model runs on this phone, so it works offline and nothing you ask is sent anywhere.") + " " +
                        tr("It's downloaded once from Hugging Face. Free space: {0} GB.", formatDecimal(models.freeBytes() / 1e9, 1)),
                    style = MaterialTheme.typography.bodyMedium,
                )
                Spacer(Modifier.height(12.dp))
                AssistantModel.entries.forEach { m ->
                    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.Top) {
                        RadioButton(pick == m, { pick = m }, enabled = !downloading)
                        Column(Modifier.padding(top = 12.dp)) {
                            Text(
                                "${m.label} · ${m.sizeLabel}" + (if (m == installed) " · " + tr("installed") else ""),
                                style = MaterialTheme.typography.titleSmall,
                            )
                            Text(tr(m.blurb), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            if (!models.fits(m)) Text(
                                tr("This phone has {0} GB of memory, so the model may be slow or fail to start. Basic mode keeps working either way.", formatDecimal(models.ramGb().toDouble(), 0)),
                                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error,
                            )
                        }
                    }
                }
                Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(tr("Use mobile data too"), Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                    Switch(mobileData, { mobileData = it }, enabled = !downloading)
                }
                error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
            }
        },
        confirmButton = {
            when {
                downloading -> TextButton(onClick = { models.cancel(); models.refresh(); onDismiss() }) { Text(tr("Cancel download")) }
                pick == installed -> TextButton(onClick = onDismiss) { Text(tr("Done")) }
                else -> Button(onClick = {
                    error = models.download(pick, mobileData)
                    if (error == null) onDismiss()
                }) { Text(tr("Download {0}", pick.sizeLabel)) }
            }
        },
        dismissButton = {
            if (installed != null && !downloading) TextButton(onClick = { models.delete(); onDismiss() }) { Text(tr("Delete model")) }
            else TextButton(onClick = onDismiss) { Text(tr("Close")) }
        },
    )
}
