package uz.alien.voidide.editor.assist

/**
 * Typing helpers for a phone keyboard, as in a desktop IDE: indentation on
 * Enter, auto-closed brackets and quotes, typing over a closer, removing an
 * empty pair, dedenting with one Backspace. Plain Kotlin, unit-tested on the JVM.
 *
 * Everything is a pure function of (text, cursor) before and after one key.
 */
object EditorAssist {

    /** Two spaces: a phone screen is narrow. Still valid Python, as long as a block is consistent. */
    const val INDENT = "  "

    data class Result(val text: String, val cursor: Int)

    private val PAIRS = mapOf('(' to ')', '[' to ']', '{' to '}')
    private val CLOSERS = PAIRS.values.toSet()
    private val QUOTES = setOf('"', '\'')
    private const val STRING_PREFIXES = "fFrRbBuU"
    /** After these a new line goes one level out. */
    private val DEDENT_AFTER = Regex("""^\s*(return|pass|break|continue|raise)\b.*""")

    /**
     * The keyboard changed [oldText] (cursor [oldCursor], no selection) into
     * [newText] (cursor [newCursor]). If it was one key the editor helps with,
     * returns the improved result; otherwise null (keep the keyboard's edit).
     */
    fun onInput(oldText: String, oldCursor: Int, newText: String, newCursor: Int): Result? {
        val oneCharTyped = newText.length == oldText.length + 1 && newCursor == oldCursor + 1 &&
            newText.regionMatches(0, oldText, 0, oldCursor) &&
            newText.regionMatches(oldCursor + 1, oldText, oldCursor, oldText.length - oldCursor)
        if (oneCharTyped) {
            val ch = newText[oldCursor]
            return if (ch == '\n') afterNewline(oldText, oldCursor) else onChar(oldText, oldCursor, ch)
        }
        val oneCharDeleted = oldCursor > 0 && newText.length == oldText.length - 1 && newCursor == oldCursor - 1 &&
            newText.regionMatches(0, oldText, 0, oldCursor - 1) &&
            newText.regionMatches(oldCursor - 1, oldText, oldCursor, oldText.length - oldCursor)
        if (oneCharDeleted) return onBackspace(oldText, oldCursor)
        return null
    }

    /** [ch] typed at [c] in [text] (before it was inserted). */
    fun onChar(text: String, c: Int, ch: Char): Result? {
        val next = text.getOrNull(c)
        val prev = text.getOrNull(c - 1)

        // Third quote of an empty pair: "" + " -> """|"""
        if (ch in QUOTES && prev == ch && text.getOrNull(c - 2) == ch && text.getOrNull(c - 3) != ch && next != ch) {
            val q = ch.toString()
            return Result(text.substring(0, c) + q + q.repeat(3) + text.substring(c), c + 1)
        }
        // Typing a closer that is already there: step over it.
        if ((ch in CLOSERS || ch in QUOTES) && next == ch) {
            return Result(text, c + 1)
        }
        // The ":" a template put at the end of the line: step over it too.
        if (ch == ':' && next == ':') {
            val lineEnd = text.indexOf('\n', c).let { if (it < 0) text.length else it }
            if (text.substring(c + 1, lineEnd).isBlank()) return Result(text, c + 1)
        }
        val inString = CompletionContext.analyze(text, c).inStringOrComment
        if (inString) return null
        val nextIsFree = next == null || next.isWhitespace() || next in ")]}:,;"
        if (ch in PAIRS && nextIsFree) {
            return Result(text.substring(0, c) + ch + PAIRS.getValue(ch) + text.substring(c), c + 1)
        }
        if (ch in QUOTES && nextIsFree) {
            // Not after a name ("it's" in code is rare; f"..." / r'...' are prefixes).
            val afterName = prev != null && CompletionContext.isIdentifierChar(prev) &&
                !(prev in STRING_PREFIXES && (text.getOrNull(c - 2)?.let { !CompletionContext.isIdentifierChar(it) } ?: true))
            if (!afterName) return Result(text.substring(0, c) + ch + ch + text.substring(c), c + 1)
        }
        return null
    }

    /** Backspace at [c] in [text] (before the character was removed). */
    fun onBackspace(text: String, c: Int): Result? {
        val prev = text.getOrNull(c - 1) ?: return null
        val next = text.getOrNull(c)
        // An empty pair goes as a whole: (|) -> |
        if ((prev in PAIRS && next == PAIRS[prev]) || (prev in QUOTES && next == prev)) {
            return Result(text.removeRange(c - 1, c + 1), c - 1)
        }
        // In the indentation: one level at a time.
        val lineStart = text.lastIndexOf('\n', c - 1) + 1
        val before = text.substring(lineStart, c)
        if (before.length >= 2 && before.all { it == ' ' }) {
            val remove = (before.length - 1) % INDENT.length + 1
            return Result(text.removeRange(c - remove, c), c - remove)
        }
        return null
    }

    /** Only these may follow the cursor for Enter to finish the line ("smart Enter"). */
    private const val LINE_ENDERS = ")]}\"':"

    /**
     * Enter at [c]: the new line gets the indentation of the line above, one
     * level more after ":", one level less after return/pass/break/continue.
     *
     * - Right after an opening bracket, before its arguments (`foo(|a, b)`):
     *   one argument per line and the closer on its own line, at any depth
     *   (see [expandArguments]).
     * - Smart Enter: when only closers are left on the line (`print("hi|")`,
     *   `if ok(x|):`), the line is finished first, so the closers stay on it.
     *   Not inside a triple-quoted string (a new line belongs to the text
     *   there), and not right after "," (the user is splitting the list).
     * - Between an empty pair, `(|)` opens up to three lines.
     * - Inside brackets, a plain break indents the continuation one level.
     */
    fun afterNewline(text: String, c: Int): Result {
        expandArguments(text, c)?.let { return it }

        val lineStart = text.lastIndexOf('\n', c - 1) + 1
        val lineEnd = text.indexOf('\n', c).let { if (it < 0) text.length else it }
        val base = text.substring(lineStart, lineEnd).takeWhile { it == ' ' || it == '\t' }
        val prev = text.getOrNull(c - 1)
        val next = text.getOrNull(c)
        if (prev in PAIRS && next != null && PAIRS[prev] == next) {
            // (|) -> (\n  |\n)
            val inner = base + INDENT
            return Result(text.substring(0, c) + "\n" + inner + "\n" + base + text.substring(c), c + 1 + inner.length)
        }

        val context = CompletionContext.analyze(text, c)
        val rest = text.substring(c, lineEnd).trimEnd()
        val lastBefore = text.substring(lineStart, c).trimEnd().lastOrNull()
        val finishLine = rest.isNotEmpty() && rest.all { it in LINE_ENDERS } &&
            lastBefore != ',' && !context.inTripleString
        val splitAt = if (finishLine) lineEnd else c
        val code = text.substring(lineStart, splitAt).trimEnd()
        val continuation = !finishLine && context.inBrackets && !context.inStringOrComment
        val indent = when {
            code.endsWith(':') && !code.trimStart().startsWith('#') -> base + INDENT
            DEDENT_AFTER.matches(code) -> base.dropLast(INDENT.length)
            // "foo(a,|b)": the rest goes on a continuation line, one level in.
            continuation -> base + INDENT
            else -> base
        }
        // A continuation line: no spaces left at the end of the line or the start of the next.
        val before = if (continuation) text.substring(0, splitAt).trimEnd(' ') else text.substring(0, splitAt)
        val after = if (continuation) text.substring(splitAt).trimStart(' ') else text.substring(splitAt)
        return Result(before + "\n" + indent + after, before.length + 1 + indent.length)
    }

    /**
     * `foo(|a, g(b, c), "x, y")` + Enter ->
     *
     *     foo(
     *       a,
     *       g(b, c),
     *       "x, y"
     *     )
     *
     * Splits only at the top-level commas of the bracket just before the
     * cursor (not inside nested brackets or strings), indents from the line
     * the bracket is on, and keeps what follows the closer (`):` in an `if`).
     * Null when that does not apply: no opener before the cursor, an empty
     * pair, a comment, or a bracket that does not close on this line.
     */
    fun expandArguments(text: String, c: Int): Result? {
        val opener = text.getOrNull(c - 1) ?: return null
        val closer = PAIRS[opener] ?: return null
        if (CompletionContext.analyze(text, c - 1).inStringOrComment) return null
        val lineStart = text.lastIndexOf('\n', c - 1) + 1
        val lineEnd = text.indexOf('\n', c).let { if (it < 0) text.length else it }

        val stack = ArrayList<Char>()
        val commas = ArrayList<Int>()
        var close = -1
        var i = c
        scan@ while (i < lineEnd) {
            val ch = text[i]
            when {
                ch == '#' -> return null
                ch == '"' || ch == '\'' -> {
                    val triple = text.startsWith("$ch$ch$ch", i)
                    val quote = if (triple) "$ch$ch$ch" else "$ch"
                    var j = i + quote.length
                    while (j < lineEnd && !text.startsWith(quote, j)) j += if (text[j] == '\\') 2 else 1
                    if (j >= lineEnd) return null   // the string does not end on this line
                    i = j + quote.length
                    continue@scan
                }
                ch in PAIRS -> stack.add(PAIRS.getValue(ch))
                ch in CLOSERS -> {
                    if (stack.isEmpty()) {
                        if (ch != closer) return null
                        close = i
                        break@scan
                    }
                    if (stack.removeAt(stack.lastIndex) != ch) return null
                }
                ch == ',' && stack.isEmpty() -> commas.add(i)
            }
            i++
        }
        if (close < 0) return null
        if (text.substring(c, close).isBlank()) return null   // empty pair: the caller opens it

        val parts = ArrayList<String>()
        var from = c
        for (comma in commas) {
            parts.add(text.substring(from, comma).trim())
            from = comma + 1
        }
        val last = text.substring(from, close).trim()
        val trailingComma = last.isEmpty() && parts.isNotEmpty()
        if (!trailingComma) parts.add(last)

        val base = text.substring(lineStart, lineEnd).takeWhile { it == ' ' || it == '\t' }
        val inner = base + INDENT
        val body = parts.mapIndexed { n, p -> inner + p + if (n < parts.lastIndex || trailingComma) "," else "" }
        val expanded = "\n" + body.joinToString("\n") + "\n" + base
        return Result(text.substring(0, c) + expanded + text.substring(close), c + 1 + inner.length)
    }
}
