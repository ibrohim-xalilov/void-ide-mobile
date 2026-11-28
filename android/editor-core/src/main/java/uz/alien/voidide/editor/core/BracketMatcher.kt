package uz.alien.voidide.editor.core

/**
 * The bracket pair at the cursor, for highlighting: `(`, `[` or `{` right after
 * or right before the cursor and its partner, possibly on another line. Only
 * code counts: brackets inside strings and comments are skipped (the lexer's
 * Punctuation tokens are the real ones).
 */
object BracketMatcher {

    /** A position: line and offset in it. */
    data class Pos(val line: Int, val offset: Int)

    private const val OPEN = "([{"
    private const val CLOSE = ")]}"

    /**
     * The pair touching the cursor at ([line], [offset]), or null. The bracket before the
     * cursor wins (it is the one just typed or just passed).
     */
    fun find(lines: List<String>, tokens: (Int) -> List<PythonLexer.Token>, line: Int, offset: Int): Pair<Pos, Pos>? {
        val candidates = listOf(offset - 1, offset)
        for (at in candidates) {
            if (at < 0 || at >= lines[line].length) continue
            val c = lines[line][at]
            if (c !in OPEN && c !in CLOSE) continue
            if (!isCode(tokens(line), at)) continue
            val partner = if (c in OPEN) forward(lines, tokens, line, at, c) else backward(lines, tokens, line, at, c)
            if (partner != null) return Pos(line, at) to partner
        }
        return null
    }

    private fun isCode(tokens: List<PythonLexer.Token>, at: Int) =
        tokens.any { it.kind == PythonLexer.Kind.Punctuation && at >= it.start && at < it.end }

    private fun forward(lines: List<String>, tokens: (Int) -> List<PythonLexer.Token>, line: Int, at: Int, open: Char): Pos? {
        val close = CLOSE[OPEN.indexOf(open)]
        var depth = 0
        for (l in line until minOf(lines.size, line + MAX_LINES)) {
            for (t in tokens(l)) {
                if (t.kind != PythonLexer.Kind.Punctuation || (l == line && t.start < at)) continue
                when (lines[l][t.start]) {
                    open -> depth++
                    close -> if (--depth == 0) return Pos(l, t.start)
                }
            }
        }
        return null
    }

    private fun backward(lines: List<String>, tokens: (Int) -> List<PythonLexer.Token>, line: Int, at: Int, close: Char): Pos? {
        val open = OPEN[CLOSE.indexOf(close)]
        var depth = 0
        for (l in line downTo maxOf(0, line - MAX_LINES)) {
            for (t in tokens(l).asReversed()) {
                if (t.kind != PythonLexer.Kind.Punctuation || (l == line && t.start > at)) continue
                when (lines[l][t.start]) {
                    close -> depth++
                    open -> if (--depth == 0) return Pos(l, t.start)
                }
            }
        }
        return null
    }

    /** How far to look (lines): a learner's call never spans more; keeps it instant. */
    private const val MAX_LINES = 500
}
