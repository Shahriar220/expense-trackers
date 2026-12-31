package com.example.expensecalculator.assistant

import android.content.Context
import com.example.expensecalculator.data.Book
import com.example.expensecalculator.data.Transaction
import com.example.expensecalculator.data.TransactionRepository
import com.example.expensecalculator.util.tr
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File
import java.time.LocalDate

data class ChatItem(
    val id: Long,
    val fromUser: Boolean,
    val text: String,
    val draft: DraftEntry? = null,
    /** False for answers from the built-in rules. */
    val byModel: Boolean = false,
)

sealed interface EngineState {
    /** No model downloaded: the built-in rules answer. */
    data object Basic : EngineState
    data object Loading : EngineState
    data object Ready : EngineState
    data class Failed(val reason: String) : EngineState
}

/**
 * The assistant for the whole app: the chat, the downloaded model and when it's in memory.
 * The model is loaded when the assistant screen opens and released a minute after it closes,
 * because it takes 1–3 GB of memory.
 */
class AssistantController(
    context: Context,
    private val scope: CoroutineScope,
    private val transactions: TransactionRepository,
) {
    val models = ModelManager(context.applicationContext, scope)
    private val cacheDir = context.cacheDir.path

    private val _chat = MutableStateFlow<List<ChatItem>>(emptyList())
    val chat: StateFlow<List<ChatItem>> = _chat
    private val _busy = MutableStateFlow(false)
    val busy: StateFlow<Boolean> = _busy
    private val _engine = MutableStateFlow<EngineState>(EngineState.Basic)
    val engine: StateFlow<EngineState> = _engine

    private var loaded: LiteRtEngine? = null
    private var loadedFile: File? = null
    private var releaseJob: Job? = null
    private var chatBookId: String? = null
    private var nextId = 0L
    private var txCache: Triple<String, Long, List<Transaction>>? = null

    /** Called when the assistant screen opens: loads the model if there is one. */
    fun open(book: Book?) {
        releaseJob?.cancel()
        if (book != null && book.id != chatBookId) {
            chatBookId = book.id
            _chat.value = emptyList()
        }
        val ready = models.state.value as? ModelState.Ready
        if (ready == null) {
            closeEngine()
            _engine.value = EngineState.Basic
            return
        }
        if (loaded != null && loadedFile == ready.file) return
        closeEngine()
        _engine.value = EngineState.Loading
        scope.launch {
            try {
                // GPU is several times faster where it works; some phones lack OpenCL, so fall back to CPU.
                val e = try {
                    LiteRtEngine(ready.file.absolutePath, cacheDir, useGpu = true).also { it.load() }
                } catch (gpu: Exception) {
                    LiteRtEngine(ready.file.absolutePath, cacheDir, useGpu = false).also { it.load() }
                }
                loaded = e; loadedFile = ready.file
                _engine.value = EngineState.Ready
            } catch (t: Throwable) {
                _engine.value = EngineState.Failed(
                    if (t is OutOfMemoryError) tr("The phone doesn't have enough free memory for this model.")
                    else tr("The model couldn't start ({0}). Basic answers still work.", t.message ?: t.javaClass.simpleName)
                )
            }
        }
    }

    /** Called when the screen closes. The model stays loaded for a minute in case it reopens. */
    fun close() {
        releaseJob?.cancel()
        releaseJob = scope.launch {
            delay(60_000)
            closeEngine()
            if (_engine.value == EngineState.Ready) _engine.value = EngineState.Basic
        }
    }

    private fun closeEngine() {
        loaded?.close()
        loaded = null; loadedFile = null
    }

    fun clear() {
        _chat.value = emptyList()
    }

    /** [shown] is what the chat displays, for a suggestion shown in the app's language but asked in English. */
    fun send(text: String, book: Book, myUid: String?, shown: String = text) {
        val q = text.trim()
        if (q.isEmpty() || _busy.value) return
        val history = _chat.value.takeLast(Assistant.MAX_HISTORY).map { Turn(it.fromUser, it.text) }
        _chat.update { it + ChatItem(nextId++, true, shown.trim()) }
        _busy.value = true
        scope.launch {
            val reply = try {
                val ctx = ToolContext(book, transactionsOf(book), myUid, LocalDate.now())
                val engine = loaded.takeIf { _engine.value == EngineState.Ready }
                Assistant(engine).ask(q, history, ctx)
            } catch (e: Exception) {
                AssistantReply(tr("Sorry, I couldn't read this book's entries right now. Check your connection and try again."))
            }
            _chat.update { it + ChatItem(nextId++, false, reply.text, reply.draft, reply.byModel) }
            _busy.value = false
        }
    }

    /** All of the book's entries, cached briefly so follow-up questions are instant. */
    private suspend fun transactionsOf(book: Book): List<Transaction> {
        val now = System.currentTimeMillis()
        txCache?.let { (id, at, list) -> if (id == book.id && now - at < 30_000) return list }
        return transactions.getAll(book.id).also { txCache = Triple(book.id, now, it) }
    }
}
