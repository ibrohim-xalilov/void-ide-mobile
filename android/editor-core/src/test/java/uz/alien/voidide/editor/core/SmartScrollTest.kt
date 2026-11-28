package uz.alien.voidide.editor.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import uz.alien.voidide.editor.core.SmartScroll.Cause

/** A 400 px view, 10 px characters: comfort margin 60 px at each side. */
class SmartScrollTest {

    private fun h(scrollX: Float, cursorX: Float, cause: Cause = Cause.Edit, indentX: Float = 0f, lineChanged: Boolean = false) =
        SmartScroll.horizontal(400f, scrollX, cursorX, indentX, 10f, cause, lineChanged)

    @Test
    fun noMoveInsideTheComfortZone() {
        assertNull(h(0f, 100f))
        assertNull(h(0f, 330f))
        assertNull(h(500f, 700f))
    }

    @Test
    fun typingPastTheRightEdgeMovesOnceAndFar() {
        val target = h(0f, 350f)!!
        assertEquals(190f, target)                         // cursor now at 40% of the view
        // The next characters do not move it again for a long while.
        for (x in 360..530 step 10) assertNull("x=$x", h(target, x.toFloat()))
    }

    @Test
    fun backToTheLeftEdgeWhenTheCursorFitsThere() {
        // Enter or Home on a scrolled view: the new line starts at the left.
        assertEquals(0f, h(300f, 40f, lineChanged = true))
        // Moving up to a short line.
        assertEquals(0f, h(300f, 120f, Cause.Navigate, lineChanged = true))
        // Backspacing towards the start on the same line.
        assertEquals(0f, h(200f, 250f))
        // Already at the left: nothing to do.
        assertNull(h(0f, 40f, lineChanged = true))
    }

    @Test
    fun goingLeftOnALongLineShowsWhereItsCodeStarts() {
        // Deep indentation at 480, cursor at 600: the indentation start fits, show it.
        assertEquals(470f, h(700f, 600f, indentX = 480f))
        // The code start is too far left to fit with the cursor: cursor at one third.
        assertEquals(600f - 400f / 3, h(900f, 600f, indentX = 0f)!!, 0.01f)
    }

    @Test
    fun movingTheCursorToALineEndDoesNotOpenBlankSpace() {
        // End key on a 500 px line: the line's end lands near the right edge, not at 40%.
        val target = SmartScroll.horizontal(400f, 0f, 500f, 0f, 10f, Cause.Navigate, lineChanged = false, lineEndX = 500f)!!
        assertEquals(120f, target)
        // Typing at the same place still makes room to type on.
        assertEquals(340f, SmartScroll.horizontal(400f, 0f, 500f, 0f, 10f, Cause.Edit, lineChanged = false, lineEndX = 500f))
    }

    @Test
    fun theUsersOwnScrollingAndTapsAreLeftAlone() {
        assertNull(h(300f, 40f, Cause.Tap, lineChanged = true))
        assertNull(h(0f, 900f, Cause.Tap))
    }

    @Test
    fun verticalKeepsTwoRowsOfContext() {
        // 10 visible rows starting at row 20.
        assertNull(SmartScroll.vertical(10, 20, 25, 100, Cause.Edit))
        assertEquals(21, SmartScroll.vertical(10, 20, 28, 100, Cause.Edit))   // Enter near the keyboard
        assertEquals(13, SmartScroll.vertical(10, 20, 15, 100, Cause.Navigate))
        assertEquals(0, SmartScroll.vertical(10, 5, 1, 100, Cause.Edit))
        assertNull(SmartScroll.vertical(10, 20, 29, 100, Cause.Tap))
        // A tiny view (keyboard open on a small phone) keeps less context.
        assertNull(SmartScroll.vertical(3, 18, 20, 100, Cause.Edit))   // bottom row is fine
        assertEquals(19, SmartScroll.vertical(3, 18, 21, 100, Cause.Edit))
    }
}
