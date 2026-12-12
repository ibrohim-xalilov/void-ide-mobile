package uz.alien.voidide.editor.assist

import uz.alien.voidide.editor.core.CssLexer
import uz.alien.voidide.editor.core.HtmlLexer
import uz.alien.voidide.editor.core.JsLexer
import uz.alien.voidide.editor.core.Language
import uz.alien.voidide.editor.core.LineLexer
import uz.alien.voidide.editor.core.Token
import uz.alien.voidide.editor.core.TokenKind

/**
 * Where the cursor is in an HTML, CSS or JavaScript file, as typing help and completions care:
 * the language right there (an HTML file has CSS in `<style>` and `style="..."`, JavaScript in
 * `<script>`), and the place in it. Found with the lexers, so it agrees with the colours.
 * Plain Kotlin, unit-tested on the JVM.
 */
data class WebContext(
    /** The language at the cursor (CSS inside an HTML file's `<style>`...). */
    val language: Language,
    val place: Place,
    /** The word being typed, just before the cursor: `di` in `<di|`, `background-co` in CSS. */
    val prefix: String,
) {
    sealed interface Place {
        /** Inside a string or a comment: no help. */
        data object Quiet : Place

        /** HTML: between tags (text). */
        data object Text : Place
        /** HTML: a tag's name after `<` ([closing]: after `</`). */
        data class TagName(val closing: Boolean) : Place
        /** HTML: inside the tag [tag], where an attribute goes. */
        data class Attribute(val tag: String) : Place
        /** HTML: inside the quoted value of [attribute] of [tag]. */
        data class AttributeValue(val tag: String, val attribute: String) : Place

        /** CSS: a selector (outside braces, or a nested rule's). */
        data object Selector : Place
        /** CSS: `:hover`, `::before` in a selector. */
        data object Pseudo : Place
        /** CSS: `@media` and the like. */
        data object AtRule : Place
        /** CSS: a property's name in a block. */
        data object Property : Place
        /** CSS: the value of [property] (after its colon). */
        data class Value(val property: String) : Place

        /** JavaScript: code; [receiver] is the name before the dot (`console` in `console.lo|`), "" for another expression, null without a dot. */
        data class Code(val receiver: String?) : Place
    }

    companion object {
        val WEB = setOf(Language.Html, Language.Css, Language.JavaScript)

        fun at(language: Language, text: String, cursor: Int): WebContext {
            val c = cursor.coerceIn(0, text.length)
            val lineStart = text.lastIndexOf('\n', c - 1) + 1
            val before = text.substring(lineStart, c)
            val lines = text.substring(0, lineStart).split('\n').dropLast(1)
            return when (language) {
                Language.Html -> html(stateAt(HtmlLexer, lines), before, text, c)
                Language.Css -> css(stateAt(CssLexer, lines), before)
                Language.JavaScript -> js(stateAt(JsLexer, lines), before)
                else -> WebContext(language, Place.Quiet, "")
            }
        }

        /** The state the line after [lines] starts in. */
        private fun <S> stateAt(lexer: LineLexer<S>, lines: List<String>): S {
            var state = lexer.initial
            for (line in lines) state = lexer.lex(line, state).end
            return state
        }

        private fun html(start: HtmlLexer.State, before: String, text: String, cursor: Int): WebContext {
            val lexed = HtmlLexer.lex(before, start)
            return when (val s = lexed.end) {
                HtmlLexer.State.InComment -> WebContext(Language.Html, Place.Quiet, "")
                is HtmlLexer.State.InStyle -> cssAfter(s.css, before.substring(embeddedStart(before, "style")))
                is HtmlLexer.State.InScript -> jsAfter(s.js, before.substring(embeddedStart(before, "script")))
                HtmlLexer.State.Text -> {
                    val name = wordBefore(before, ::isNameChar)
                    val lt = before.length - name.length
                    when {
                        before.getOrNull(lt - 1) == '<' -> WebContext(Language.Html, Place.TagName(closing = false), name)
                        before.getOrNull(lt - 1) == '/' && before.getOrNull(lt - 2) == '<' -> WebContext(Language.Html, Place.TagName(closing = true), name)
                        else -> WebContext(Language.Html, Place.Text, name)
                    }
                }
                is HtmlLexer.State.InTag -> when {
                    s.quote != null -> {
                        val attribute = OPEN_VALUE.find(before)?.groupValues?.get(1)?.lowercase() ?: lastAttribute(text, cursor)
                        val value = before.substring(before.lastIndexOf(s.quote) + 1)
                        when (attribute) {
                            // style="..." is CSS declarations, as in a rule's braces
                            "style" -> cssAfter(CssLexer.DECLARATIONS, value)
                            else -> WebContext(Language.Html, Place.AttributeValue(s.name, attribute), wordBefore(value, ::isNameChar))
                        }
                    }
                    // `<di|`: still the tag's name
                    TAG_NAME_END.containsMatchIn(before) -> WebContext(Language.Html, Place.TagName(s.closing), wordBefore(before, ::isNameChar))
                    else -> WebContext(Language.Html, Place.Attribute(s.name), wordBefore(before, ::isNameChar))
                }
            }
        }

        private fun css(start: CssLexer.State, before: String) = cssAfter(start, before)

        /** The CSS place after [before] (the code of the line up to the cursor), starting in [start]. */
        private fun cssAfter(start: CssLexer.State, before: String): WebContext {
            val lexed = CssLexer.lex(before, start)
            val end = lexed.end
            if (end.comment || openString(lexed.tokens.lastOrNull(), before)) return WebContext(Language.Css, Place.Quiet, "")
            val word = wordBefore(before, ::isNameChar)
            val ahead = before.substring(0, before.length - word.length)
            val place = when {
                ahead.endsWith("@") -> Place.AtRule
                end.value -> Place.Value(PROPERTY.find(before)?.groupValues?.get(1)?.lowercase().orEmpty())
                ahead.endsWith(":") && (end.depth == 0 || !isDeclarationLine(ahead)) -> Place.Pseudo
                end.depth > 0 && isDeclarationLine(ahead) -> Place.Property
                else -> Place.Selector
            }
            return WebContext(Language.Css, place, word)
        }

        /** Inside a block, does the line so far read as declarations (not a nested rule's selector)? */
        private fun isDeclarationLine(ahead: String): Boolean {
            val piece = ahead.substringAfterLast('{').substringAfterLast(';').substringAfterLast('}')
            return piece.isBlank() || ':' !in piece && !piece.trimStart().first().let { it == '.' || it == '#' || it == '&' }
        }

        private fun js(start: JsLexer.State, before: String) = jsAfter(start, before)

        private fun jsAfter(start: JsLexer.State, before: String): WebContext {
            val lexed = JsLexer.lex(before, start)
            val last = lexed.tokens.lastOrNull()
            val quiet = lexed.end != JsLexer.State.Normal ||
                (last != null && last.end == before.length && last.kind == TokenKind.Comment) ||
                openString(last, before)
            if (quiet) return WebContext(Language.JavaScript, Place.Quiet, "")
            val word = wordBefore(before) { CompletionContext.isIdentifierChar(it) || it == '$' }
            val ahead = before.substring(0, before.length - word.length)
            val receiver = if (ahead.endsWith(".") && !ahead.endsWith("..")) {
                wordBefore(ahead.dropLast(1)) { CompletionContext.isIdentifierChar(it) || it == '$' }
            } else {
                null
            }
            return WebContext(Language.JavaScript, Place.Code(receiver), word)
        }

        /** A string token that reaches [before]'s end without its closing quote: the cursor is in it. */
        private fun openString(token: Token?, before: String): Boolean {
            if (token == null || token.kind != TokenKind.Str || token.end != before.length) return false
            val s = before.substring(token.start, token.end)
            val quote = s.first()
            return s.length == 1 || !s.endsWith(quote) || (quote == '/' && s.length < 2)
        }

        /** Where the embedded code starts on the line: after `<style ...>`'s `>` if it is on this line. */
        private fun embeddedStart(before: String, tag: String): Int {
            val open = before.lastIndexOf("<$tag", ignoreCase = true)
            if (open < 0) return 0
            val close = before.indexOf('>', open)
            return if (close < 0) 0 else close + 1
        }

        /** The attribute of a value that began on a line above (rare): the last one opened. */
        private fun lastAttribute(text: String, cursor: Int): String =
            OPEN_VALUE_ANYWHERE.findAll(text.substring(0, cursor)).lastOrNull()?.groupValues?.get(1)?.lowercase().orEmpty()

        fun isNameChar(c: Char) = c.isLetterOrDigit() || c == '-' || c == '_'

        fun wordBefore(s: String, isWordChar: (Char) -> Boolean): String {
            var i = s.length
            while (i > 0 && isWordChar(s[i - 1])) i--
            return s.substring(i)
        }

        /** `<div`, `</di`: the tag's name is being typed (nothing after it yet). */
        private val TAG_NAME_END = Regex("""</?[A-Za-z][\w-]*$""")
        /** The attribute of the value the line ends in: `class="ti` -> class. */
        private val OPEN_VALUE = Regex("""([\w:-]+)\s*=\s*["'][^"']*$""")
        private val OPEN_VALUE_ANYWHERE = Regex("""([\w:-]+)\s*=\s*["']""")
        /** The property whose value the line ends in: `color: re` -> color. */
        private val PROPERTY = Regex("""([\w-]+)\s*:[^;{}:]*$""")
    }
}
