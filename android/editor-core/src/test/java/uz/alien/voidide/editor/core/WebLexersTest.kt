package uz.alien.voidide.editor.core

import org.junit.Assert.assertEquals
import org.junit.Test

class WebLexersTest {

    /** "Kind:text" for every token of [line]. */
    private fun <S> LineLexer<S>.kinds(line: String, state: S = initial) =
        lex(line, state).tokens.map { "${it.kind}:${line.substring(it.start, it.end)}" }

    /** The tokens of [lines] lexed one after another, each line starting where the last ended. */
    private fun <S> LineLexer<S>.kindsOf(vararg lines: String): List<List<String>> {
        var state = initial
        return lines.map { line ->
            val lexed = lex(line, state)
            state = lexed.end
            lexed.tokens.map { "${it.kind}:${line.substring(it.start, it.end)}" }
        }
    }

    // --- HTML ----------------------------------------------------------------------

    @Test
    fun htmlTagsAttributesEntities() {
        assertEquals(
            listOf("Punctuation:<", "Keyword:a", "Builtin:href", "Operator:=", "Str:\"/home\"", "Builtin:hidden", "Punctuation:>",
                "StrEscape:&amp;", "Punctuation:</", "Keyword:a", "Punctuation:>"),
            HtmlLexer.kinds("<a href=\"/home\" hidden>Home &amp; away</a>"),
        )
        assertEquals(listOf("Punctuation:<", "Keyword:!DOCTYPE", "Builtin:html", "Punctuation:>"), HtmlLexer.kinds("<!DOCTYPE html>"))
        assertEquals(listOf("Punctuation:<", "Keyword:img", "Builtin:src", "Operator:=", "Str:cat.png", "Punctuation:/>"),
            HtmlLexer.kinds("<img src=cat.png/>"))
        assertEquals(emptyList<String>(), HtmlLexer.kinds("1 < 2 & 3"))   // not a tag, not an entity
    }

    @Test
    fun htmlStateGoesOverLines() {
        val lines = HtmlLexer.kindsOf(
            "<!-- a note",
            "still a note -->",
            "<input type=\"text\"",
            "       value='Ali'>",
        )
        assertEquals(listOf("Comment:<!-- a note"), lines[0])
        assertEquals(listOf("Comment:still a note -->"), lines[1])
        assertEquals(listOf("Builtin:value", "Operator:=", "Str:'Ali'", "Punctuation:>"), lines[3])
        assertEquals(HtmlLexer.State.Text, HtmlLexer.lex("       value='Ali'>", HtmlLexer.State.InTag("input", false)).end)
    }

    @Test
    fun htmlEmbedsCssAndJs() {
        val lines = HtmlLexer.kindsOf(
            "<style>",
            "  h1 { color: red; }",
            "</style>",
            "<script>",
            "  let x = 1; /* a",
            "  b */ alert(x)</script>",
            "<p>x</p>",
        )
        assertEquals(listOf("Keyword:h1", "Punctuation:{", "Builtin:color", "Operator::", "Name:red", "Punctuation:;", "Punctuation:}"), lines[1])
        assertEquals(listOf("Punctuation:</", "Keyword:style", "Punctuation:>"), lines[2])
        assertEquals(listOf("Keyword:let", "Name:x", "Operator:=", "Number:1", "Punctuation:;", "Comment:/* a"), lines[4])
        assertEquals(listOf("Comment:  b */", "Builtin:alert", "Punctuation:(", "Name:x", "Punctuation:)", "Punctuation:</", "Keyword:script", "Punctuation:>"), lines[5])
        assertEquals(listOf("Punctuation:<", "Keyword:p", "Punctuation:>", "Punctuation:</", "Keyword:p", "Punctuation:>"), lines[6])
    }

    @Test
    fun htmlStyleAndEventAttributesAreCode() {
        assertEquals(
            listOf("Punctuation:<", "Keyword:p", "Builtin:style", "Operator:=", "Str:\"", "Builtin:color", "Operator::", "Name:red",
                "Str:\"", "Builtin:onclick", "Operator:=", "Str:\"", "Call:go", "Punctuation:(", "Number:1", "Punctuation:)", "Str:\"", "Punctuation:>"),
            HtmlLexer.kinds("<p style=\"color: red\" onclick=\"go(1)\">"),
        )
    }

    // --- CSS -----------------------------------------------------------------------

    @Test
    fun cssSelectorsPropertiesValues() {
        assertEquals(
            listOf("Keyword:nav", "ClassDef:.menu", "Operator:>", "Keyword:a", "Decorator::hover", "Punctuation:,", "ClassDef:#top", "Punctuation:{"),
            CssLexer.kinds("nav .menu > a:hover, #top {"),
        )
        assertEquals(
            listOf("Builtin:margin", "Operator::", "Number:0", "Number:-1.5rem", "Number:50%", "Constant:!important", "Punctuation:;"),
            CssLexer.kinds("  margin: 0 -1.5rem 50% !important;", CssLexer.DECLARATIONS),
        )
        assertEquals(
            listOf("Builtin:background", "Operator::", "Number:#fff", "Call:url", "Punctuation:(", "Str:img/bg.png", "Punctuation:)",
                "Call:rgb", "Punctuation:(", "Number:0", "Punctuation:,", "Number:0", "Punctuation:,", "Number:0", "Punctuation:)", "Punctuation:;"),
            CssLexer.kinds("background: #fff url(img/bg.png) rgb(0, 0, 0);", CssLexer.DECLARATIONS),
        )
        assertEquals(listOf("Builtin:font-family", "Operator::", "Str:\"Inter\"", "Punctuation:,", "Name:sans-serif"),
            CssLexer.kinds("font-family: \"Inter\", sans-serif", CssLexer.DECLARATIONS))
        assertEquals(listOf("Builtin:--gap", "Operator::", "Number:8px", "Punctuation:;"), CssLexer.kinds("--gap: 8px;", CssLexer.DECLARATIONS))
    }

    @Test
    fun cssAtRulesNestingAndComments() {
        val lines = CssLexer.kindsOf(
            "@media (max-width: 600px) {",
            "  a:hover { color: blue }",
            "  /* note",
            "  */ p {",
            "    padding:",
            "      4px;",
            "  }",
            "}",
            "h1 {}",
        )
        assertEquals(listOf("Decorator:@media", "Punctuation:(", "Builtin:max-width", "Operator::", "Number:600px", "Punctuation:)", "Punctuation:{"), lines[0])
        assertEquals(listOf("Keyword:a", "Decorator::hover", "Punctuation:{", "Builtin:color", "Operator::", "Name:blue", "Punctuation:}"), lines[1])
        assertEquals(listOf("Comment:/* note"), lines[2])
        assertEquals(listOf("Comment:  */", "Keyword:p", "Punctuation:{"), lines[3])
        assertEquals(listOf("Number:4px", "Punctuation:;"), lines[5])
        assertEquals(listOf("Keyword:h1", "Punctuation:{", "Punctuation:}"), lines[8])
    }

    // --- JavaScript ----------------------------------------------------------------

    @Test
    fun jsStatementsNamesCalls() {
        assertEquals(
            listOf("Keyword:function", "FunctionDef:greet", "Punctuation:(", "Name:name", "Punctuation:)", "Punctuation:{"),
            JsLexer.kinds("function greet(name) {"),
        )
        assertEquals(
            listOf("Builtin:console", "Punctuation:.", "Call:log", "Punctuation:(", "SelfName:this", "Punctuation:.", "Name:x", "Operator:??",
                "Constant:null", "Punctuation:)"),
            JsLexer.kinds("console.log(this.x ?? null)"),
        )
        assertEquals(listOf("Keyword:class", "ClassDef:Cat", "Keyword:extends", "ClassDef:Animal", "Punctuation:{"), JsLexer.kinds("class Cat extends Animal {"))
        assertEquals(listOf("Keyword:const", "Name:n", "Operator:=", "Number:0xFF", "Operator:+", "Number:1e3", "Operator:+", "Number:10n"),
            JsLexer.kinds("const n = 0xFF + 1e3 + 10n"))
    }

    @Test
    fun jsStringsTemplatesRegexes() {
        assertEquals(listOf("Name:s", "Operator:=", "Str:'a", "StrEscape:\\n", "Str:'", "Comment:// end"), JsLexer.kinds("s = 'a\\n' // end"))
        assertEquals(
            listOf("Str:`Hi ", "StrEscape:\${", "Name:user", "Punctuation:.", "Name:name", "StrEscape:}", "Str:!`"),
            JsLexer.kinds("`Hi \${user.name}!`"),
        )
        assertEquals(listOf("Name:ok", "Operator:=", "Str:/[a/]+\\d/gi", "Punctuation:.", "Call:test", "Punctuation:(", "Name:s", "Punctuation:)"),
            JsLexer.kinds("ok = /[a/]+\\d/gi.test(s)"))
        assertEquals(listOf("Name:half", "Operator:=", "Name:a", "Operator:/", "Number:2", "Operator:/", "Name:b"), JsLexer.kinds("half = a / 2 / b"))
        val lines = JsLexer.kindsOf("const html = `", "  <p>\${x}</p>", "`;")
        assertEquals(listOf("Keyword:const", "Name:html", "Operator:=", "Str:`"), lines[0])
        assertEquals(listOf("Str:  <p>", "StrEscape:\${", "Name:x", "StrEscape:}", "Str:</p>"), lines[1])
        assertEquals(listOf("Str:`", "Punctuation:;"), lines[2])
    }

    @Test
    fun languageFromPath() {
        assertEquals(Language.Html, Language.of("site/index.HTML"))
        assertEquals(Language.Css, Language.of("style.css"))
        assertEquals(Language.JavaScript, Language.of("app.js"))
        assertEquals(Language.Python, Language.of("main.py"))
        assertEquals(Language.Plain, Language.of(".env"))
        assertEquals(Language.Plain, Language.of("folder.py/notes"))
    }
}
