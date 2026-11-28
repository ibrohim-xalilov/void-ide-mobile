package uz.alien.voidide.editor.assist

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CompletionContextTest {

    private fun ctx(text: String) = CompletionContext.analyze(text, text.length)

    @Test
    fun whenToAsk() {
        assertTrue(ctx("pri").wantsSuggestions)
        assertTrue(ctx("os.").wantsSuggestions)
        assertTrue(ctx("print(").wantsSuggestions)          // keyword arguments
        assertTrue(ctx("print(1, ").wantsSuggestions)
        assertTrue(ctx("import ").wantsSuggestions)          // module names
        assertFalse(ctx("x = 1 ").wantsSuggestions)
        assertFalse(ctx("if x ").wantsSuggestions)           // a finished word: wait for the next
        assertFalse(ctx("").wantsSuggestions)
    }

    @Test
    fun stringsAndCommentsAreQuiet() {
        assertFalse(ctx("print('sal").wantsSuggestions)
        assertFalse(ctx("x = \"a b").wantsSuggestions)
        assertFalse(ctx("# note pri").wantsSuggestions)
        assertFalse(ctx("s = \"\"\"birinchi\nikkinchi pri").wantsSuggestions)
        assertTrue(ctx("s = 'hello'\npri").wantsSuggestions)          // closed string
        assertTrue(ctx("x = 1  # note\npri").wantsSuggestions)        // comment ended
        assertTrue(ctx("s = 'it\\'s'\npri").wantsSuggestions)        // escaped quote
    }

    @Test
    fun positionFlags() {
        assertTrue(ctx("x = 1\n    i").lineStart)
        assertFalse(ctx("x = i").lineStart)
        assertTrue(ctx("obj.na").afterDot)
        assertTrue(ctx("print(1, e").inCall)
        assertFalse(ctx("print(1)\ne").inCall)
        assertTrue(ctx("xs = [len(a),\n      e").inCall.not())   // inside [ ], not ( )
        assertTrue(ctx("from os import pa").importPosition)
        assertTrue(ctx("import o").importPosition)
        assertFalse(ctx("x = o").importPosition)
    }

    @Test
    fun namesDefinedInTheFile() {
        val code = """
            import os, sys
            import numpy as np
            from math import pi, sqrt as root
            count = 5
            a, b = 1, 2
            total += 1
            def compute(x, y: int = 0, *rest, **kw):
                pass
            class Robot:
                pass
            for i, value in enumerate([]):
                pass
            with open('f') as file:
                pass
            typing_now
        """.trimIndent()
        val names = CompletionContext.analyze(code, code.length).localNames
        for (n in listOf("os", "np", "pi", "root", "count", "a", "b", "total", "compute", "x", "y", "rest", "kw",
                "Robot", "i", "value", "file")) {
            assertTrue("$n in $names", n in names)
        }
        assertFalse("the word being typed is not a definition", "typing_now" in names)
        assertFalse("keywords are not names", "pass" in names)
    }

    @Test
    fun prefix() {
        assertEquals("pa", ctx("import os\nos.pa").prefix)
        assertEquals("", ctx("os.").prefix)
    }
}
