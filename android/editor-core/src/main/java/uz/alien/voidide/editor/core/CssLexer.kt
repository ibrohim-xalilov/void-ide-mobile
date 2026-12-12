package uz.alien.voidide.editor.core

/**
 * CSS tokens for colouring, one line at a time ([LineLexer]). Selectors, at-rules,
 * properties and their values get different colours: a word is a property or an
 * element selector depending on where it stands, so the state carries the block depth
 * and whether a value is open. It colours; it does not check the CSS.
 */
object CssLexer : LineLexer<CssLexer.State> {

    /**
     * Where a line ends: [depth] of `{` blocks, inside a `/* comment */` or not, inside a
     * declaration's value (after `color:`, until `;`) or not.
     */
    data class State(val depth: Int = 0, val comment: Boolean = false, val value: Boolean = false)

    override val initial = State()

    /** The state of a `style="..."` attribute: declarations, as inside a rule's braces. */
    val DECLARATIONS = State(depth = 1)

    fun lex(line: String): LexedLine<State> = lex(line, initial)

    override fun lex(line: String, start: State): LexedLine<State> {
        val out = ArrayList<Token>()
        var depth = start.depth
        var value = start.value
        var i = 0
        if (start.comment) {
            val close = line.indexOf("*/")
            if (close < 0) return LexedLine(if (line.isEmpty()) emptyList() else listOf(Token(0, line.length, TokenKind.Comment)), start)
            out += Token(0, close + 2, TokenKind.Comment)
            i = close + 2
        }
        // Inside `[attr=value]` of a selector, and inside an at-rule's prelude (`@media (...)`).
        var inAttribute = false
        var atRule = false
        var parens = 0
        while (i < line.length) {
            val c = line[i]
            when {
                c == ' ' || c == '\t' -> i++
                line.startsWith("/*", i) -> {
                    val close = line.indexOf("*/", i + 2)
                    if (close < 0) {
                        out += Token(i, line.length, TokenKind.Comment)
                        return LexedLine(out, State(depth, comment = true, value = value))
                    }
                    out += Token(i, close + 2, TokenKind.Comment)
                    i = close + 2
                }
                c == '{' -> { out += Token(i, i + 1, TokenKind.Punctuation); depth++; value = false; atRule = false; i++ }
                c == '}' -> { out += Token(i, i + 1, TokenKind.Punctuation); depth = maxOf(0, depth - 1); value = false; i++ }
                c == ';' -> { out += Token(i, i + 1, TokenKind.Punctuation); value = false; atRule = false; i++ }
                c == '"' || c == '\'' -> i = scanString(line, i, out)
                value || atRule || parens > 0 -> i = valueToken(line, i, out, inPrelude = !value).also {
                    if (!value) when (c) { '(' -> parens++; ')' -> parens = maxOf(0, parens - 1) }
                }
                depth > 0 && !inAttribute && isDeclaration(line, i) -> {
                    // `color: red`: the property, its colon, then the value
                    val end = identEnd(line, i)
                    if (end == i) { i++; continue }
                    out += Token(i, end, TokenKind.Builtin)
                    i = end
                    while (i < line.length && line[i] == ' ') i++
                    if (i < line.length && line[i] == ':') { out += Token(i, i + 1, TokenKind.Operator); i++; value = true }
                }
                else -> {
                    // A selector or an at-rule
                    when {
                        c == '@' -> {
                            val end = identEnd(line, i + 1)
                            out += Token(i, end, TokenKind.Decorator)
                            atRule = true
                            i = end
                        }
                        (c == '.' || c == '#') && i + 1 < line.length && isIdentStart(line[i + 1]) -> {
                            val end = identEnd(line, i + 1)
                            out += Token(i, end, TokenKind.ClassDef)
                            i = end
                        }
                        c == ':' -> {
                            var end = i + 1
                            if (end < line.length && line[end] == ':') end++
                            end = identEnd(line, end)
                            out += Token(i, end, TokenKind.Decorator)
                            i = end
                        }
                        c == '[' -> { out += Token(i, i + 1, TokenKind.Punctuation); inAttribute = true; i++ }
                        c == ']' -> { out += Token(i, i + 1, TokenKind.Punctuation); inAttribute = false; i++ }
                        c == '(' || c == ')' || c == ',' -> { out += Token(i, i + 1, TokenKind.Punctuation); i++ }
                        isIdentStart(c) -> {
                            val end = identEnd(line, i)
                            out += Token(i, end, if (inAttribute) TokenKind.Builtin else TokenKind.Keyword)
                            i = end
                        }
                        c.isDigit() -> i = valueToken(line, i, out, inPrelude = true)   // 50% in @keyframes
                        c in "*>+~=|^$" -> { out += Token(i, i + 1, TokenKind.Operator); i++ }
                        else -> i++
                    }
                }
            }
        }
        return LexedLine(out, State(depth, comment = false, value = value))
    }

    /**
     * One token of a value (`12px`, `#fff`, `red`, `rgb(`, `!important`) or of an at-rule's
     * prelude (`screen and (max-width: 600px)`, where `max-width` is a property). Returns the
     * index after it.
     */
    private fun valueToken(line: String, i: Int, out: MutableList<Token>, inPrelude: Boolean): Int {
        val c = line[i]
        return when {
            isNumberStart(line, i) -> {
                var end = i + 1
                while (end < line.length && (line[end].isDigit() || line[end] == '.')) end++
                if (end < line.length && (line[end] == 'e' || line[end] == 'E') && end + 1 < line.length && line[end + 1].isDigit()) {
                    end += 2
                    while (end < line.length && line[end].isDigit()) end++
                }
                // The unit belongs to the number: 12px, 1.5rem, 50%
                if (end < line.length && line[end] == '%') end++ else while (end < line.length && line[end].isLetter()) end++
                out += Token(i, end, TokenKind.Number)
                end
            }
            c == '#' && i + 1 < line.length && line[i + 1].isLetterOrDigit() -> {
                var end = i + 1
                while (end < line.length && line[end].isLetterOrDigit()) end++
                out += Token(i, end, TokenKind.Number)
                end
            }
            c == '!' && i + 1 < line.length && line[i + 1].isLetter() -> {
                val end = identEnd(line, i + 1)
                out += Token(i, end, TokenKind.Constant)
                end
            }
            isIdentStart(c) -> {
                val end = identEnd(line, i)
                val word = line.substring(i, end)
                when {
                    end < line.length && line[end] == '(' && word.equals("url", ignoreCase = true) -> {
                        // url(images/bg.png): the address is a string, quoted or not
                        out += Token(i, end, TokenKind.Call)
                        out += Token(end, end + 1, TokenKind.Punctuation)
                        val close = line.indexOf(')', end + 1)
                        val inner = if (close < 0) line.length else close
                        val first = line.indexOfFirst(end + 1, inner) { it != ' ' }
                        if (first >= 0 && line[first] != '"' && line[first] != '\'') {
                            out += Token(first, line.lastIndexOfNonSpace(inner) + 1, TokenKind.Str)
                            if (close < 0) return line.length
                            out += Token(close, close + 1, TokenKind.Punctuation)
                            return close + 1
                        }
                        end + 1
                    }
                    end < line.length && line[end] == '(' -> { out += Token(i, end, TokenKind.Call); end }
                    inPrelude && nextNonSpace(line, end) == ':' -> { out += Token(i, end, TokenKind.Builtin); end }
                    else -> { out += Token(i, end, TokenKind.Name); end }
                }
            }
            c in "(),/" -> { out += Token(i, i + 1, TokenKind.Punctuation); i + 1 }
            c in "+-*=<>:" -> { out += Token(i, i + 1, TokenKind.Operator); i + 1 }
            else -> i + 1
        }
    }

    /** A string from its quote at [start] to the closing one (or the line's end). */
    private fun scanString(line: String, start: Int, out: MutableList<Token>): Int {
        val quote = line[start]
        var i = start + 1
        var piece = start
        while (i < line.length) {
            val c = line[i]
            when {
                c == '\\' && i + 1 < line.length -> {
                    out += Token(piece, i, TokenKind.Str)
                    out += Token(i, i + 2, TokenKind.StrEscape)
                    i += 2
                    piece = i
                }
                c == quote -> {
                    out += Token(piece, i + 1, TokenKind.Str)
                    return i + 1
                }
                else -> i++
            }
        }
        if (piece < line.length) out += Token(piece, line.length, TokenKind.Str)
        return line.length
    }

    /**
     * Inside a block, does a declaration (`color: red;`) start at [from], rather than a
     * nested selector (`a:hover {` in `@media`)? A `{` before any `;` or `}` makes it a
     * selector; a line that does not say has a declaration if it has a colon.
     */
    private fun isDeclaration(line: String, from: Int): Boolean {
        for (i in from until line.length) {
            when (line[i]) {
                '{' -> return false
                ';', '}' -> return true
            }
        }
        return line.indexOf(':', from) >= 0
    }

    private fun isNumberStart(line: String, i: Int): Boolean {
        val c = line[i]
        val next = line.getOrNull(i + 1)
        return c.isDigit() ||
            (c == '.' && next != null && next.isDigit()) ||
            ((c == '-' || c == '+') && next != null && (next.isDigit() || (next == '.' && line.getOrNull(i + 2)?.isDigit() == true)))
    }

    private fun isIdentStart(c: Char) = c.isLetter() || c == '_' || c == '-' || c.code > 127

    private fun identEnd(line: String, from: Int): Int {
        var i = from
        while (i < line.length && (line[i].isLetterOrDigit() || line[i] == '-' || line[i] == '_' || line[i].code > 127)) i++
        return i
    }

    private fun nextNonSpace(line: String, from: Int): Char? {
        var i = from
        while (i < line.length && line[i] == ' ') i++
        return line.getOrNull(i)
    }

    private inline fun String.indexOfFirst(from: Int, until: Int, predicate: (Char) -> Boolean): Int {
        for (i in from until until) if (predicate(this[i])) return i
        return -1
    }

    private fun String.lastIndexOfNonSpace(before: Int): Int {
        var i = before - 1
        while (i >= 0 && this[i] == ' ') i--
        return i
    }
}
