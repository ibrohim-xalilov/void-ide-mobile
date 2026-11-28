package uz.alien.voidide.editor.assist

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TextDiffTest {

    private fun apply(old: String, c: TextDiff.Change) = old.substring(0, c.start) + c.text + old.substring(c.end)

    private fun check(old: String, new: String, expected: TextDiff.Change) {
        val c = TextDiff.between(old, new)!!
        assertEquals(expected, c)
        assertEquals(new, apply(old, c))
    }

    @Test
    fun insertDeleteReplace() {
        check("print(", "print()", TextDiff.Change(6, 6, ")"))
        check("print()", "print(", TextDiff.Change(6, 7, ""))
        check("x = 1\ny = 2", "x = 1\ny = 3", TextDiff.Change(10, 11, "3"))
        assertNull(TextDiff.between("same", "same"))
    }

    @Test
    fun repeatedCharactersKeepTheEarliestPossibleChange() {
        // "((" -> "(((": common prefix wins, insert at the end of the run.
        check("((", "(((", TextDiff.Change(2, 2, "("))
        check("", "abc", TextDiff.Change(0, 0, "abc"))
        check("abc", "", TextDiff.Change(0, 3, ""))
    }

    @Test
    fun emojiIsNotSplit() {
        val a = "x = \"😀\""   // 😀
        val b = "x = \"😁\""   // 😁: same high surrogate
        val c = TextDiff.between(a, b)!!
        assertEquals(5, c.start)
        assertEquals(b, apply(a, c))
    }

    @Test
    fun reformattedFile() {
        val old = "def f( a,b ):\n    return a+b\n"
        val new = "def f(a, b):\n  return a + b\n"
        assertEquals(new, apply(old, TextDiff.between(old, new)!!))
    }
}
