package uz.alien.voidide.editor.core

/**
 * Python tokens for colouring, one line at a time. A line starts in the state
 * the previous line ended in (inside a triple-quoted string or not), so an edit
 * only re-lexes lines until the states agree again ([HighlightCache]).
 *
 * Pure Kotlin: unit-tested on the JVM. It colours; it does not check syntax
 * (ty does that).
 */
object PythonLexer : LineLexer<PythonLexer.State> {

    /** Where a line ends: inside a string that continues on the next line, or not. */
    sealed interface State {
        data object Normal : State
        /** [quote] is `'''`, `"""`, or a single quote after a trailing backslash. */
        data class InString(val quote: String, val raw: Boolean, val format: Boolean) : State
    }

    override val initial: State get() = State.Normal

    private val KEYWORDS = setOf(
        "and", "as", "assert", "async", "await", "break", "class", "continue", "def", "del", "elif",
        "else", "except", "finally", "for", "from", "global", "if", "import", "in", "is", "lambda",
        "nonlocal", "not", "or", "pass", "raise", "return", "try", "while", "with", "yield",
    )
    private val CONSTANTS = setOf("True", "False", "None", "Ellipsis", "NotImplemented", "__debug__")
    private val SELF = setOf("self", "cls")
    private val BUILTINS = setOf(
        "abs", "aiter", "all", "anext", "any", "ascii", "bin", "bool", "breakpoint", "bytearray", "bytes",
        "callable", "chr", "classmethod", "compile", "complex", "delattr", "dict", "dir", "divmod",
        "enumerate", "eval", "exec", "filter", "float", "format", "frozenset", "getattr", "globals",
        "hasattr", "hash", "help", "hex", "id", "input", "int", "isinstance", "issubclass", "iter", "len",
        "list", "locals", "map", "max", "memoryview", "min", "next", "object", "oct", "open", "ord", "pow",
        "print", "property", "range", "repr", "reversed", "round", "set", "setattr", "slice", "sorted",
        "staticmethod", "str", "sum", "super", "tuple", "type", "vars", "zip", "__import__",
        "BaseException", "Exception", "ArithmeticError", "AssertionError", "AttributeError",
        "EOFError", "FileNotFoundError", "ImportError", "IndexError", "KeyError", "KeyboardInterrupt",
        "LookupError", "ModuleNotFoundError", "NameError", "NotImplementedError", "OSError",
        "OverflowError", "RecursionError", "RuntimeError", "StopIteration", "SyntaxError", "SystemExit",
        "TypeError", "ValueError", "ZeroDivisionError", "Warning", "DeprecationWarning", "UserWarning",
    )
    private const val OPERATOR_CHARS = "+-*/%@&|^~<>=!:"
    private const val PUNCTUATION_CHARS = "()[]{},;."
    private val STRING_PREFIX = Regex("""(?i)(?:rb|br|fr|rf|tr|rt|[rbuft])?(?:'''|\"\"\"|'|")""")

    /** Tokens of [line] (no line break in it) starting at the top level. */
    fun lex(line: String): LexedLine<State> = lex(line, State.Normal)

    /** Tokens of [line] (no line break in it) starting in [start]. */
    override fun lex(line: String, start: State): LexedLine<State> {
        val out = ArrayList<Token>()
        var i = 0
        var state = start
        if (state is State.InString) {
            val end = scanString(line, 0, state, out, quoteStart = 0)
            if (end < 0) return LexedLine(out, state)
            i = end
            state = State.Normal
        }
        // Soft keywords (match, case, type) count only at the start of a statement.
        var statementStart = true
        var previousWord: String? = null
        while (i < line.length) {
            val c = line[i]
            when {
                c == ' ' || c == '\t' -> { i++; continue }
                c == '#' -> {
                    out += Token(i, line.length, TokenKind.Comment)
                    i = line.length
                }
                c == '\\' && i == line.length - 1 -> i++   // explicit line join
                isStringStart(line, i) -> {
                    val m = STRING_PREFIX.find(line, i)!!
                    val prefix = m.value.trimEnd('\'', '"').lowercase()
                    val quote = m.value.substring(prefix.length)
                    val str = State.InString(quote, raw = 'r' in prefix, format = 'f' in prefix || 't' in prefix)
                    val end = scanString(line, i + m.value.length, str, out, quoteStart = i)
                    if (end < 0) return LexedLine(out, if (quote.length == 3 || line.endsWith("\\")) str else State.Normal)
                    i = end
                    previousWord = null
                    statementStart = false
                }
                c.isDigit() || (c == '.' && i + 1 < line.length && line[i + 1].isDigit()) -> {
                    val end = scanNumber(line, i)
                    out += Token(i, end, TokenKind.Number)
                    i = end
                    previousWord = null
                    statementStart = false
                }
                c == '@' && statementStart -> {
                    var end = i + 1
                    while (end < line.length && (line[end].isJavaIdentifierPart() || line[end] == '.')) end++
                    out += Token(i, end, TokenKind.Decorator)
                    i = end
                    statementStart = false
                }
                Character.isJavaIdentifierStart(c) -> {
                    var end = i + 1
                    while (end < line.length && Character.isJavaIdentifierPart(line[end])) end++
                    val word = line.substring(i, end)
                    val afterDot = previousNonSpace(line, i) == '.'
                    val kind = when {
                        afterDot -> if (nextNonSpace(line, end) == '(') TokenKind.Call else TokenKind.Name
                        previousWord == "def" -> TokenKind.FunctionDef
                        previousWord == "class" -> TokenKind.ClassDef
                        word in KEYWORDS -> TokenKind.Keyword
                        statementStart && isSoftKeyword(word, line, end) -> TokenKind.Keyword
                        word in CONSTANTS -> TokenKind.Constant
                        word in SELF -> TokenKind.SelfName
                        word in BUILTINS -> TokenKind.Builtin
                        nextNonSpace(line, end) == '(' -> TokenKind.Call
                        else -> TokenKind.Name
                    }
                    out += Token(i, end, kind)
                    previousWord = word
                    statementStart = false
                    i = end
                }
                c in OPERATOR_CHARS -> {
                    var end = i + 1
                    while (end < line.length && line[end] in OPERATOR_CHARS && line[end] != ':') end++
                    out += Token(i, end, TokenKind.Operator)
                    // After "x: int =", "lambda:" or "else:" a new statement may follow on the same line.
                    statementStart = c == ':' && end == i + 1 && nextNonSpace(line, end) != null
                    previousWord = null
                    i = end
                }
                c in PUNCTUATION_CHARS -> {
                    out += Token(i, i + 1, TokenKind.Punctuation)
                    statementStart = c == ';'
                    if (c != '.') previousWord = null
                    i++
                }
                else -> i++   // anything else (e.g. `$`, `?`) stays uncoloured
            }
        }
        return LexedLine(out, state)
    }

    private fun isStringStart(line: String, i: Int): Boolean {
        val c = line[i]
        if (c == '\'' || c == '"') return true
        if (!c.isLetter()) return false
        if (i > 0 && Character.isJavaIdentifierPart(line[i - 1])) return false
        val m = STRING_PREFIX.find(line, i) ?: return false
        return m.range.first == i
    }

    /**
     * Scans string content from [from] for [s]'s closing quote, adding string tokens
     * (and the plain `{expression}` parts of f-strings). Returns the index after the
     * closing quote, or -1 if the string does not end on this line.
     */
    private fun scanString(line: String, from: Int, s: State.InString, out: MutableList<Token>, quoteStart: Int): Int {
        var pieceStart = quoteStart
        var i = from
        while (i < line.length) {
            val c = line[i]
            when {
                c == '\\' -> {
                    if (!s.raw && i + 1 < line.length) {
                        out += Token(pieceStart, i, TokenKind.Str)
                        out += Token(i, i + 2, TokenKind.StrEscape)
                        pieceStart = i + 2
                    }
                    i += 2
                }
                line.startsWith(s.quote, i) -> {
                    out += Token(pieceStart, i + s.quote.length, TokenKind.Str)
                    return i + s.quote.length
                }
                s.format && c == '{' && line.startsWith("{{", i) -> i += 2
                s.format && c == '{' -> {
                    out += Token(pieceStart, i, TokenKind.Str)
                    val end = scanExpression(line, i + 1)
                    out += Token(i, i + 1, TokenKind.Punctuation)
                    if (end > i + 1) out += lex(line.substring(i + 1, minOf(end, line.length))).tokens.map {
                        it.copy(start = it.start + i + 1, end = it.end + i + 1)
                    }
                    if (end < line.length) out += Token(end, end + 1, TokenKind.Punctuation)
                    i = end + 1
                    pieceStart = i
                }
                else -> i++
            }
        }
        if (pieceStart < line.length) out += Token(pieceStart, line.length, TokenKind.Str)
        return -1
    }

    /** The index of the `}` closing an f-string expression that starts at [from]. */
    private fun scanExpression(line: String, from: Int): Int {
        var depth = 0
        var i = from
        while (i < line.length) {
            val c = line[i]
            when {
                c == '{' || c == '(' || c == '[' -> depth++
                (c == ')' || c == ']') && depth > 0 -> depth--
                c == '}' -> if (depth == 0) return i else depth--
                c == '\'' || c == '"' -> {
                    // A string inside the expression (any quote since Python 3.12).
                    val close = line.indexOf(c, i + 1)
                    if (close < 0) return line.length
                    i = close
                }
            }
            i++
        }
        return line.length
    }

    private fun scanNumber(line: String, start: Int): Int {
        var i = start
        if (line.startsWith("0x", i, ignoreCase = true) || line.startsWith("0o", i, ignoreCase = true) ||
            line.startsWith("0b", i, ignoreCase = true)
        ) {
            i += 2
            while (i < line.length && (line[i].isLetterOrDigit() || line[i] == '_')) i++
            return i
        }
        while (i < line.length) {
            val c = line[i]
            i++
            when {
                c.isDigit() || c == '_' || c == '.' -> {}
                (c == 'e' || c == 'E') && i < line.length && (line[i].isDigit() || line[i] == '+' || line[i] == '-') -> i++
                c == 'j' || c == 'J' -> return i
                else -> return i - 1
            }
        }
        return i
    }

    /** `match x:`, `case 1:`, `type Alias = int` — but not `match = 1` or `type(x)`. */
    private fun isSoftKeyword(word: String, line: String, end: Int): Boolean {
        val next = nextNonSpace(line, end) ?: return false
        return when (word) {
            // `match (x):` is a statement too; `match = 1`, `match.group():` are not.
            "match", "case" -> next !in "=.,)]:" && line.substringBefore('#').trimEnd().endsWith(":")
            "type" -> Character.isJavaIdentifierStart(next) && line.indexOf('=', end) > 0
            else -> false
        }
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
