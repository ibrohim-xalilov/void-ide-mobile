package uz.alien.voidide.editor.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import uz.alien.voidide.editor.core.BracketMatcher.Pos

class EditingCoreTest {

    // --- Brackets ----------------------------------------------------------------

    private fun pair(code: String, line: Int, offset: Int): Pair<Pos, Pos>? {
        val lines = code.split('\n')
        val cache = HighlightCache(PythonLexer).apply { update(lines) }
        return BracketMatcher.find(lines, cache::tokens, line, offset)
    }

    @Test
    fun bracketBeforeOrAfterTheCursor() {
        // print(|len(x))  -> the "(" before the cursor pairs with the last ")".
        assertEquals(Pos(0, 5) to Pos(0, 12), pair("print(len(x))", 0, 6))
        // |print... nothing; print|(len -> the "(" after the cursor.
        assertNull(pair("print(len(x))", 0, 0))
        assertEquals(Pos(0, 5) to Pos(0, 12), pair("print(len(x))", 0, 5))
        // len(x)|) -> the ")" before the cursor pairs with len's "(".
        assertEquals(Pos(0, 11) to Pos(0, 9), pair("print(len(x))", 0, 12))
    }

    @Test
    fun acrossLinesSkippingStringsAndComments() {
        val code = "data = {\n  \"a\": \")\",  # ( note\n  \"b\": [1, 2],\n}"
        assertEquals(Pos(0, 7) to Pos(3, 0), pair(code, 0, 8))
        assertEquals(Pos(3, 0) to Pos(0, 7), pair(code, 3, 1))
        // A bracket inside a string is not a bracket.
        assertNull(pair(code, 1, 9))
        // Unbalanced: no partner.
        assertNull(pair("print((1)", 0, 5))   // the outer "(" has no partner
    }

    // --- Undo / redo -------------------------------------------------------------

    /** A tiny document with selection, recording into [history] like the view does. */
    private class Doc(var text: String, val history: EditHistory) {
        var now = 0L
        fun type(at: Int, s: String) = change(at, at, s)
        fun change(start: Int, end: Int, s: String) {
            val removed = text.substring(start, end)
            text = text.substring(0, start) + s + text.substring(end)
            history.record(EditHistory.Edit(start, removed, s, end to end, start + s.length to start + s.length), now)
        }
        val asDocument = EditHistory.Document { start, end, s -> text = text.substring(0, start) + s + text.substring(end) }
    }

    @Test
    fun typingJoinsOneStepAndNewLinesSplitThem() {
        val d = Doc("", EditHistory())
        "print(1)".forEachIndexed { i, c -> d.now += 100; d.type(i, c.toString()) }
        d.now += 100; d.type(8, "\n")
        "x".forEachIndexed { i, c -> d.now += 100; d.type(9 + i, c.toString()) }
        assertEquals("print(1)\nx", d.text)
        assertEquals(9 to 9, d.history.undo(d.asDocument))   // "x" (joined with nothing before the newline)
        assertEquals("print(1)\n", d.text)
        d.history.undo(d.asDocument)                          // the newline
        assertEquals("print(1)", d.text)
        d.history.undo(d.asDocument)                          // the whole word burst
        assertEquals("", d.text)
        assertFalse(d.history.canUndo)
        d.history.redo(d.asDocument)
        assertEquals("print(1)", d.text)
    }

    @Test
    fun enterAndItsAutoIndentAreOneStep() {
        val d = Doc("if x:", EditHistory())
        d.now = 1_000; d.type(5, "\n")
        d.now += 20; d.type(6, "  ")          // EditorAssist's indentation, a frame later
        assertEquals("if x:\n  ", d.text)
        d.history.undo(d.asDocument)
        assertEquals("if x:", d.text)
    }

    @Test
    fun aPauseOrAJumpStartsANewStep() {
        val d = Doc("", EditHistory(mergeWindowMs = 1000))
        d.type(0, "a"); d.now += 100; d.type(1, "b")
        d.now += 5_000; d.type(2, "c")            // after a pause
        d.now += 100; d.type(0, "Z")              // somewhere else
        d.history.undo(d.asDocument); assertEquals("abc", d.text)
        d.history.undo(d.asDocument); assertEquals("ab", d.text)
        d.history.undo(d.asDocument); assertEquals("", d.text)
    }

    @Test
    fun theKeyboardRewritingItsWordAndBackspacesJoin() {
        val d = Doc("x = ", EditHistory())
        // Composing: "p" -> "pr" -> "pri" replaces the composing region each time.
        d.type(4, "p"); d.now += 50
        d.change(4, 5, "pr"); d.now += 50
        d.change(4, 6, "pri"); d.now += 50
        // Backspace twice.
        d.change(6, 7, ""); d.now += 50
        d.change(5, 6, "")
        assertEquals("x = p", d.text)
        d.history.undo(d.asDocument)
        assertEquals("x = ", d.text)
        assertTrue(d.history.canRedo)
        d.history.redo(d.asDocument)
        assertEquals("x = p", d.text)
        // A new edit drops the redo branch.
        d.history.undo(d.asDocument); d.now += 5_000; d.type(4, "q")
        assertFalse(d.history.canRedo)
    }
}
