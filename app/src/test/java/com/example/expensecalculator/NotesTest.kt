package com.example.expensecalculator

import com.example.expensecalculator.data.Notes
import org.junit.Assert.assertEquals
import org.junit.Test

/** Same cases as web/src/core/notes.test.ts where they overlap. */
class NotesTest {
    @Test fun `reads bold, italic and strikethrough`() {
        val s = Notes.parseInline("a **b** *c* ~~d~~ ***e***")
        assertEquals(listOf("a ", "b", " ", "c", " ", "d", " ", "e"), s.map { it.text })
        assertEquals(listOf(false, true, false, false, false, false, false, true), s.map { it.bold })
        assertEquals(listOf(false, false, false, true, false, false, false, true), s.map { it.italic })
        assertEquals(listOf(false, false, false, false, false, true, false, false), s.map { it.strike })
    }

    @Test fun `leaves lone markers and escapes as text`() {
        assertEquals("5 * 3 = 15", Notes.plain("5 * 3 = 15"))
        assertEquals("a *b* \\ c", Notes.plain("a \\*b\\* \\\\ c"))
    }

    @Test fun `lists become one readable line`() {
        assertEquals("Buy: • milk • eggs 1. call", Notes.plain("Buy:\n- milk\n- **eggs**\n\n1. call"))
        assertEquals("1. a 2. b - not a list", Notes.plain("1. a\n2. b\n\\- not a list"))
        assertEquals("", Notes.plain(""))
    }
}
