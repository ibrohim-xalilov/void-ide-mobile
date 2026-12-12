package uz.alien.voidide.editor.assist

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import uz.alien.voidide.editor.core.Language

class WebCompletionsTest {

    /** The suggestions at `|` in [s]. */
    private fun at(language: Language, s: String): List<Suggestion> {
        val c = s.indexOf('|')
        return WebCompletions.complete(language, s.removeRange(c, c + 1), c)
    }

    private fun labels(language: Language, s: String) = at(language, s).map { it.label }

    /** [s] with the first suggestion named [label] picked: the text with `|` at the cursor. */
    private fun pick(language: Language, s: String, label: String): String {
        val c = s.indexOf('|')
        val text = s.removeRange(c, c + 1)
        val (out, cursor) = at(language, s).first { it.label == label }.applyTo(text, c)
        return out.substring(0, cursor) + "|" + out.substring(cursor)
    }

    @Test
    fun htmlTagsAttributesValues() {
        assertEquals(listOf("div", "dl", "dt", "dd", "details", "dialog"), labels(Language.Html, "<d|").take(6))
        assertEquals("<div|", pick(Language.Html, "<di|", "div"))
        assertEquals(listOf("p", "body"), labels(Language.Html, "<body><p>x</|"))
        assertEquals("<body><p>x</p>|", pick(Language.Html, "<body><p>x</|", "p"))
        assertEquals("href", labels(Language.Html, "<a h|").first())
        assertEquals("<a href=\"|\"", pick(Language.Html, "<a hr|", "href"))
        assertEquals("<input required|", pick(Language.Html, "<input req|", "required"))
        assertTrue("email" in labels(Language.Html, "<input type=\"|"))
        assertEquals(listOf("title", "card"), labels(Language.Html, "<style>.card { }</style><h1 class=\"title\"></h1><p class=\"|"))
        assertTrue(labels(Language.Html, "<p>some te|").isEmpty())
    }

    @Test
    fun cssPropertiesValues() {
        assertEquals("a {\n  background-color: |;", pick(Language.Css, "a {\n  background-co|", "background-color"))
        assertEquals(listOf("flex", "block", "none"), labels(Language.Css, "a { display: |").take(3))
        assertEquals("a { color: rgb(|)", pick(Language.Css, "a { color: rg|", "rgb"))
        assertTrue("red" in labels(Language.Css, "a { color: r|"))
        assertTrue("red" !in labels(Language.Css, "a { display: r|"))
        assertEquals(listOf("hover"), labels(Language.Css, "a:ho|"))
        assertEquals("li:nth-child(|)", pick(Language.Css, "li:nth|", "nth-child"))
        assertEquals("@media |", pick(Language.Css, "@me|", "media"))
        assertTrue(labels(Language.Css, "a {\n  |").isEmpty())   // no word yet: no list
    }

    @Test
    fun jsNamesMembersTemplates() {
        assertEquals("console.log(|)", pick(Language.JavaScript, "console.l|", "log"))
        assertEquals(listOf("random", "round"), labels(Language.JavaScript, "Math.r|").take(2))
        assertTrue("push" in labels(Language.JavaScript, "items.p|"))
        assertEquals("total", labels(Language.JavaScript, "let total = 0;\nfunction add(price) {\n  to|").first())
        assertTrue("price" in labels(Language.JavaScript, "function add(price) {\n  pr|"))
        assertEquals("  if (|) {\n    \n  }", pick(Language.JavaScript, "  i|", "if"))
        assertEquals("x = if|", pick(Language.JavaScript, "x = i|", "if"))   // no template inside an expression
        assertTrue(labels(Language.JavaScript, "// co|").isEmpty())
    }
}
