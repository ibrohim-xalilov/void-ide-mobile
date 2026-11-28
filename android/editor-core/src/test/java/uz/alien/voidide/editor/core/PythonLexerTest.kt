package uz.alien.voidide.editor.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import uz.alien.voidide.editor.core.PythonLexer.Kind
import uz.alien.voidide.editor.core.PythonLexer.State

class PythonLexerTest {

    /** "Kind:text" for every token, spaces skipped. */
    private fun lex(line: String, state: State = State.Normal) =
        PythonLexer.lex(line, state).tokens.map { "${it.kind}:${line.substring(it.start, it.end)}" }

    @Test
    fun statementsNamesAndCalls() {
        assertEquals(
            listOf("Keyword:def", "FunctionDef:hello", "Punctuation:(", "Name:name", "Operator:=", "Str:\"world\"", "Punctuation:)", "Operator::"),
            lex("def hello(name=\"world\"):"),
        )
        assertEquals(
            listOf("Builtin:print", "Punctuation:(", "Name:x", "Punctuation:.", "Call:upper", "Punctuation:(", "Punctuation:)", "Punctuation:)"),
            lex("print(x.upper())"),
        )
        assertEquals(listOf("Keyword:class", "ClassDef:Robot", "Punctuation:(", "Name:Base", "Punctuation:)", "Operator::"), lex("class Robot(Base):"))
        assertEquals(listOf("Call:greet", "Punctuation:(", "SelfName:self", "Punctuation:)"), lex("greet(self)"))
        assertEquals(listOf("Constant:True", "Keyword:and", "Keyword:not", "Constant:None"), lex("True and not None"))
    }

    @Test
    fun numbersCommentsDecorators() {
        assertEquals(listOf("Name:x", "Operator:=", "Number:1_000", "Operator:+", "Number:0x1F", "Operator:*", "Number:2.5e-3", "Operator:-", "Number:3j"),
            lex("x = 1_000 + 0x1F * 2.5e-3 - 3j"))
        assertEquals(listOf("Name:x", "Operator:=", "Number:1", "Comment:# note: \"it\" is no string"), lex("x = 1  # note: \"it\" is no string"))
        assertEquals(listOf("Decorator:@app.get", "Punctuation:(", "Str:\"/\"", "Punctuation:)"), lex("@app.get(\"/\")"))
        assertEquals(listOf("Name:a", "Operator:@", "Name:b"), lex("a @ b"))   // matrix product, not a decorator
    }

    @Test
    fun stringsWithPrefixesAndEscapes() {
        assertEquals(listOf("Str:'a", "StrEscape:\\n", "Str:b'"), lex("'a\\nb'"))
        assertEquals(listOf("Str:r'a\\nb'"), lex("r'a\\nb'"))                 // raw: no escapes
        assertEquals(listOf("Str:b\"x\""), lex("b\"x\""))
        assertEquals(listOf("Name:rb", "Operator:="), lex("rb ="))           // a name, not a prefix
        assertEquals(listOf("Str:\"don't\""), lex("\"don't\""))
    }

    @Test
    fun fStringExpressionsAreCode() {
        assertEquals(
            listOf("Str:f\"Hello, ", "Punctuation:{", "Name:name", "Punctuation:.", "Call:title", "Punctuation:(", "Punctuation:)", "Punctuation:}", "Str:!\""),
            lex("f\"Hello, {name.title()}!\""),
        )
        assertEquals(listOf("Str:f\"{{literal}}\""), lex("f\"{{literal}}\""))
        // Python 3.12: the same quote inside the expression does not end the f-string.
        val nested = lex("f\"{d[\"k\"]} ok\"")
        assertEquals("Str: ok\"", nested.last())
        assertTrue(nested.toString(), "Str:\"k\"" in nested)
    }

    @Test
    fun tripleQuotedStringsSpanLines() {
        val first = PythonLexer.lex("s = \"\"\"first")
        assertEquals(State.InString("\"\"\"", raw = false, format = false), first.end)
        val middle = PythonLexer.lex("def here, not code", first.end)
        assertEquals(listOf(PythonLexer.Token(0, 18, Kind.Str)), middle.tokens)
        assertEquals(first.end, middle.end)
        val last = PythonLexer.lex("ended\"\"\" + x", middle.end)
        assertEquals(State.Normal, last.end)
        assertEquals(listOf("Str:ended\"\"\"", "Operator:+", "Name:x"), lex("ended\"\"\" + x", middle.end))
    }

    @Test
    fun anUnclosedSingleQuoteEndsWithTheLine() {
        assertEquals(State.Normal, PythonLexer.lex("print(\"yopilmagan").end)
        // ...unless the line ends with a backslash: then the string continues.
        assertEquals(State.InString("\"", raw = false, format = false), PythonLexer.lex("s = \"davom \\").end)
    }

    @Test
    fun softKeywordsOnlyAsStatements() {
        assertEquals("Keyword:match", lex("match buyruq:").first())
        assertEquals("Keyword:case", lex("  case [x, y]:").first())
        assertEquals("Name:match", lex("match = 1").first())
        assertEquals("Call:match", lex("match(x)").first())
        assertEquals("Keyword:type", lex("type Num = int").first())
        assertEquals("Builtin:type", lex("type(x)").first())
    }

    @Test
    fun cacheRelexesOnlyWhatChanged() {
        val cache = HighlightCache()
        val lines = (1..100).map { "x$it = $it" }.toMutableList()
        assertEquals(100, cache.update(lines))
        lines[50] = "x51 = 'o''zgardi'"
        assertEquals(1, cache.update(lines))
        // Opening a triple quote turns the rest into a string: everything below is lexed again.
        lines[10] = "s = \"\"\""
        assertEquals(90, cache.update(lines))
        assertEquals(Kind.Str, cache.tokens(99).single().kind)
        // Closing it again.
        lines[20] = "\"\"\""
        cache.update(lines)
        assertEquals(Kind.Name, cache.tokens(99).first().kind)
        // Inserting a line in the middle reuses the lines below.
        lines.add(60, "fresh = 1")
        assertEquals(1, cache.update(lines))
        assertEquals(101, cache.lineCount)
    }
}
