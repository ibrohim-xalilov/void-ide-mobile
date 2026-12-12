package uz.alien.voidide.editor.core

/**
 * JavaScript tokens for colouring, one line at a time ([LineLexer]). A line may start
 * inside a `/* comment */` or a `` `template` `` string. A `/` is a regular expression
 * where a value is expected (`x = /ab+/g`) and division after one (`a / b`). It colours;
 * it does not check the code.
 */
object JsLexer : LineLexer<JsLexer.State> {

    sealed interface State {
        data object Normal : State
        data object InComment : State
        /** Inside a `` `template` `` string that goes on to the next line. */
        data object InTemplate : State
    }

    override val initial: State get() = State.Normal

    private val KEYWORDS = setOf(
        "async", "await", "break", "case", "catch", "class", "const", "continue", "debugger", "default",
        "delete", "do", "else", "export", "extends", "finally", "for", "function", "if", "import", "in",
        "instanceof", "let", "new", "return", "static", "super", "switch", "throw", "try", "typeof", "var",
        "void", "while", "with", "yield",
    )
    private val CONSTANTS = setOf("true", "false", "null", "undefined", "NaN", "Infinity")
    private val BUILTINS = setOf(
        "console", "document", "window", "globalThis", "Math", "JSON", "Array", "Object", "String", "Number",
        "Boolean", "Promise", "Date", "Map", "Set", "WeakMap", "WeakSet", "Symbol", "RegExp", "Error",
        "TypeError", "RangeError", "parseInt", "parseFloat", "isNaN", "setTimeout", "setInterval",
        "clearTimeout", "clearInterval", "requestAnimationFrame", "fetch", "alert", "confirm", "prompt",
        "localStorage", "sessionStorage", "navigator", "location", "history", "structuredClone",
    )
    private const val OPERATOR_CHARS = "+-*/%=<>!&|^~?:"
    private const val PUNCTUATION_CHARS = "()[]{},;."

    fun lex(line: String): LexedLine<State> = lex(line, State.Normal)

    override fun lex(line: String, start: State): LexedLine<State> {
        val out = ArrayList<Token>()
        var i = 0
        when (start) {
            State.InComment -> {
                val close = line.indexOf("*/")
                if (close < 0) return LexedLine(whole(line, TokenKind.Comment), start)
                out += Token(0, close + 2, TokenKind.Comment)
                i = close + 2
            }
            State.InTemplate -> {
                i = scanTemplate(line, 0, 0, out)
                if (i < 0) return LexedLine(out, start)
            }
            State.Normal -> {}
        }
        // A `/` here starts a regular expression (a value is expected), not a division
        var valueExpected = true
        var previousWord: String? = null
        while (i < line.length) {
            val c = line[i]
            when {
                c == ' ' || c == '\t' -> { i++; continue }
                line.startsWith("//", i) -> {
                    out += Token(i, line.length, TokenKind.Comment)
                    i = line.length
                }
                line.startsWith("/*", i) -> {
                    val close = line.indexOf("*/", i + 2)
                    if (close < 0) {
                        out += Token(i, line.length, TokenKind.Comment)
                        return LexedLine(out, State.InComment)
                    }
                    out += Token(i, close + 2, TokenKind.Comment)
                    i = close + 2
                    continue   // a comment changes nothing about what comes next
                }
                c == '/' && valueExpected -> {
                    i = scanRegex(line, i, out)
                    valueExpected = false
                    previousWord = null
                }
                c == '"' || c == '\'' -> {
                    i = scanString(line, i, out)
                    valueExpected = false
                    previousWord = null
                }
                c == '`' -> {
                    i = scanTemplate(line, i + 1, i, out)
                    if (i < 0) return LexedLine(out, State.InTemplate)
                    valueExpected = false
                    previousWord = null
                }
                c.isDigit() || (c == '.' && line.getOrNull(i + 1)?.isDigit() == true) -> {
                    val end = scanNumber(line, i)
                    out += Token(i, end, TokenKind.Number)
                    i = end
                    valueExpected = false
                    previousWord = null
                }
                Character.isJavaIdentifierStart(c) -> {
                    var end = i + 1
                    while (end < line.length && Character.isJavaIdentifierPart(line[end])) end++
                    val word = line.substring(i, end)
                    val afterDot = previousNonSpace(line, i) == '.' && !line.startsWith("...", maxOf(0, i - 3))
                    val calls = nextNonSpace(line, end) == '('
                    val kind = when {
                        afterDot -> if (calls) TokenKind.Call else TokenKind.Name
                        previousWord == "function" -> TokenKind.FunctionDef
                        previousWord == "class" || previousWord == "extends" || previousWord == "new" -> TokenKind.ClassDef
                        word in KEYWORDS -> TokenKind.Keyword
                        word in CONSTANTS -> TokenKind.Constant
                        word == "this" -> TokenKind.SelfName
                        word in BUILTINS -> TokenKind.Builtin
                        calls -> TokenKind.Call
                        else -> TokenKind.Name
                    }
                    out += Token(i, end, kind)
                    // After `return` or `typeof` a value follows; after a name, an operator
                    valueExpected = kind == TokenKind.Keyword
                    previousWord = word
                    i = end
                }
                c in OPERATOR_CHARS -> {
                    var end = i + 1
                    while (end < line.length && line[end] in OPERATOR_CHARS && !line.startsWith("//", end) && !line.startsWith("/*", end)) end++
                    out += Token(i, end, TokenKind.Operator)
                    // `a++ / 2`: after ++ or -- a value has just ended
                    val op = line.substring(i, end)
                    valueExpected = op != "++" && op != "--"
                    previousWord = null
                    i = end
                }
                c in PUNCTUATION_CHARS -> {
                    out += Token(i, i + 1, TokenKind.Punctuation)
                    valueExpected = c != ')' && c != ']' && c != '}'
                    if (c != '.') previousWord = null
                    i++
                }
                else -> i++   // `#private`, `@`, anything else: uncoloured
            }
        }
        return LexedLine(out, State.Normal)
    }

    private fun whole(line: String, kind: TokenKind) = if (line.isEmpty()) emptyList() else listOf(Token(0, line.length, kind))

    /** A '…' or "…" string (it cannot go past the line), with its escapes. */
    private fun scanString(line: String, start: Int, out: MutableList<Token>): Int {
        val quote = line[start]
        var piece = start
        var i = start + 1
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
     * A template string's text from [from] (its opening `` ` `` at [pieceStart], or the line's
     * start when it began above): `${expression}` parts are lexed as code. Returns the index
     * after the closing `` ` ``, or -1 if it goes on to the next line.
     */
    private fun scanTemplate(line: String, from: Int, pieceStart: Int, out: MutableList<Token>): Int {
        var piece = pieceStart
        var i = from
        while (i < line.length) {
            val c = line[i]
            when {
                c == '\\' && i + 1 < line.length -> {
                    out += Token(piece, i, TokenKind.Str)
                    out += Token(i, i + 2, TokenKind.StrEscape)
                    i += 2
                    piece = i
                }
                c == '`' -> {
                    out += Token(piece, i + 1, TokenKind.Str)
                    return i + 1
                }
                line.startsWith("\${", i) -> {
                    out += Token(piece, i, TokenKind.Str)
                    out += Token(i, i + 2, TokenKind.StrEscape)
                    val close = expressionEnd(line, i + 2)
                    if (close > i + 2) out += lex(line.substring(i + 2, close)).tokens.map {
                        it.copy(start = it.start + i + 2, end = it.end + i + 2)
                    }
                    if (close < line.length) out += Token(close, close + 1, TokenKind.StrEscape)
                    i = close + 1
                    piece = i
                }
                else -> i++
            }
        }
        if (piece < line.length) out += Token(piece, line.length, TokenKind.Str)
        return -1
    }

    /** The `}` closing a template's `${` expression that starts at [from] (or the line's end). */
    private fun expressionEnd(line: String, from: Int): Int {
        var depth = 0
        var i = from
        while (i < line.length) {
            when (line[i]) {
                '{' -> depth++
                '}' -> if (depth == 0) return i else depth--
                '"', '\'' -> {
                    val close = line.indexOf(line[i], i + 1)
                    if (close < 0) return line.length
                    i = close
                }
            }
            i++
        }
        return line.length
    }

    /** `/ab+c/gi`: to the closing `/` (not one inside `[...]`) and its flags. */
    private fun scanRegex(line: String, start: Int, out: MutableList<Token>): Int {
        var i = start + 1
        var inClass = false
        while (i < line.length) {
            val c = line[i]
            when {
                c == '\\' -> i++
                c == '[' -> inClass = true
                c == ']' -> inClass = false
                c == '/' && !inClass -> {
                    i++
                    while (i < line.length && line[i].isLetter()) i++
                    out += Token(start, i, TokenKind.Str)
                    return i
                }
            }
            i++
        }
        out += Token(start, line.length, TokenKind.Str)
        return line.length
    }

    private fun scanNumber(line: String, start: Int): Int {
        var i = start
        if (line[i] == '0' && i + 1 < line.length && line[i + 1].lowercaseChar() in "xob") {
            i += 2
            while (i < line.length && (line[i].isLetterOrDigit() || line[i] == '_')) i++
            return i
        }
        while (i < line.length) {
            val c = line[i]
            when {
                c.isDigit() || c == '_' || c == '.' -> i++
                (c == 'e' || c == 'E') && i + 1 < line.length && (line[i + 1].isDigit() || line[i + 1] == '+' || line[i + 1] == '-') -> i += 2
                c == 'n' -> return i + 1   // BigInt
                else -> return i
            }
        }
        return i
    }

    private fun nextNonSpace(line: String, from: Int): Char? {
        var i = from
        while (i < line.length && line[i] == ' ') i++
        return line.getOrNull(i)
    }

    private fun previousNonSpace(line: String, before: Int): Char? {
        var i = before - 1
        while (i >= 0 && line[i] == ' ') i--
        return line.getOrNull(i)
    }
}
