package uz.alien.voidide.editor.assist

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * Filling in a template the way a learner types on a phone. A small editor
 * model: the snippet session first, then the ordinary typing help, as in the
 * app's view model.
 */
class SnippetsTest {

    private class Editor(var text: String, var cursor: Int, var session: Snippets.Session?) {
        fun type(chars: String) = chars.forEach(::key)

        fun key(ch: Char) {
            val jump = session?.let { Snippets.onKey(it, text, cursor, ch) }
            if (jump != null) {
                text = jump.first.text; cursor = jump.first.cursor; session = jump.second
                return
            }
            val typed = text.substring(0, cursor) + ch + text.substring(cursor)
            val r = EditorAssist.onInput(text, cursor, typed, cursor + 1)
            val (newText, newCursor) = r?.let { it.text to it.cursor } ?: (typed to cursor + 1)
            session = session?.let { Snippets.shift(it, text, newText) }
            text = newText; cursor = newCursor
        }

        override fun toString() = text.substring(0, cursor) + "|" + text.substring(cursor)
    }

    /** Inserts template [t] at the end of [before], like picking it from the bar. */
    private fun pick(before: String, t: String): Editor {
        val template = Snippets.parse(t)
        val start = before.length
        return Editor(before + template.text, start + template.stops.first(), Snippets.start(template, start))
    }

    @Test
    fun parsesStops() {
        val t = Snippets.parse("for $1 in $2:")
        assertEquals("for  in :", t.text)
        assertEquals(listOf(4, 8), t.stops)
        assertEquals("… in …:", t.hint("for"))
    }

    @Test
    fun forLoopWithoutTouchingIn() {
        val e = pick("", "for $1 in $2:")
        e.type("i ")                       // the space jumps over " in "
        assertEquals("for i in |:", e.toString())
        e.type("range(3")                  // "(" is closed for us
        assertEquals("for i in range(3|):", e.toString())
        e.type(")")                         // steps over the ")"
        e.type("\n")                        // finishes the line, indents the body
        assertEquals("for i in range(3):\n  |", e.toString())
        assertNull(e.session)
    }

    @Test
    fun enterAlsoJumps() {
        val e = pick("", "for $1 in $2:")
        e.type("x\n")
        assertEquals("for x in |:", e.toString())
        e.type("xs\n")
        assertEquals("for x in xs:\n  |", e.toString())
    }

    @Test
    fun defNameThenParameters() {
        val e = pick("", "def $1($2):")
        e.type("greet(")                   // "(" jumps inside the parentheses
        assertEquals("def greet(|):", e.toString())
        e.type("name\n")
        assertEquals("def greet(name):\n  |", e.toString())
    }

    @Test
    fun typingTheColonAtTheEndDoesNotDoubleIt() {
        val e = pick("", "for $1 in $2:")
        e.type("i xs:")
        assertEquals("for i in xs:|", e.toString())
        assertNull(e.session)
    }

    @Test
    fun fromImportLeavesTheCursorWhereNamesGo() {
        val e = pick("", "from $1 import $2")
        e.type("math ")
        assertEquals("from math import |", e.toString())
    }

    @Test
    fun spacesInsideAStopAreTypedWhenTheyAreNotTheBoundary() {
        // In the last stop there is nothing to jump to: spaces are just spaces.
        val e = pick("", "if $1:")
        assertNull(e.session)               // one stop: no session at all
        val f = pick("", "for $1 in $2:")
        f.type("i a + b")
        assertEquals("for i in a + b|:", f.toString())
    }

    @Test
    fun indentedTemplatesKeepTheirIndent() {
        val e = pick("def f():\n  ", "for $1 in $2:")
        e.type("i xs\n")
        assertEquals("def f():\n  for i in xs:\n    |", e.toString())
    }

    @Test
    fun editingElsewhereEndsTheSession() {
        val template = Snippets.parse("for $1 in $2:")
        val s = Snippets.start(template, 10)
        assertNotNull(s)
        assertNull(Snippets.shift(s!!, "x".repeat(10) + template.text, "y" + "x".repeat(10) + template.text))
        assertEquals(false, Snippets.contains(s, 3))
    }
}
