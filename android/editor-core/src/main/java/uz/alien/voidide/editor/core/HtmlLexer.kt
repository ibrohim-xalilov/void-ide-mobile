package uz.alien.voidide.editor.core

/**
 * HTML tokens for colouring, one line at a time ([LineLexer]). Tags, attributes,
 * their values, entities and comments; the code inside `<style>` and `<script>` is
 * coloured by [CssLexer] and [JsLexer], and so are `style="..."` and `on...="..."`
 * attribute values. A tag may go over several lines (one attribute a line), and so
 * may a comment or an embedded block: the state says which one a line starts in.
 * It colours; it does not check the page.
 */
object HtmlLexer : LineLexer<HtmlLexer.State> {

    sealed interface State {
        /** Between tags: text. */
        data object Text : State
        data object InComment : State
        /**
         * Inside the tag [name] (lowercase), after its name: attributes. [quote] is the
         * quote of an attribute value that goes on to the next line.
         */
        data class InTag(val name: String, val closing: Boolean, val quote: Char? = null) : State
        data class InStyle(val css: CssLexer.State) : State
        data class InScript(val js: JsLexer.State) : State
    }

    override val initial: State get() = State.Text

    fun lex(line: String): LexedLine<State> = lex(line, State.Text)

    override fun lex(line: String, start: State): LexedLine<State> {
        val out = ArrayList<Token>()
        var state = start
        var i = 0
        // The attribute whose value comes next (after `=`): style and on... values are code
        var attribute: String? = null
        while (i < line.length) {
            when (val s = state) {
                is State.InStyle -> {
                    val end = line.indexOf("</style", i, ignoreCase = true).let { if (it < 0) line.length else it }
                    val css = CssLexer.lex(line.substring(i, end), s.css)
                    out += css.tokens.shifted(i)
                    state = if (end < line.length) State.Text else State.InStyle(css.end)
                    i = end
                }
                is State.InScript -> {
                    val end = line.indexOf("</script", i, ignoreCase = true).let { if (it < 0) line.length else it }
                    val js = JsLexer.lex(line.substring(i, end), s.js)
                    out += js.tokens.shifted(i)
                    state = if (end < line.length) State.Text else State.InScript(js.end)
                    i = end
                }
                State.InComment -> {
                    val close = line.indexOf("-->", i)
                    val end = if (close < 0) line.length else close + 3
                    out += Token(i, end, TokenKind.Comment)
                    if (close >= 0) state = State.Text
                    i = end
                }
                State.Text -> {
                    val c = line[i]
                    when {
                        line.startsWith("<!--", i) -> {
                            val close = line.indexOf("-->", i + 4)
                            val end = if (close < 0) line.length else close + 3
                            out += Token(i, end, TokenKind.Comment)
                            if (close < 0) state = State.InComment
                            i = end
                        }
                        c == '<' && isTagStart(line, i + 1) -> {
                            val closing = line[i + 1] == '/'
                            val nameStart = if (closing) i + 2 else i + 1
                            var end = nameStart + 1
                            while (end < line.length && (line[end].isLetterOrDigit() || line[end] == '-' || line[end] == ':')) end++
                            out += Token(i, nameStart, TokenKind.Punctuation)
                            out += Token(nameStart, end, TokenKind.Keyword)   // `!DOCTYPE` keeps its `!`
                            state = State.InTag(line.substring(nameStart, end).lowercase(), closing)
                            attribute = null
                            i = end
                        }
                        c == '&' -> {
                            var end = i + 1
                            while (end < line.length && (line[end].isLetterOrDigit() || line[end] == '#')) end++
                            if (end < line.length && line[end] == ';' && end > i + 1) {
                                out += Token(i, end + 1, TokenKind.StrEscape)
                                i = end + 1
                            } else {
                                i++
                            }
                        }
                        else -> {
                            // Plain text up to the next tag or entity: drawn in the text colour
                            i++
                            while (i < line.length && line[i] != '<' && line[i] != '&') i++
                        }
                    }
                }
                is State.InTag -> {
                    if (s.quote != null) {
                        // An attribute value that began on a line above
                        val close = line.indexOf(s.quote, i)
                        val end = if (close < 0) line.length else close + 1
                        out += Token(i, end, TokenKind.Str)
                        if (close >= 0) state = s.copy(quote = null)
                        i = end
                        continue
                    }
                    val c = line[i]
                    when {
                        c == ' ' || c == '\t' -> i++
                        c == '>' -> {
                            out += Token(i, i + 1, TokenKind.Punctuation)
                            state = when {
                                s.closing -> State.Text
                                s.name == "style" -> State.InStyle(CssLexer.initial)
                                s.name == "script" -> State.InScript(JsLexer.initial)
                                else -> State.Text
                            }
                            i++
                        }
                        line.startsWith("/>", i) -> {
                            out += Token(i, i + 2, TokenKind.Punctuation)
                            state = State.Text
                            i += 2
                        }
                        c == '=' -> {
                            out += Token(i, i + 1, TokenKind.Operator)
                            i++
                            while (i < line.length && line[i] == ' ') i++
                            if (i < line.length) {
                                val end = value(line, i, attribute, out)
                                if (end < 0) {
                                    state = s.copy(quote = line[i])
                                    i = line.length
                                } else {
                                    i = end
                                }
                            }
                            attribute = null
                        }
                        c == '"' || c == '\'' -> {
                            // A value without its name (a typo); still a string
                            val end = value(line, i, null, out)
                            if (end < 0) { state = s.copy(quote = c); i = line.length } else i = end
                        }
                        else -> {
                            var end = i + 1
                            while (end < line.length && line[end] !in " \t=>\"'" && !line.startsWith("/>", end)) end++
                            out += Token(i, end, TokenKind.Builtin)
                            attribute = line.substring(i, end).lowercase()
                            i = end
                        }
                    }
                }
            }
        }
        return LexedLine(out, state)
    }

    /**
     * An attribute's value at [start], quoted or not. A `style` value is coloured as CSS
     * declarations, an `on...` value as JavaScript. Returns the index after it, or -1 if
     * its quote is not closed on this line.
     */
    private fun value(line: String, start: Int, attribute: String?, out: MutableList<Token>): Int {
        val quote = line[start]
        if (quote != '"' && quote != '\'') {
            var end = start
            while (end < line.length && line[end] !in " \t>" && !line.startsWith("/>", end)) end++
            out += Token(start, end, TokenKind.Str)
            return end
        }
        val close = line.indexOf(quote, start + 1)
        val innerEnd = if (close < 0) line.length else close
        val inner = line.substring(start + 1, innerEnd)
        val code = when {
            attribute == "style" -> CssLexer.lex(inner, CssLexer.DECLARATIONS).tokens
            attribute != null && attribute.startsWith("on") && attribute.length > 2 -> JsLexer.lex(inner).tokens
            else -> null
        }
        if (code == null || inner.isBlank()) {
            out += Token(start, if (close < 0) line.length else close + 1, TokenKind.Str)
        } else {
            out += Token(start, start + 1, TokenKind.Str)
            out += code.shifted(start + 1)
            if (close >= 0) out += Token(close, close + 1, TokenKind.Str)
        }
        return if (close < 0) -1 else close + 1
    }

    /** After `<`: a tag name, `/name`, `!DOCTYPE` (not `a < b` in text). */
    private fun isTagStart(line: String, at: Int): Boolean {
        val c = line.getOrNull(at) ?: return false
        return c.isLetter() || c == '!' || (c == '/' && line.getOrNull(at + 1)?.isLetter() == true)
    }

    private fun List<Token>.shifted(by: Int) = if (by == 0) this else map { it.copy(start = it.start + by, end = it.end + by) }
}
