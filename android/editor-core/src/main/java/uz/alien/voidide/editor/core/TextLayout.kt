package uz.alien.voidide.editor.core

/** How wide a character is drawn (px); the view measures with its Paint, tests use [Cells]. */
fun interface CharWidth {
    fun of(codePoint: Int): Float
}

/** Terminal-like cells: 1 per character, 2 for wide (CJK, emoji), 0 for joining marks. */
object Cells : CharWidth {
    override fun of(codePoint: Int): Float = when {
        codePoint == 0x200D || codePoint in 0xFE00..0xFE0F || codePoint in 0x0300..0x036F -> 0f
        Character.getType(codePoint) == Character.NON_SPACING_MARK.toInt() -> 0f
        codePoint in 0x1100..0x115F || codePoint in 0x2E80..0xA4CF || codePoint in 0xAC00..0xD7A3 ||
            codePoint in 0xF900..0xFAFF || codePoint in 0xFE30..0xFE4F || codePoint in 0xFF00..0xFF60 ||
            codePoint in 0xFFE0..0xFFE6 || codePoint in 0x1F000..0x1FAFF || codePoint in 0x20000..0x3FFFD -> 2f
        else -> 1f
    }
}

/**
 * Splitting a long line into screen rows ("word wrap" mode). A row breaks after a
 * space or `,;([{`, or before `.`, never inside a word if it can help; the rest of
 * the line continues one indent level deeper than the line itself ("hanging
 * indent"), so it is never mistaken for a new statement.
 */
object LineWrap {

    /** Characters [start, end) of the line on one screen row, drawn from x = [indent]. */
    data class Row(val start: Int, val end: Int, val indent: Float)

    fun rows(line: String, maxWidth: Float, width: CharWidth, indentUnit: Float): List<Row> {
        if (line.isEmpty() || maxWidth <= 0f) return listOf(Row(0, line.length, 0f))
        val lead = line.length - line.trimStart(' ').length
        val hanging = minOf(lead * width.of(' '.code) + indentUnit, maxWidth / 2)
        val rows = ArrayList<Row>()
        var start = 0
        var indent = 0f
        while (start < line.length) {
            val available = maxWidth - indent
            var x = 0f
            var i = start
            var overflow = -1
            while (i < line.length) {
                val cp = line.codePointAt(i)
                val w = width.of(cp)
                if (x + w > available && w > 0f && i > start) { overflow = i; break }
                x += w
                i += Character.charCount(cp)
            }
            if (overflow < 0) {
                rows += Row(start, line.length, indent)
                break
            }
            val breakAt = breakBefore(line, start, overflow, minChars = ((overflow - start) * 3) / 10)
            var next = breakAt
            while (next < line.length && line[next] == ' ') next++   // spaces stay at the end of the row
            rows += Row(start, next, indent)
            start = next
            indent = hanging
        }
        return rows
    }

    /** The best place in (start, limit] to end a row; [limit] itself if there is none. */
    private fun breakBefore(line: String, start: Int, limit: Int, minChars: Int): Int {
        var b = limit
        while (b > start + maxOf(minChars, 1)) {
            val before = line[b - 1]
            val at = line[b]
            if (before == ' ' || before in ",;([{" || (at == '.' && before != '.') || at == ' ') return b
            b--
        }
        // No good place: break at the limit, but never between a surrogate pair or before a joining mark.
        var hard = limit
        while (hard > start + 1 && (Character.isLowSurrogate(line[hard]) || Cells.of(line.codePointAt(hard)) == 0f)) hard--
        return hard
    }
}

/**
 * The document as screen rows, in either mode: one row per line (horizontal
 * scroll) or wrapped rows. Maps text positions to row/x and back (taps).
 */
class TextLayout(private val width: CharWidth, private val indentUnit: Float) {

    var wrap: Boolean = false
        private set
    private var maxWidth = 0f
    private var lines: List<String> = emptyList()
    private var rowsOf: List<List<LineWrap.Row>> = emptyList()
    /** First screen row of each line. */
    private var firstRow: IntArray = IntArray(0)

    val rowCount: Int get() = if (firstRow.isEmpty()) 0 else firstRow.last() + rowsOf.last().size
    val lineCount: Int get() = lines.size

    /** Re-lays out [lines]; only lines whose text changed are wrapped again. */
    fun update(lines: List<String>, wrap: Boolean, maxWidth: Float) {
        val sameSettings = wrap == this.wrap && maxWidth == this.maxWidth
        val cache = if (sameSettings) this.lines.zip(rowsOf).toMap() else emptyMap()
        this.wrap = wrap
        this.maxWidth = maxWidth
        this.lines = lines.toList()
        rowsOf = lines.map { text ->
            if (!wrap) listOf(LineWrap.Row(0, text.length, 0f))
            else cache[text] ?: LineWrap.rows(text, maxWidth, width, indentUnit)
        }
        firstRow = IntArray(lines.size)
        var row = 0
        for (i in lines.indices) {
            firstRow[i] = row
            row += rowsOf[i].size
        }
    }

    /** The screen row of [offset] in [line]; at a wrap point the position belongs to the next row. */
    fun rowOf(line: Int, offset: Int): Int {
        val rows = rowsOf[line]
        val k = rows.indexOfLast { offset >= it.start }.coerceAtLeast(0)
        return firstRow[line] + k
    }

    /** The line a screen row belongs to, and that row's piece. */
    fun lineOfRow(row: Int): Pair<Int, LineWrap.Row> {
        var lo = 0
        var hi = firstRow.size - 1
        while (lo < hi) {
            val mid = (lo + hi + 1) / 2
            if (firstRow[mid] <= row) lo = mid else hi = mid - 1
        }
        return lo to rowsOf[lo][row - firstRow[lo]]
    }

    /** Distance from the left of the text area to [offset] in [line]. */
    fun xOf(line: Int, offset: Int): Float {
        val row = rowsOf[line][rowOf(line, offset) - firstRow[line]]
        return row.indent + widthOf(lines[line], row.start, offset)
    }

    /** The x where [line]'s text starts after its indentation (for scrolling). */
    fun indentX(line: Int): Float {
        val text = lines[line]
        return widthOf(text, 0, text.length - text.trimStart(' ').length)
    }

    /** The text position nearest to (row, x): for taps. */
    fun offsetAt(row: Int, x: Float): Pair<Int, Int> {
        val (line, piece) = lineOfRow(row.coerceIn(0, rowCount - 1))
        val text = lines[line]
        var pos = piece.start
        var left = piece.indent
        // The last row of a line ends after its last character; earlier rows before their break.
        val end = if (piece.end == text.length) text.length else piece.end
        while (pos < end) {
            val cp = text.codePointAt(pos)
            val w = width.of(cp)
            if (x < left + w / 2) break
            left += w
            pos += Character.charCount(cp)
        }
        // A wrapped row's trailing spaces: the cursor stays before the next row's first character.
        if (pos == piece.end && piece.end < text.length) pos = (pos - 1).coerceAtLeast(piece.start)
        return line to pos
    }

    private fun widthOf(text: String, start: Int, end: Int): Float {
        var x = 0f
        var i = start
        while (i < end && i < text.length) {
            val cp = text.codePointAt(i)
            x += width.of(cp)
            i += Character.charCount(cp)
        }
        return x
    }
}
