package uz.alien.voidide.editor.assist

import uz.alien.voidide.editor.assist.EditorAssist.INDENT
import uz.alien.voidide.editor.assist.EditorAssist.Result
import uz.alien.voidide.editor.assist.WebContext.Place
import uz.alien.voidide.editor.core.Language

/**
 * Typing help for HTML, CSS and JavaScript, as [EditorAssist] is for Python:
 *
 * - HTML: `>` of an opening tag adds its closing tag (`<p>|</p>`; not for `<br>`, `<img>`...);
 *   `</` closes the innermost open tag; `=` after an attribute's name adds its quotes
 *   (`class="|"`); quotes pair inside a tag.
 * - CSS and JavaScript: brackets and quotes pair (and JavaScript's backtick), a typed closer
 *   steps over the one that is there; not inside a string or a comment.
 * - Enter keeps the line's indentation, one level more after `{`, `(`, `[` or an opening tag;
 *   between a pair (`{|}`, `<div>|</div>`) it opens up to three lines.
 * - Backspace removes an empty pair whole, and indentation a level at a time.
 *
 * Pure functions of (text, cursor) before and after one key; unit-tested on the JVM.
 */
object WebAssist {

    private val PAIRS = mapOf('(' to ')', '[' to ']', '{' to '}')
    private val CLOSERS = PAIRS.values.toSet()

    /** See [EditorAssist.onInput]: one key typed or deleted in a [language] file, or null. */
    fun onInput(language: Language, oldText: String, oldCursor: Int, newText: String, newCursor: Int): Result? {
        val oneCharTyped = newText.length == oldText.length + 1 && newCursor == oldCursor + 1 &&
            newText.regionMatches(0, oldText, 0, oldCursor) &&
            newText.regionMatches(oldCursor + 1, oldText, oldCursor, oldText.length - oldCursor)
        if (oneCharTyped) {
            val ch = newText[oldCursor]
            return if (ch == '\n') afterNewline(language, oldText, oldCursor) else onChar(language, oldText, oldCursor, ch)
        }
        val oneCharDeleted = oldCursor > 0 && newText.length == oldText.length - 1 && newCursor == oldCursor - 1 &&
            newText.regionMatches(0, oldText, 0, oldCursor - 1) &&
            newText.regionMatches(oldCursor - 1, oldText, oldCursor, oldText.length - oldCursor)
        if (oneCharDeleted) return onBackspace(oldText, oldCursor)
        return null
    }

    /** [ch] typed at [c] in [text] (before it was inserted). */
    fun onChar(language: Language, text: String, c: Int, ch: Char): Result? {
        val next = text.getOrNull(c)
        val ctx = WebContext.at(language, text, c)
        val quotes = if (ctx.language == Language.JavaScript) "\"'`" else "\"'"
        // A closer (or the quote) that is already there: step over it
        if ((ch in CLOSERS || ch in quotes) && next == ch && ctx.place != Place.Text) return Result(text, c + 1)
        // The `;` a picked CSS property put at the line's end (`color: red|;`): step over it too
        if (ch == ';' && next == ';' && ctx.language == Language.Css && restOfLine(text, c + 1).isBlank()) return Result(text, c + 1)
        // `</`: the innermost open tag's end
        if (ch == '/' && text.getOrNull(c - 1) == '<' && ctx.place == Place.TagName(closing = false) && ctx.prefix.isEmpty()) {
            val open = openTags(text, c - 1).lastOrNull() ?: return null
            val insert = "/$open>"
            return Result(text.substring(0, c) + insert + text.substring(c), c + insert.length)
        }
        when (val place = ctx.place) {
            Place.Quiet -> return null
            Place.Text -> return null
            is Place.TagName, is Place.Attribute -> {
                val tag = (place as? Place.Attribute)?.tag ?: tagNameBefore(text, c)
                val closing = (place as? Place.TagName)?.closing ?: false
                return when {
                    // `<p>` -> `<p>|</p>`, unless a void element, `<br/>`, or its end is already there
                    ch == '>' && !closing && tag != null && tag !in VOID && text.getOrNull(c - 1) != '/' &&
                        !text.startsWith("</$tag>", c) ->
                        Result(text.substring(0, c) + "></$tag>" + text.substring(c), c + 1)
                    // `class=` -> `class="|"`
                    ch == '=' && place is Place.Attribute && ctx.prefix.isNotEmpty() && next != '"' && next != '\'' ->
                        Result(text.substring(0, c) + "=\"\"" + text.substring(c), c + 2)
                    ch in quotes && place is Place.Attribute && isFree(next) ->
                        Result(text.substring(0, c) + ch + ch + text.substring(c), c + 1)
                    else -> null
                }
            }
            is Place.AttributeValue -> return null
            else -> {
                // CSS and JavaScript code
                if (ch in PAIRS && isFree(next)) {
                    return Result(text.substring(0, c) + ch + PAIRS.getValue(ch) + text.substring(c), c + 1)
                }
                if (ch in quotes && isFree(next)) {
                    val prev = text.getOrNull(c - 1)
                    // Not after a word (`it's` in a comment is quiet already; `don't` in code is rare)
                    if (prev == null || !CompletionContext.isIdentifierChar(prev)) {
                        return Result(text.substring(0, c) + ch + ch + text.substring(c), c + 1)
                    }
                }
                return null
            }
        }
    }

    /** Backspace at [c] in [text] (before the character was removed). */
    fun onBackspace(text: String, c: Int): Result? {
        val prev = text.getOrNull(c - 1) ?: return null
        val next = text.getOrNull(c)
        if ((prev in PAIRS && next == PAIRS[prev]) || (prev in "\"'`" && next == prev)) {
            return Result(text.removeRange(c - 1, c + 1), c - 1)
        }
        val lineStart = text.lastIndexOf('\n', c - 1) + 1
        val before = text.substring(lineStart, c)
        if (before.length >= 2 && before.all { it == ' ' }) {
            val remove = (before.length - 1) % INDENT.length + 1
            return Result(text.removeRange(c - remove, c), c - remove)
        }
        return null
    }

    /**
     * Enter at [c]: the new line keeps the indentation, one level more after an opener (`{`,
     * `(`, `[`, an opening tag); between the opener and its closer the closer goes a line
     * further down, at the old indentation.
     */
    fun afterNewline(language: Language, text: String, cursor: Int): Result {
        // Only a `;` left on the line (`color: red|;`): the line is finished first, the `;` stays on it
        val rest = restOfLine(text, cursor)
        val c = if (rest.trim() == ";" && WebContext.at(language, text, cursor).language != Language.Html) cursor + rest.length else cursor
        val lineStart = text.lastIndexOf('\n', c - 1) + 1
        val indent = text.substring(lineStart).takeWhile { it == ' ' || it == '\t' }.take(c - lineStart)
        val before = text.substring(lineStart, c).trimEnd()
        val after = text.substring(c).trimStart(' ')
        val ctx = WebContext.at(language, text, c)
        val quiet = ctx.place == Place.Quiet || ctx.place is Place.AttributeValue
        val opener = !quiet && (before.lastOrNull()?.let { it in PAIRS } == true || opensTag(before))
        val closerNext = opener && (
            after.firstOrNull()?.let { it in CLOSERS } == true ||
                (after.startsWith("</") && opensTag(before))
            )
        val inner = if (opener) indent + INDENT else indent
        val insert = if (closerNext) "\n$inner\n$indent" else "\n$inner"
        // Spaces after the cursor would follow the new indentation: they go
        val spaces = text.length - c - text.substring(c).trimStart(' ').length
        return Result(text.substring(0, c) + insert + text.substring(c + spaces), c + 1 + inner.length)
    }

    private fun restOfLine(text: String, from: Int): String {
        val end = text.indexOf('\n', from).let { if (it < 0) text.length else it }
        return text.substring(from, end)
    }

    /** The tags open at [end] (outermost first): opened and not yet closed, void elements left out. */
    fun openTags(text: String, end: Int): List<String> {
        val stack = ArrayList<String>()
        val scan = COMMENT.replace(text.substring(0, end)) { " ".repeat(it.value.length) }
        for (m in TAG.findAll(scan)) {
            val name = m.groupValues[2].lowercase()
            when {
                m.groupValues[1] == "/" -> {
                    val at = stack.lastIndexOf(name)
                    if (at >= 0) while (stack.size > at) stack.removeAt(stack.size - 1)
                }
                name in VOID || m.value.endsWith("/>") -> {}
                else -> stack += name
            }
        }
        return stack
    }

    /** The line ends with an opening tag (`<div class="a">`), not a void one, and not closed on it. */
    private fun opensTag(line: String): Boolean {
        val m = LAST_OPEN_TAG.find(line) ?: return false
        val name = m.groupValues[1].lowercase()
        return name !in VOID && !m.value.endsWith("/>")
    }

    /** The name of the tag being typed at [c] (`<div` before `>`), lowercase, or null. */
    private fun tagNameBefore(text: String, c: Int): String? {
        val lineStart = text.lastIndexOf('<', c - 1)
        if (lineStart < 0) return null
        return TAG_START.find(text, lineStart)?.takeIf { it.range.first == lineStart }?.groupValues?.get(1)?.lowercase()
    }

    private fun isFree(next: Char?) = next == null || next.isWhitespace() || next in ")]};,>"

    /** Elements without content or an end tag. */
    val VOID = setOf("area", "base", "br", "col", "embed", "hr", "img", "input", "link", "meta", "source", "track", "wbr", "!doctype")

    private val TAG = Regex("""<(/?)([A-Za-z][\w-]*)[^<>]*>""")
    private val TAG_START = Regex("""<([A-Za-z][\w-]*)""")
    private val LAST_OPEN_TAG = Regex("""<([A-Za-z][\w-]*)[^<>]*>$""")
    private val COMMENT = Regex("""<!--[\s\S]*?(-->|$)""")
}
