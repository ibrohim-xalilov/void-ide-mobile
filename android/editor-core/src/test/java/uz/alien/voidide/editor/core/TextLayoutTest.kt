package uz.alien.voidide.editor.core

import org.junit.Assert.assertEquals
import org.junit.Test

class TextLayoutTest {

    /** Rows as text, the continuation ones prefixed with their indent in cells. */
    private fun wrap(line: String, width: Int): List<String> =
        LineWrap.rows(line, width.toFloat(), Cells, indentUnit = 2f).map { r ->
            " ".repeat(r.indent.toInt()) + line.substring(r.start, r.end)
        }

    @Test
    fun shortLinesStayWhole() {
        assertEquals(listOf("print(1)"), wrap("print(1)", 20))
        assertEquals(listOf(""), wrap("", 20))
    }

    @Test
    fun breaksAfterSpacesAndCommasWithAHangingIndent() {
        assertEquals(
            listOf(
                "  return {\"hello\": ",
                "    \"API\", \"docs\": ",
                "    \"/docs\"}",
            ),
            wrap("  return {\"hello\": \"API\", \"docs\": \"/docs\"}", 22),
        )
    }

    @Test
    fun breaksBeforeAMethodCallInAChain() {
        assertEquals(listOf("natija = matn.strip()", "  .upper()"), wrap("natija = matn.strip().upper()", 22))
    }

    @Test
    fun aLongWordIsCutOnlyWhenThereIsNoBetterPlace() {
        // The word moves to its own row first; only then is it cut.
        assertEquals(listOf("x = ", "  aaaaaaaaaa", "  aaaaaaaaaa", "  aa"), wrap("x = aaaaaaaaaaaaaaaaaaaaaa", 12))
    }

    @Test
    fun wideCharactersAndEmojiAreNeverSplit() {
        // 😀 is a surrogate pair, 2 cells wide.
        val rows = LineWrap.rows("ab😀😀cd", 5f, Cells, 2f)
        for (r in rows) {
            val text = "ab😀😀cd"
            assertEquals(false, Character.isLowSurrogate(text[r.start]))
        }
    }

    @Test
    fun theHangingIndentNeverTakesMoreThanHalfTheWidth() {
        val deep = " ".repeat(16) + "x = 1 + 2 + 3 + 4"
        val rows = LineWrap.rows(deep, 24f, Cells, 2f)
        assertEquals(12f, rows[1].indent)
    }

    @Test
    fun positionsAndTapsInBothModes() {
        val layout = TextLayout(Cells, indentUnit = 2f)
        val lines = listOf("if x:", "  print(\"this would wrap and break\")", "y = 1")
        layout.update(lines, wrap = false, maxWidth = 20f)
        assertEquals(3, layout.rowCount)
        assertEquals(8f, layout.xOf(1, 8))
        assertEquals(1 to 8, layout.offsetAt(1, 8.2f))
        assertEquals(1 to 9, layout.offsetAt(1, 8.6f))   // nearer the next boundary
        assertEquals(2f, layout.indentX(1))

        layout.update(lines, wrap = true, maxWidth = 20f)
        assertEquals(4, layout.rowCount)                  // line 1 takes two rows
        assertEquals(1, layout.rowOf(1, 0))
        assertEquals(2, layout.rowOf(1, 25))
        assertEquals(3, layout.rowOf(2, 0))
        val (line, piece) = layout.lineOfRow(2)
        assertEquals(1, line)
        assertEquals(4f, piece.indent)                    // hanging: 2 spaces + one level
        // x of the first character of the continuation row: its hanging indent.
        assertEquals(4f, layout.xOf(1, piece.start))
        // A tap at the left of the continuation row lands on its first character.
        assertEquals(1 to piece.start, layout.offsetAt(2, 0f))
        // A tap past the end of a wrapped row stays on that row.
        assertEquals(1, layout.rowOf(1, layout.offsetAt(1, 99f).second))
    }
}
