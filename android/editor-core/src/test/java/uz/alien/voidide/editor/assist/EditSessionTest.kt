package uz.alien.voidide.editor.assist

import org.junit.Assert.assertEquals
import org.junit.Test
import uz.alien.voidide.editor.assist.EditSession.State

/** The help between keystrokes, as the code view feeds it: each change in turn. */
class EditSessionTest {

    /** Types [text] one character at a time at the cursor, as a keyboard would. */
    private fun EditSession.type(text: String) {
        for (ch in text) {
            val s = state
            onChange(State(s.text.substring(0, s.start) + ch + s.text.substring(s.start), s.start + 1))
        }
    }

    /** The text with "|" at the cursor. */
    private fun EditSession.shown() = state.text.substring(0, state.start) + "|" + state.text.substring(state.start)

    @Test
    fun enterAfterAColonIndents() {
        val session = EditSession("if x:", 5)
        session.type("\n")
        assertEquals("if x:\n  |", session.shown())
    }

    @Test
    fun anOpeningBracketGetsItsPairAndTheCloserIsTypedOver() {
        val session = EditSession()
        session.type("print(")
        assertEquals("print(|)", session.shown())
        session.type("1)")
        assertEquals("print(1)|", session.shown())
    }

    @Test
    fun aTracebackLineTakesTheCursorThere() {
        val session = EditSession("a = 1\nb = 2\nc = 3", 0)
        session.moveCursor(session.lineStart(2))
        assertEquals("a = 1\n|b = 2\nc = 3", session.shown())
        assertEquals(session.state.text.length, session.lineStart(9))   // past the end: the end
    }

    @Test
    fun aCloserAfterAnUnclosedOpenerIsJustTyped() {
        val session = EditSession("x = [1, 2", 9)
        session.type("]")
        assertEquals("x = [1, 2]|", session.shown())
    }

    @Test
    fun whileComposingTheTextIsTakenAsItIs() {
        val session = EditSession()
        val shown = session.onChange(State("(", 1), assist = false)
        assertEquals(State("(", 1), shown)
    }

    @Test
    fun aSelectionReplacedIsNotHelped() {
        val session = EditSession("abc", 0)
        session.onChange(State("abc", 0, 3))
        assertEquals(State("(", 1), session.onChange(State("(", 1)))
    }

    @Test
    fun aPickedTemplateJumpsFromStopToStop() {
        val session = EditSession("f", 1)
        val template = Snippets.parse("for $1 in $2:")
        session.pick(Suggestion("for", 14, template.text, emptyList(), cursorInInsert = template.stops.first(), stops = template.stops))
        assertEquals("for | in :", session.shown())
        session.type("i ")               // the space after the stop is already there: it jumps on
        assertEquals("for i in |:", session.shown())
        session.type("range(3)\n")       // Enter at the last stop: out of the line, indented
        assertEquals("for i in range(3):\n  |", session.shown())
    }

    @Test
    fun loadingAnotherDocumentEndsTheTemplate() {
        val session = EditSession("f", 1)
        val template = Snippets.parse("for $1 in $2:")
        session.pick(Suggestion("for", 14, template.text, emptyList(), cursorInInsert = template.stops.first(), stops = template.stops))
        session.load("x = 1", 5)
        assertEquals("x = 1|", session.shown())
        session.type(" ")
        assertEquals("x = 1 |", session.shown())
    }
}
