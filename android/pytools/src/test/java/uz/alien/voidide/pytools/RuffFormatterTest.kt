package uz.alien.voidide.pytools

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class RuffFormatterTest {

    private fun cursorAfter(old: String, new: String): String {
        val c = old.indexOf('|')
        val n = RuffFormatter.mapCursor(old.replace("|", ""), c, new)
        return new.substring(0, n) + "|" + new.substring(n)
    }

    @Test
    fun cursorStaysOnTheSameCode() {
        assertEquals("print(f(1, 2|))", cursorAfter("print( f(1,2|) )", "print(f(1, 2))"))
        assertEquals("def f(a, b):\n  return {\"x\": a|}", cursorAfter("def f( a,b ):\n    return {\"x\":a|}", "def f(a, b):\n  return {\"x\": a}"))
        assertEquals("|x = 1", cursorAfter("|x=1", "x = 1"))
        assertEquals("x = 1|\n", cursorAfter("x=1|", "x = 1\n"))
    }

    @Test
    fun readsTheLineOfAParseError() {
        val e = RuffFormatter.parseError("error: Failed to parse main.py:3:7: Expected a parameter or the end of the parameter list\n")
        assertEquals(3, e.line)
        assertEquals("Expected a parameter or the end of the parameter list", e.message)
        val other = RuffFormatter.parseError("error: something else")
        assertNull(other.line)
        assertEquals("something else", other.message)
    }
}
