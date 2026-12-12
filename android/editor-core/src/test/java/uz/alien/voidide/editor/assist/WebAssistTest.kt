package uz.alien.voidide.editor.assist

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import uz.alien.voidide.editor.assist.WebContext.Place
import uz.alien.voidide.editor.core.Language

class WebAssistTest {

    /** [before] with `|` as the cursor, [ch] typed: the result with `|` at its cursor, or null. */
    private fun type(language: Language, before: String, ch: Char): String? {
        val c = before.indexOf('|')
        val text = before.removeRange(c, c + 1)
        val r = if (ch == '\n') WebAssist.afterNewline(language, text, c) else WebAssist.onChar(language, text, c, ch)
        return r?.let { it.text.substring(0, it.cursor) + "|" + it.text.substring(it.cursor) }
    }

    private fun place(language: Language, s: String): WebContext {
        val c = s.indexOf('|')
        return WebContext.at(language, s.removeRange(c, c + 1), c)
    }

    @Test
    fun placesInHtml() {
        assertEquals(WebContext(Language.Html, Place.TagName(false), "di"), place(Language.Html, "<body>\n  <di|"))
        assertEquals(Place.TagName(true), place(Language.Html, "<p>x</|").place)
        assertEquals(WebContext(Language.Html, Place.Attribute("a"), "hr"), place(Language.Html, "<a hr|"))
        assertEquals(WebContext(Language.Html, Place.AttributeValue("input", "type"), "te"), place(Language.Html, "<input type=\"te|"))
        assertEquals(Place.Text, place(Language.Html, "<p>Hello |").place)
        assertEquals(Place.Quiet, place(Language.Html, "<!-- a |").place)
        // CSS and JavaScript inside the page
        assertEquals(WebContext(Language.Css, Place.Property, "co"), place(Language.Html, "<style>\n  h1 { co|"))
        assertEquals(WebContext(Language.Css, Place.Value("color"), "re"), place(Language.Html, "<p style=\"color: re|"))
        assertEquals(WebContext(Language.JavaScript, Place.Code("console"), "lo"), place(Language.Html, "<script>\n  console.lo|"))
    }

    @Test
    fun placesInCssAndJs() {
        assertEquals(Place.Selector, place(Language.Css, "bo|").place)
        assertEquals(WebContext(Language.Css, Place.Property, "background-co"), place(Language.Css, "a {\n  background-co|"))
        assertEquals(Place.Value("display"), place(Language.Css, "a { display: |").place)
        assertEquals(Place.Pseudo, place(Language.Css, "a:ho|").place)
        assertEquals(Place.AtRule, place(Language.Css, "@me|").place)
        assertEquals(Place.Quiet, place(Language.Css, "/* co|").place)
        assertEquals(Place.Code(null), place(Language.JavaScript, "let x = 1;\nx|").place)
        assertEquals(Place.Code(""), place(Language.JavaScript, "items[0].|").place)
        assertEquals(Place.Quiet, place(Language.JavaScript, "s = 'he|").place)
        assertEquals(Place.Quiet, place(Language.JavaScript, "// he|").place)
        assertEquals(Place.Quiet, place(Language.JavaScript, "s = `a\n b|").place)
    }

    @Test
    fun htmlClosesTags() {
        assertEquals("<p>|</p>", type(Language.Html, "<p|", '>'))
        assertEquals("<a href=\"/\">|</a>", type(Language.Html, "<a href=\"/\"|", '>'))
        assertNull(type(Language.Html, "<br|", '>'))           // void
        assertNull(type(Language.Html, "<img src=\"a.png\" /|", '>'))
        assertNull(type(Language.Html, "<p|</p>", '>'))         // already closed
        assertEquals("<ul>\n  <li>x</li>\n</ul>|", type(Language.Html, "<ul>\n  <li>x</li>\n<|", '/'))
        assertEquals("<ul><li>x</li></ul>|", type(Language.Html, "<ul><li>x</li><|", '/'))
        assertEquals("<div class=\"|\"", type(Language.Html, "<div class|", '='))
        assertEquals("<div id='|'", type(Language.Html, "<div id=|", '\''))
        assertNull(type(Language.Html, "<p>don|", '\''))         // text: no pairs
    }

    @Test
    fun cssAndJsPairs() {
        assertEquals("a {|}", type(Language.Css, "a |", '{'))
        assertEquals("a { color: rgb(|) }", type(Language.Css, "a { color: rgb| }", '('))
        assertEquals("let s = `|`", type(Language.JavaScript, "let s = |", '`'))
        assertEquals("f(x)|", type(Language.JavaScript, "f(x|)", ')'))    // steps over
        assertNull(type(Language.JavaScript, "// it|", '\''))
        assertNull(type(Language.Css, "/* a |", '('))
    }

    @Test
    fun enterIndents() {
        assertEquals("<div>\n  |\n</div>", type(Language.Html, "<div>|</div>", '\n'))
        assertEquals("<ul>\n  |", type(Language.Html, "<ul>|", '\n'))
        assertEquals("  <br>\n  |", type(Language.Html, "  <br>|", '\n'))
        assertEquals("a {\n  |\n}", type(Language.Css, "a {|}", '\n'))
        assertEquals("if (x) {\n  |\n}", type(Language.JavaScript, "if (x) {|}", '\n'))
        assertEquals("  x = 1;\n  |", type(Language.JavaScript, "  x = 1;|", '\n'))
        // A picked property's `;`: Enter finishes the line, typing `;` steps over it
        assertEquals("a {\n  color: red;\n  |\n}", type(Language.Css, "a {\n  color: red|;\n}", '\n'))
        assertEquals("a {\n  color: red;|\n}", type(Language.Css, "a {\n  color: red|;\n}", ';'))
    }

    @Test
    fun backspaceRemovesPairs() {
        assertEquals(WebAssist.onBackspace("a {}", 3)?.text, "a ")
        assertEquals(WebAssist.onBackspace("``", 1)?.text, "")
        assertEquals(WebAssist.onBackspace("a\n    b", 6)?.text, "a\n  b")
    }

    @Test
    fun openTagsSkipVoidAndClosed() {
        val page = "<html><body><br><ul><li>a</li><img src=x/><!-- <p> -->"
        assertEquals(listOf("html", "body", "ul"), WebAssist.openTags(page, page.length))
        assertTrue(WebAssist.openTags("<p>a</p>", 8).isEmpty())
    }
}
