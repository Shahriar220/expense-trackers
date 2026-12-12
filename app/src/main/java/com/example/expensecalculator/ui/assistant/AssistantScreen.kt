package com.example.expensecalculator.ui.assistant

import android.content.ActivityNotFoundException
import com.example.expensecalculator.assistant.ASSISTANT_NAME
import android.content.Intent
import android.speech.RecognizerIntent
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.ui.platform.LocalContext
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
import com.example.expensecalculator.util.formatMoney
import com.example.expensecalculator.util.friendlyLabel

private val SUGGESTIONS = listOf(
    "How much did I spend this month?",
    "Am I over budget?",
    "Show my biggest expenses",
    "lunch 350 bkash",
    "How do I invite someone?",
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

    fun send(text: String) {
        if (text.isBlank() || busy) return
        a.send(text, b, user?.uid)
        input = ""
    }

    val speech = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        r.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()?.let { send(it) }
    }
    val context = LocalContext.current

    if (setup) ModelSetupDialog(vm, onDismiss = { setup = false })

    Column(Modifier.fillMaxSize().imePadding()) {
        TopAppBar(
            title = {
                Column {
                    Text(ASSISTANT_NAME)
                    Text(
                        when {
                            engine == EngineState.Ready -> "${(model as? ModelState.Ready)?.model?.label ?: "Model"} · on this phone"
                            engine == EngineState.Loading -> "Starting the model…"
                            else -> "Basic mode · on this phone"
                        },
                        style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            },
            navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } },
            actions = {
                Box {
                    IconButton(onClick = { menu = true }) { Icon(Icons.Filled.MoreVert, "More options") }
                    DropdownMenu(menu, { menu = false }) {
                        DropdownMenuItem({ Text("Clear chat") }, onClick = { a.clear(); menu = false }, enabled = chat.isNotEmpty())
                        if (a.models.supported) DropdownMenuItem({ Text("Model and storage") }, onClick = { setup = true; menu = false })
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
                        if (engine == EngineState.Ready) "Thinking…" else "Working it out…",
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
                placeholder = { Text("Ask, or type “lunch 350”") },
                maxLines = 4, shape = RoundedCornerShape(24.dp),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                keyboardActions = KeyboardActions(onSend = { send(input) }),
            )
            if (input.isBlank()) {
                IconButton(onClick = {
                    val i = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                        .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                        .putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
                        .putExtra(RecognizerIntent.EXTRA_PROMPT, "Ask, or say what you spent")
                    try {
                        speech.launch(i)
                    } catch (e: ActivityNotFoundException) {
                        Toast.makeText(context, "Voice input isn't available on this phone.", Toast.LENGTH_SHORT).show()
                    }
                }) { Icon(Icons.Filled.Mic, "Speak") }
            } else {
                IconButton(onClick = { send(input) }, enabled = !busy) { Icon(Icons.AutoMirrored.Filled.Send, "Send") }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Welcome(book: Book, onPick: (String) -> Unit) {
    Column(Modifier.fillMaxWidth().padding(top = 24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Icon(Icons.Filled.AutoAwesome, null, Modifier.size(40.dp), tint = MaterialTheme.colorScheme.primary)
        Spacer(Modifier.height(12.dp))
        Text("Hi, I'm $ASSISTANT_NAME", style = MaterialTheme.typography.titleLarge)
        Spacer(Modifier.height(6.dp))
        Text(
            "Ask me about ${book.name}: spending, budgets and balances. Tell me new entries in plain words, or ask how to use the app.",
            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
        )
        Spacer(Modifier.height(16.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally)) {
            SUGGESTIONS.forEach { s -> AssistChip(onClick = { onPick(s) }, label = { Text(s) }) }
        }
        Spacer(Modifier.height(16.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Filled.Lock, null, Modifier.size(14.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.size(6.dp))
            Text(
                "Runs on this phone. Your questions and data never leave it.",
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
                            cat.name, d.paymentMethod, d.date.friendlyLabel(),
                            d.paidBy?.let { "paid by ${if (it == myUid) "you" else book.memberName(it)}" },
                        ).joinToString(" · "),
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Text(
                    (if (d.type == TxType.INCOME) "+" else "") + formatMoney(d.amount, book.currency),
                    style = MaterialTheme.typography.titleMedium,
                )
            }
            Spacer(Modifier.height(12.dp))
            Button(onClick = { onReview(d) }, modifier = Modifier.fillMaxWidth()) { Text("Review and save") }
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
                        TextButton(onClick = onSetup) { Text("Model and storage") }
                    }
                    engine == EngineState.Loading -> {
                        Text("Starting the model… the first time takes a few seconds.", style = MaterialTheme.typography.bodyMedium)
                        Spacer(Modifier.height(8.dp))
                        LinearProgressIndicator(Modifier.fillMaxWidth())
                    }
                    model is ModelState.Downloading -> {
                        Text(
                            "Downloading ${model.model.label}: ${"%.1f".format(model.done / 1e9)} of ${model.model.sizeLabel}" +
                                if (model.waitingForWifi) " · waiting for Wi-Fi" else "",
                            style = MaterialTheme.typography.bodyMedium,
                        )
                        Spacer(Modifier.height(8.dp))
                        LinearProgressIndicator({ model.progress }, Modifier.fillMaxWidth())
                        Text(
                            "Basic answers work in the meantime.", style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 6.dp),
                        )
                    }
                    model is ModelState.Checking -> {
                        Text("Checking the downloaded file…", style = MaterialTheme.typography.bodyMedium)
                        Spacer(Modifier.height(8.dp))
                        LinearProgressIndicator(Modifier.fillMaxWidth())
                    }
                    model is ModelState.Failed -> {
                        Text(model.reason, style = MaterialTheme.typography.bodyMedium)
                        TextButton(onClick = onSetup) { Text("Try again") }
                    }
                    !supported -> {
                        Text("Basic mode", style = MaterialTheme.typography.titleSmall)
                        Text(
                            "Quick entries and common questions work on this phone. The smarter on-device model needs a 64-bit phone.",
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    else -> {
                        Text("Basic mode", style = MaterialTheme.typography.titleSmall)
                        Text(
                            "Simple questions and quick entries work now. For smarter answers, download the on-device model once (Wi-Fi).",
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(Modifier.height(8.dp))
                        FilledTonalButton(onClick = onSetup) { Text("Get the model") }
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
        title = { Text("$ASSISTANT_NAME's model") },
        text = {
            Column {
                Text(
                    "The model runs on this phone, so it works offline and nothing you ask is sent anywhere. " +
                        "It's downloaded once from Hugging Face. Free space: ${"%.1f GB".format(models.freeBytes() / 1e9)}.",
                    style = MaterialTheme.typography.bodyMedium,
                )
                Spacer(Modifier.height(12.dp))
                AssistantModel.entries.forEach { m ->
                    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.Top) {
                        RadioButton(pick == m, { pick = m }, enabled = !downloading)
                        Column(Modifier.padding(top = 12.dp)) {
                            Text(
                                "${m.label} · ${m.sizeLabel}" + (if (m == installed) " · installed" else ""),
                                style = MaterialTheme.typography.titleSmall,
                            )
                            Text(m.blurb, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            if (!models.fits(m)) Text(
                                "This phone has ${"%.0f".format(models.ramGb())} GB of memory, so the model may be slow or fail to start. Basic mode keeps working either way.",
                                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error,
                            )
                        }
                    }
                }
                Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("Use mobile data too", Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                    Switch(mobileData, { mobileData = it }, enabled = !downloading)
                }
                error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
            }
        },
        confirmButton = {
            when {
                downloading -> TextButton(onClick = { models.cancel(); models.refresh(); onDismiss() }) { Text("Cancel download") }
                pick == installed -> TextButton(onClick = onDismiss) { Text("Done") }
                else -> Button(onClick = {
                    error = models.download(pick, mobileData)
                    if (error == null) onDismiss()
                }) { Text("Download ${pick.sizeLabel}") }
            }
        },
        dismissButton = {
            if (installed != null && !downloading) TextButton(onClick = { models.delete(); onDismiss() }) { Text("Delete model") }
            else TextButton(onClick = onDismiss) { Text("Close") }
        },
    )
}
