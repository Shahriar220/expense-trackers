package com.example.expensecalculator.assistant

import com.google.ai.edge.litertlm.Backend
import com.google.ai.edge.litertlm.Content
import com.google.ai.edge.litertlm.Contents
import com.google.ai.edge.litertlm.ConversationConfig
import com.google.ai.edge.litertlm.Engine
import com.google.ai.edge.litertlm.EngineConfig
import com.google.ai.edge.litertlm.Message
import com.google.ai.edge.litertlm.SamplerConfig
import com.google.ai.edge.litertlm.ThinkingConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * Runs a downloaded `.litertlm` model with Google's LiteRT-LM runtime, fully on the device.
 * Loading takes a few seconds and a lot of memory, so the app keeps one instance and closes it when idle.
 */
class LiteRtEngine(
    modelPath: String,
    cacheDir: String?,
    useGpu: Boolean = false,
) : LlmEngine, AutoCloseable {

    private val engine = Engine(
        EngineConfig(
            modelPath = modelPath,
            backend = if (useGpu) Backend.GPU() else Backend.CPU(),
            maxNumTokens = MAX_TOKENS,
            cacheDir = cacheDir,
        )
    )
    private val lock = Mutex()

    /** Loads the model. Slow (seconds): call off the main thread, before the first question. */
    suspend fun load() = withContext(Dispatchers.Default) {
        lock.withLock { if (!engine.isInitialized()) engine.initialize() }
    }

    override suspend fun generate(system: String, turns: List<Turn>): String = withContext(Dispatchers.Default) {
        lock.withLock {
            if (!engine.isInitialized()) engine.initialize()
            val config = ConversationConfig(
                systemInstruction = Contents.of(safe(system)),
                initialMessages = turns.dropLast(1).map { if (it.fromUser) Message.user(safe(it.text)) else Message.model(safe(it.text)) },
                // Low temperature: we want the same tool for the same question, not creativity.
                samplerConfig = SamplerConfig(topK = 1, topP = 1.0, temperature = 0.0, seed = 1),
                maxOutputToken = MAX_OUTPUT,
                thinkingConfig = ThinkingConfig(enableThinking = false, thinkingTokenBudget = 0),
            )
            engine.createConversation(config).use { conversation ->
                val reply = conversation.sendMessage(safe(turns.last().text))
                reply.contents.contents.filterIsInstance<Content.Text>().joinToString("") { it.text }
                    .replace(THINK, "").trim()
            }
        }
    }

    override fun close() {
        runCatching { engine.close() }
    }

    companion object {
        /** Prompt + history + reply. The system prompt is about 1,500 tokens. */
        const val MAX_TOKENS = 4096
        const val MAX_OUTPUT = 256
        /**
         * Drops characters outside the Basic Multilingual Plane (emoji like 🏠). The runtime's JNI layer passes
         * them in Java's modified UTF-8, which its JSON parser rejects by aborting the whole process.
         * Bangla, ৳ and other BMP text are unaffected.
         */
        fun safe(text: String): String {
            if (text.none { it.isSurrogate() }) return text
            val sb = StringBuilder(text.length)
            var i = 0
            while (i < text.length) {
                val cp = text.codePointAt(i)
                if (cp <= 0xFFFF) sb.append(cp.toChar())
                i += Character.charCount(cp)
            }
            return sb.toString().replace(Regex(" {2,}"), " ").trim()
        }

        /** Some models (Qwen3) wrap reasoning in think tags even when it's off. */
        private val THINK = Regex("(?s)<think>.*?</think>")
    }
}
