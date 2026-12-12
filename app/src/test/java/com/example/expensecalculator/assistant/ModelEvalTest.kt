package com.example.expensecalculator.assistant

import kotlinx.coroutines.runBlocking
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File

/**
 * Runs a real model on this computer against `assistant-eval.json`. Skipped unless a model is given:
 * ./gradlew :app:testDebugUnitTest --tests '*ModelEval*' -PassistantModel=/path/to/model.litertlm
 * Writes the per-question results to app/build/assistant-eval-<model>.txt.
 */
class ModelEvalTest {

    @Test fun scoreModel() {
        val path = System.getProperty("assistant.model")
        assumeTrue("No model given", !path.isNullOrBlank())
        val modelName = File(path!!).nameWithoutExtension
        val t0 = System.currentTimeMillis()
        val engine = LiteRtEngine(path, cacheDir = System.getProperty("java.io.tmpdir"), useGpu = System.getProperty("assistant.gpu") == "true")
        runBlocking { engine.load() }
        val loadMs = System.currentTimeMillis() - t0

        // Records what the model actually wrote, to show next to failures.
        val raw = mutableListOf<String>()
        val recording = object : LlmEngine {
            override suspend fun generate(system: String, turns: List<Turn>) = engine.generate(system, turns).also { raw += it }
        }
        val alone = Assistant(recording, Assistant.Mode.MODEL_ONLY)
        val shippedMode = Assistant.Mode.valueOf(System.getProperty("assistant.mode")?.takeIf { it.isNotBlank() } ?: "MODEL_FIRST")
        val withRules = Assistant(engine, shippedMode)
        val setName = System.getProperty("assistant.cases")?.takeIf { it.isNotBlank() } ?: "assistant-eval.json"
        val cases = EvalSet.load(setName)
        val lines = mutableListOf<String>()
        var passAlone = 0
        var passWithRules = 0
        val times = mutableListOf<Long>()
        val byKind = mutableMapOf<String, IntArray>()
        engine.use {
            cases.forEach { c ->
                val ctx = EvalSet.context(c.book)
                raw.clear()
                val s = System.currentTimeMillis()
                val r = runCatching { runBlocking { alone.ask(c.q, emptyList(), ctx) } }
                    .getOrElse { AssistantReply("(error: ${it.message})") }
                times += System.currentTimeMillis() - s
                val why = EvalSet.check(c, r)
                val rawAlone = raw.joinToString(" | ") { it.replace("\n", " ").take(200) }
                // The shipped behaviour: the same question with the rules as a safety net.
                val whyShipped = EvalSet.check(c, runBlocking { withRules.ask(c.q, emptyList(), ctx) })
                if (why == null) passAlone++
                if (whyShipped == null) passWithRules++
                byKind.getOrPut(c.kind) { IntArray(2) }.let { it[0] += if (why == null) 1 else 0; it[1]++ }
                lines += "${if (why == null) "✓" else "✗"} [${c.kind}] ${c.q}  (${times.last()} ms)" +
                    (why?.let { "\n    model alone: $it\n    model wrote: $rawAlone" } ?: "") +
                    (if ((why == null) != (whyShipped == null)) "\n    $shippedMode: ${whyShipped ?: "pass"}" else "") +
                    "\n    → ${r.text.replace("\n", " ").take(160)}"
            }
        }
        val n = cases.size
        val report = buildString {
            appendLine("Model: $modelName · set: $setName")
            appendLine("Load: $loadMs ms · median answer ${times.sorted()[times.size / 2]} ms · slowest ${times.max()} ms")
            appendLine("Model alone: $passAlone/$n (${passAlone * 100 / n}%) · $shippedMode: $passWithRules/$n (${passWithRules * 100 / n}%)")
            byKind.forEach { (k, v) -> appendLine("  $k: ${v[0]}/${v[1]}") }
            appendLine()
            lines.forEach { appendLine(it) }
        }
        println(report)
        File("build/assistant-eval-$modelName-${setName.removeSuffix(".json")}.txt").writeText(report)
    }
}
