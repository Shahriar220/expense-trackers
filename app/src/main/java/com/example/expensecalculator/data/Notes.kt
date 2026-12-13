package com.example.expensecalculator.data

/**
 * Task notes are a small subset of Markdown, written by the web app's formatting editor:
 *   **bold**   *italic*   ~~strikethrough~~   "- " bullet lines   "1. " numbered lines
 * A backslash makes the next character literal. Mirrors web/src/core/notes.ts.
 */
object Notes {
    data class Span(val text: String, val bold: Boolean, val italic: Boolean, val strike: Boolean)

    private enum class Mark { BOLD, ITALIC, STRIKE }
    private sealed interface Token
    private data class Text(val text: String) : Token
    private data class Marker(val mark: Mark, val raw: String) : Token

    private fun tokenize(line: String): List<Token> {
        val out = mutableListOf<Token>()
        val buf = StringBuilder()
        fun flush() { if (buf.isNotEmpty()) { out += Text(buf.toString()); buf.clear() } }
        var i = 0
        while (i < line.length) {
            val c = line[i]
            val next = line.getOrNull(i + 1)
            when {
                c == '\\' && next != null -> { buf.append(next); i++ }
                c == '*' && next == '*' -> { flush(); out += Marker(Mark.BOLD, "**"); i++ }
                c == '*' -> { flush(); out += Marker(Mark.ITALIC, "*") }
                c == '~' && next == '~' -> { flush(); out += Marker(Mark.STRIKE, "~~"); i++ }
                else -> buf.append(c)
            }
            i++
        }
        flush()
        return out
    }

    /** One line into formatted runs. A marker with no partner stays as literal text. */
    fun parseInline(line: String): List<Span> {
        val tokens = tokenize(line)
        val lonely = Mark.entries.mapNotNull { m ->
            val at = tokens.indices.filter { (tokens[it] as? Marker)?.mark == m }
            if (at.size % 2 == 1) at.last() else null
        }.toSet()
        var bold = false; var italic = false; var strike = false
        val spans = mutableListOf<Span>()
        fun push(text: String) {
            val last = spans.lastOrNull()
            if (last != null && last.bold == bold && last.italic == italic && last.strike == strike) {
                spans[spans.lastIndex] = last.copy(text = last.text + text)
            } else spans += Span(text, bold, italic, strike)
        }
        tokens.forEachIndexed { i, t ->
            when {
                t is Text -> push(t.text)
                i in lonely -> push((t as Marker).raw)
                else -> when ((t as Marker).mark) {
                    Mark.BOLD -> bold = !bold
                    Mark.ITALIC -> italic = !italic
                    Mark.STRIKE -> strike = !strike
                }
            }
        }
        return spans
    }

    private val BULLET = Regex("^[-•]\\s")
    private val NUMBERED = Regex("^(\\d+)\\.\\s")

    /** Notes as one line of plain text, for the task card and search. */
    fun plain(md: String): String {
        if (md.isEmpty()) return ""
        var number = 0
        return md.split('\n').map { line ->
            val text = { s: String -> parseInline(s).joinToString("") { it.text } }
            when {
                BULLET.containsMatchIn(line) -> { number = 0; "• " + text(line.replaceFirst(BULLET, "")) }
                NUMBERED.containsMatchIn(line) -> { number++; "$number. " + text(line.replaceFirst(NUMBERED, "")) }
                else -> { number = 0; text(line) }
            }.trim()
        }.filter { it.isNotEmpty() }.joinToString(" ")
    }
}
