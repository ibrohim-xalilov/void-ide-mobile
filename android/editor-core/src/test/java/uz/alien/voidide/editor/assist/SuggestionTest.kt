package uz.alien.voidide.editor.assist

import org.junit.Assert.assertEquals
import org.junit.Test

/** Putting a picked suggestion into the text. */
class SuggestionTest {

    @Test
    fun applyReplacesTheTypedPrefix() {
        val (text, cursor) = Suggestion("path", 6, "path", emptyList()).applyTo("import os\nos.pa", 15)
        assertEquals("import os\nos.path", text)
        assertEquals(text.length, cursor)
    }

    @Test
    fun applyKeepsTextAfterTheCursor() {
        val (text, cursor) = Suggestion("print", 3, "print", emptyList()).applyTo("x = pri(1)", 7)
        assertEquals("x = print(1)", text)
        assertEquals(9, cursor)
    }

    @Test
    fun applyPutsTheCursorInsideATemplate() {
        val s = Suggestion("if", 14, "if :", emptyList(), cursorInInsert = 3)
        val (text, cursor) = s.applyTo("x = 1\ni", 7)
        assertEquals("x = 1\nif :", text)
        assertEquals(9, cursor)   // between "if " and ":"
    }

    @Test
    fun applyAddsAutoImportAndMovesTheCursor() {
        // An auto-import completion: insert "Path" and add an import on line 0.
        val importEdit = LspEdit(0, 0, 0, 0, "from pathlib import Path\n")
        val (text, cursor) = Suggestion("Path", 7, "Path", listOf(importEdit)).applyTo("p = Pa", 6)
        assertEquals("from pathlib import Path\np = Path", text)
        assertEquals(text.length, cursor)
    }

    @Test
    fun autoImportAtTheWordsOwnSpotDoesNotEatIt() {
        // The word is at the very start of the file, where the import goes too.
        val importEdit = LspEdit(0, 0, 0, 0, "from traceback import print_exc\n")
        val s = Suggestion("print_exc", 3, "print_exc()", listOf(importEdit), cursorInInsert = 10)
        val (text, cursor) = s.applyTo("print# note", 5)
        assertEquals("from traceback import print_exc\nprint_exc()# note", text)
        assertEquals("from traceback import print_exc\nprint_exc(".length, cursor)
    }

    @Test
    fun lspPositionsPastTheEndAreClamped() {
        assertEquals(6, lspOffset("ab\ncd\n", 2, 0))
        assertEquals(6, lspOffset("ab\ncd\n", 9, 0))
        assertEquals(4, lspOffset("ab\ncd\n", 1, 1))
    }
}
