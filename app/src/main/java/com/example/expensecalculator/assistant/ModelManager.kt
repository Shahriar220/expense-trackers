package com.example.expensecalculator.assistant

import android.app.ActivityManager
import android.app.DownloadManager
import android.content.Context
import android.net.Uri
import android.os.StatFs
import androidx.core.content.edit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.security.MessageDigest
import com.example.expensecalculator.util.formatDecimal
import com.example.expensecalculator.util.localDigits
import com.example.expensecalculator.util.msg
import com.example.expensecalculator.util.tr

/**
 * A model the assistant can download. Files are pinned to a revision and checked by SHA-256.
 * Qwen3 0.6B was tested too and dropped: on unseen questions it did no better than the built-in rules.
 */
enum class AssistantModel(
    val label: String,
    /** English; translated where it is shown. */
    val blurb: String,
    val fileName: String,
    val url: String,
    val bytes: Long,
    val sha256: String,
    /** Phones with less memory than this get the smaller model recommended. */
    val minRamGb: Int,
) {
    GEMMA_4_E2B(
        "Gemma 4 E2B", msg("Google's on-device model. Better answers; needs a phone with 6 GB of memory or more."),
        "gemma-4-E2B-it.litertlm",
        "https://huggingface.co/litert-community/gemma-4-E2B-it-litert-lm/resolve/0cf3bf1bda4b23e529296ca85ea8ba97807e027c/gemma-4-E2B-it.litertlm",
        2_588_147_712, "181938105e0eefd105961417e8da75903eacda102c4fce9ce90f50b97139a63c", 6,
    );

    val sizeLabel: String get() = if (bytes >= 1_000_000_000) tr("{0} GB", formatDecimal(bytes / 1e9, 1)) else tr("{0} MB", localDigits(bytes / 1_000_000))
}

sealed interface ModelState {
    data object None : ModelState
    data class Downloading(val model: AssistantModel, val done: Long, val waitingForWifi: Boolean) : ModelState {
        val progress: Float get() = (done.toFloat() / model.bytes).coerceIn(0f, 1f)
    }
    data class Checking(val model: AssistantModel) : ModelState
    data class Ready(val model: AssistantModel, val file: File) : ModelState
    data class Failed(val model: AssistantModel, val reason: String) : ModelState
}

/**
 * Downloads the model with Android's DownloadManager (resumes, shows a notification, Wi-Fi only
 * unless the user allows mobile data), checks it, and keeps track of which one is installed.
 */
class ModelManager(private val context: Context, private val scope: CoroutineScope) {

    private val prefs = context.getSharedPreferences("assistant", Context.MODE_PRIVATE)
    private val dm = context.getSystemService(DownloadManager::class.java)
    /** App-specific storage: no permission needed, removed with the app, and DownloadManager can write to it. */
    private val dir: File get() = (context.getExternalFilesDir(DIR) ?: File(context.filesDir, DIR)).apply { mkdirs() }

    private val _state = MutableStateFlow<ModelState>(ModelState.None)
    val state: StateFlow<ModelState> = _state
    private var watcher: Job? = null

    init {
        refresh()
    }

    /** The runtime ships only for 64-bit phones (and emulators); 32-bit phones keep basic mode. */
    val supported: Boolean = android.os.Build.SUPPORTED_64_BIT_ABIS.any { it == "arm64-v8a" || it == "x86_64" }

    /** The phone's total memory in GB. */
    fun ramGb(): Double {
        val mem = ActivityManager.MemoryInfo().also { context.getSystemService(ActivityManager::class.java).getMemoryInfo(it) }
        return mem.totalMem / 1e9
    }

    /** False on phones likely too small to run [model]; the user may still try. */
    fun fits(model: AssistantModel) = ramGb() >= model.minRamGb - 0.5

    fun fileFor(model: AssistantModel) = File(dir, model.fileName)

    fun freeBytes(): Long = runCatching { StatFs(dir.path).availableBytes }.getOrDefault(0L)

    /** Re-reads what's installed or downloading, e.g. after the app restarts mid-download. */
    fun refresh() {
        val chosen = prefs.getString(KEY_MODEL, null)?.let { runCatching { AssistantModel.valueOf(it) }.getOrNull() }
            // A complete file already in the folder (e.g. copied over USB while testing) is picked up and checked.
            ?: AssistantModel.entries.firstOrNull { fileFor(it).length() == it.bytes }
                ?.also { prefs.edit { putString(KEY_MODEL, it.name) } }
        val id = prefs.getLong(KEY_DOWNLOAD, -1)
        when {
            chosen == null -> _state.value = ModelState.None
            id >= 0 -> watch(chosen, id)
            prefs.getBoolean(KEY_VERIFIED, false) && fileFor(chosen).length() == chosen.bytes ->
                _state.value = ModelState.Ready(chosen, fileFor(chosen))
            fileFor(chosen).length() == chosen.bytes -> verify(chosen)
            else -> _state.value = ModelState.None
        }
    }

    /** Starts downloading [model]. Returns a message when it can't start. */
    fun download(model: AssistantModel, allowMobileData: Boolean): String? {
        val needed = model.bytes + 200_000_000
        if (freeBytes() < needed) {
            return tr("Not enough space: {0} needs {1}, and the phone has {2} GB free.", model.label, model.sizeLabel, formatDecimal(freeBytes() / 1e9, 1))
        }
        cancel()
        dir.listFiles()?.forEach { it.delete() } // only one model at a time
        val request = DownloadManager.Request(Uri.parse(model.url))
            .setTitle(tr("{0} model · {1}", ASSISTANT_NAME, model.label))
            .setDescription(tr("{0} · for the on-device assistant", model.sizeLabel))
            .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE)
            .setDestinationInExternalFilesDir(context, DIR, model.fileName)
            .setAllowedOverMetered(allowMobileData)
            .setAllowedOverRoaming(false)
        val id = dm.enqueue(request)
        prefs.edit {
            putString(KEY_MODEL, model.name); putLong(KEY_DOWNLOAD, id); putBoolean(KEY_VERIFIED, false)
        }
        watch(model, id)
        return null
    }

    fun cancel() {
        watcher?.cancel()
        val id = prefs.getLong(KEY_DOWNLOAD, -1)
        if (id >= 0) runCatching { dm.remove(id) }
        prefs.edit { remove(KEY_DOWNLOAD) }
    }

    /** Removes the model to free space. Questions then use the built-in rules. */
    fun delete() {
        cancel()
        dir.listFiles()?.forEach { it.delete() }
        prefs.edit { clear() }
        _state.value = ModelState.None
    }

    private fun watch(model: AssistantModel, id: Long) {
        watcher?.cancel()
        watcher = scope.launch(Dispatchers.IO) {
            while (isActive) {
                val q = dm.query(DownloadManager.Query().setFilterById(id))
                val row = q.use { c ->
                    if (!c.moveToFirst()) null
                    else Triple(
                        c.getInt(c.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS)),
                        c.getLong(c.getColumnIndexOrThrow(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR)),
                        c.getInt(c.getColumnIndexOrThrow(DownloadManager.COLUMN_REASON)),
                    )
                }
                if (row == null) {
                    prefs.edit { remove(KEY_DOWNLOAD) }
                    _state.value = ModelState.Failed(model, tr("The download was cancelled."))
                    return@launch
                }
                val (status, done, reason) = row
                when (status) {
                    DownloadManager.STATUS_SUCCESSFUL -> {
                        prefs.edit { remove(KEY_DOWNLOAD) }
                        verify(model)
                        return@launch
                    }
                    DownloadManager.STATUS_FAILED -> {
                        prefs.edit { remove(KEY_DOWNLOAD) }
                        _state.value = ModelState.Failed(model, failureText(reason))
                        return@launch
                    }
                    else -> _state.value = ModelState.Downloading(
                        model, done,
                        waitingForWifi = status == DownloadManager.STATUS_PAUSED &&
                            (reason == DownloadManager.PAUSED_QUEUED_FOR_WIFI || reason == DownloadManager.PAUSED_WAITING_FOR_NETWORK),
                    )
                }
                delay(1_000)
            }
        }
    }

    /** Checks the size and SHA-256 once, so a broken or tampered file is never loaded. */
    private fun verify(model: AssistantModel) {
        _state.value = ModelState.Checking(model)
        scope.launch {
            val file = fileFor(model)
            val ok = withContext(Dispatchers.IO) { file.length() == model.bytes && sha256(file) == model.sha256 }
            if (ok) {
                prefs.edit { putBoolean(KEY_VERIFIED, true) }
                _state.value = ModelState.Ready(model, file)
            } else {
                file.delete()
                prefs.edit { remove(KEY_MODEL) }
                _state.value = ModelState.Failed(model, tr("The downloaded file was damaged. Please try again."))
            }
        }
    }

    private fun sha256(file: File): String {
        val md = MessageDigest.getInstance("SHA-256")
        file.inputStream().buffered(1 shl 20).use { input ->
            val buf = ByteArray(1 shl 20)
            while (true) {
                val n = input.read(buf)
                if (n < 0) break
                md.update(buf, 0, n)
            }
        }
        return md.digest().joinToString("") { "%02x".format(it) }
    }

    private fun failureText(reason: Int) = when (reason) {
        DownloadManager.ERROR_INSUFFICIENT_SPACE -> tr("The phone ran out of space.")
        DownloadManager.ERROR_HTTP_DATA_ERROR, DownloadManager.ERROR_CANNOT_RESUME -> tr("The connection dropped. Please try again.")
        else -> tr("The download failed (code {0}). Please try again.", reason)
    }

    private companion object {
        const val DIR = "models"
        const val KEY_MODEL = "model"
        const val KEY_DOWNLOAD = "downloadId"
        const val KEY_VERIFIED = "verified"
    }
}
