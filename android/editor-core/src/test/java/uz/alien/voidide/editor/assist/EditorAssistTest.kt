package uz.alien.voidide.editor.assist

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Each case: text with "|" as the cursor, a key, and the expected text with "|". */
class EditorAssistTest {

    private fun split(s: String): Pair<String, Int> = s.replace("|", "") to s.indexOf('|')

    /** Types [key] at the cursor like a keyboard would, then lets EditorAssist help. */
    private fun type(before: String, key: Char): String {
        val (text, c) = split(before)
        val typed = text.substring(0, c) + key + text.substring(c)
        val r = EditorAssist.onInput(text, c, typed, c + 1)
        return if (r == null) typed.substring(0, c + 1) + "|" + typed.substring(c + 1)
        else r.text.substring(0, r.cursor) + "|" + r.text.substring(r.cursor)
    }

    private fun backspace(before: String): String {
        val (text, c) = split(before)
        val deleted = text.removeRange(c - 1, c)
        val r = EditorAssist.onInput(text, c, deleted, c - 1)
        return if (r == null) deleted.substring(0, c - 1) + "|" + deleted.substring(c - 1)
        else r.text.substring(0, r.cursor) + "|" + r.text.substring(r.cursor)
    }

    // --- Enter ----------------------------------------------------------------

    @Test
    fun enterIndentsTwoSpacesAfterAColon() {
        assertEquals("if x > 0:\n  |", type("if x > 0:|", '\n'))
        assertEquals("def f():\n  if a:\n    |", type("def f():\n  if a:|", '\n'))
    }

    @Test
    fun enterKeepsTheIndentOfTheLineAbove() {
        assertEquals("for i in r:\n  print(i)\n  |", type("for i in r:\n  print(i)|", '\n'))
        // A file written with 4 spaces keeps its 4 (no mixing inside a block).
        assertEquals("if a:\n    x = 1\n    |", type("if a:\n    x = 1|", '\n'))
    }

    @Test
    fun enterAfterReturnGoesOneLevelOut() {
        assertEquals("def f():\n  return 1\n|", type("def f():\n  return 1|", '\n'))
        assertEquals("while a:\n  if b:\n    break\n  |", type("while a:\n  if b:\n    break|", '\n'))
    }

    @Test
    fun enterFinishesTheLineOfATemplate() {
        assertEquals("if x > 0:\n  |", type("if x > 0|:", '\n'))
        assertEquals("  while ok:\n    |", type("  while ok|:", '\n'))
    }

    @Test
    fun enterBetweenBracketsOpensThem() {
        assertEquals("xs = [\n  |\n]", type("xs = [|]", '\n'))
        assertEquals("  f(\n    |\n  )", type("  f(|)", '\n'))
    }

    // --- Smart Enter: only closers left on the line --------------------------

    @Test
    fun enterAfterTheLastArgumentFinishesTheLine() {
        assertEquals("print(\"that's typed\")\n|", type("print(\"that's typed|\")", '\n'))
        assertEquals("foo(a, b)\n|", type("foo(a, b|)", '\n'))
        assertEquals("xs = [[1, 2]]\n|", type("xs = [[1, 2|]]", '\n'))
    }

    @Test
    fun smartEnterIndentsAfterAColon() {
        assertEquals("if ok(x):\n  |", type("if ok(x|):", '\n'))
        assertEquals("  for k in sorted(d):\n    |", type("  for k in sorted(d|):", '\n'))
    }

    @Test
    fun smartEnterIsOffInTripleQuotesAndAfterAComma() {
        assertEquals("s = \"\"\"bir\n|\"\"\"", type("s = \"\"\"bir|\"\"\"", '\n'))
        assertEquals("foo(a,\n  |)", type("foo(a,|)", '\n'))
    }

    // --- Expanding arguments: Enter right after the opener --------------------

    @Test
    fun argumentsGoOnePerLine() {
        assertEquals("foo(\n  |a,\n  b\n)", type("foo(|a, b)", '\n'))
        assertEquals("print(\n  |\"hello\"\n)", type("print(|\"hello\")", '\n'))
    }

    @Test
    fun nestedBracketsAndStringsAreNotSplit() {
        assertEquals(
            "foo(\n  |a,\n  g(b, c),\n  [1, 2],\n  \"x, y\"\n)",
            type("foo(|a, g(b, c), [1, 2], \"x, y\")", '\n'),
        )
    }

    @Test
    fun expandingInsideIndentedStatementsKeepsWhatFollows() {
        assertEquals(
            "def f():\n  for i in r:\n    if check(\n      |a,\n      b\n    ):",
            type("def f():\n  for i in r:\n    if check(|a, b):", '\n'),
        )
        assertEquals("x = outer(inner(\n  |1,\n  2\n), 3)", type("x = outer(inner(|1, 2), 3)", '\n'))
    }

    @Test
    fun expandingKeepsATrailingCommaAndWorksForDicts() {
        assertEquals("xs = [\n  |1,\n  2,\n]", type("xs = [|1, 2,]", '\n'))
        assertEquals("d = {\n  |\"a\": 1,\n  \"b\": 2\n}", type("d = {|\"a\": 1, \"b\": 2}", '\n'))
    }

    @Test
    fun aCommentAfterTheCloserStaysAfterIt() {
        assertEquals("foo(\n  |a,\n  b\n)  # note", type("foo(|a, b)  # note", '\n'))
    }

    @Test
    fun noExpansionWhenItIsNotSafe() {
        // A comment inside the brackets, or a bracket that closes on a later line: plain break.
        assertEquals("foo(\n  |a, b  # note", type("foo(|a, b  # note", '\n'))
        assertEquals("foo(\n  |a,\n  b)", type("foo(|a,\n  b)", '\n'))
    }

    @Test
    fun breakingAfterACommaIndentsTheContinuation() {
        assertEquals("foo(a,\n  |b)", type("foo(a, |b)", '\n'))
    }

    @Test
    fun enterOnPlainLines() {
        assertEquals("x = 1\n|", type("x = 1|", '\n'))
        assertEquals("# note:\n|", type("# note:|", '\n'))
    }

    // --- Brackets and quotes ------------------------------------------------

    @Test
    fun openersGetTheirCloser() {
        assertEquals("print(|)", type("print|", '('))
        assertEquals("xs = [|]", type("xs = |", '['))
        assertEquals("d = {|}", type("d = |", '{'))
        assertEquals("f(a, [|])", type("f(a, |)", '['))
    }

    @Test
    fun noCloserBeforeAName() {
        assertEquals("(|x", type("|x", '('))
    }

    @Test
    fun typingAnExistingCloserStepsOverIt() {
        assertEquals("print(x)|", type("print(x|)", ')'))
        assertEquals("xs = [1]|", type("xs = [1|]", ']'))
        assertEquals("s = \"abc\"|", type("s = \"abc|\"", '"'))
    }

    @Test
    fun quotesArePaired() {
        assertEquals("s = \"|\"", type("s = |", '"'))
        assertEquals("s = '|'", type("s = |", '\''))
        assertEquals("print(f\"|\")", type("print(f|)", '"'))   // f-string prefix
    }

    @Test
    fun noPairingAfterANameOrInsideAString() {
        assertEquals("it'|", type("it|", '\''))
        assertEquals("s = \"it'|\"", type("s = \"it|\"", '\''))
        assertEquals("# it'|", type("# it|", '\''))
    }

    @Test
    fun thirdQuoteMakesATripleQuotedString() {
        // " -> "|"  ->  ""|  ->  """|"""
        var t = type("doc = |", '"')
        t = type(t, '"')
        assertEquals("doc = \"\"|", t)
        assertEquals("doc = \"\"\"|\"\"\"", type(t, '"'))
        assertEquals("'''|'''", type(type(type("|", '\''), '\''), '\''))
    }

    // --- Backspace ------------------------------------------------------------

    @Test
    fun backspaceRemovesAnEmptyPair() {
        assertEquals("print|", backspace("print(|)"))
        assertEquals("s = |", backspace("s = \"|\""))
        assertEquals("[|1]", backspace("[(|1]"))   // not an empty pair: one character
    }

    @Test
    fun backspaceInIndentationRemovesOneLevel() {
        assertEquals("if a:\n  |", backspace("if a:\n    |"))
        assertEquals("if a:\n|", backspace("if a:\n  |"))
        assertEquals("x = 1 |", backspace("x = 1  |"))   // not indentation: one space
    }

    @Test
    fun otherEditsAreLeftToTheKeyboard() {
        assertNull(EditorAssist.onInput("ab", 1, "a\n\nb", 3))   // pasted text
        assertNull(EditorAssist.onInput("ab", 1, "aXb", 2))      // plain letter
    }
}
