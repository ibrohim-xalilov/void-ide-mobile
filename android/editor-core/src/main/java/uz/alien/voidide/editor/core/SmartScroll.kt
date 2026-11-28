package uz.alien.voidide.editor.core

/**
 * Where the view should scroll so the cursor stays comfortable to work at,
 * without moving all the time:
 *
 * - inside a comfort zone (not too close to an edge) nothing moves;
 * - leaving it, the view moves once, far enough that typing on does not move it
 *   again at the next character;
 * - when the cursor goes to another line (or back near the start) and fits with
 *   the view at the left edge, the view returns there, so indentation is visible;
 * - the user's own scrolling is never undone: only typing and cursor keys
 *   (or a move to another line) scroll automatically.
 *
 * Pure: positions in px, results are targets the view animates to.
 */
object SmartScroll {

    enum class Cause {
        /** Typing, Backspace, paste, a picked suggestion. */
        Edit,
        /** Arrow keys, symbol-bar arrows, jumping to an error. */
        Navigate,
        /** The user tapped the text: the cursor is where they look, never scroll for it. */
        Tap,
    }

    /** Comfort margin at each side: 15% of the view, at least 3 characters. */
    fun margin(viewWidth: Float, charWidth: Float): Float = maxOf(viewWidth * 0.15f, 3 * charWidth)

    /**
     * New horizontal scroll (px) or null to stay.
     * [cursorX] and [indentX] are measured from the start of the text, [lineChanged] says the
     * cursor came from another line.
     */
    fun horizontal(
        viewWidth: Float,
        scrollX: Float,
        cursorX: Float,
        indentX: Float,
        charWidth: Float,
        cause: Cause,
        lineChanged: Boolean,
        /** Where the cursor's line ends: moving the cursor never scrolls past it into blank space. */
        lineEndX: Float = Float.MAX_VALUE,
    ): Float? {
        if (cause == Cause.Tap || viewWidth <= 0f) return null
        val margin = margin(viewWidth, charWidth)
        // Fits with the view at the very left: go (or stay) there.
        if (cursorX <= viewWidth - margin && (lineChanged || cursorX < scrollX + margin)) {
            return if (scrollX != 0f) 0f else null
        }
        val left = scrollX + margin
        val right = scrollX + viewWidth - margin
        if (cursorX in left..right) return null
        val target = if (cursorX > right) {
            // Typing goes right: put the cursor at 40%, leaving most of the view to type into.
            cursorX - viewWidth * 0.4f
        } else {
            // Going left: cursor at 1/3, or show where the line's code starts if that fits too.
            val showIndent = (indentX - charWidth).coerceAtLeast(0f)
            if (indentX < cursorX && cursorX - showIndent <= viewWidth - margin) showIndent else cursorX - viewWidth / 3
        }
        // Typing needs room to the right; a moved cursor only needs its line visible to the end.
        val capped = if (cause == Cause.Navigate) minOf(target, lineEndX + 2 * charWidth - viewWidth) else target
        val clamped = capped.coerceAtLeast(0f)
        return if (clamped == scrollX) null else clamped
    }

    /**
     * New first visible row or null to stay: the cursor row keeps [marginRows] rows of
     * context above and below (fewer in a tiny view), e.g. above the keyboard.
     */
    fun vertical(visibleRows: Int, firstRow: Int, cursorRow: Int, rowCount: Int, cause: Cause, marginRows: Int = 2): Int? {
        if (cause == Cause.Tap || visibleRows <= 0) return null
        val margin = minOf(marginRows, (visibleRows - 1) / 3)
        val maxFirst = maxOf(0, rowCount - visibleRows)
        val target = when {
            cursorRow < firstRow + margin -> cursorRow - margin
            cursorRow > firstRow + visibleRows - 1 - margin -> cursorRow + margin - visibleRows + 1
            else -> return null
        }.coerceIn(0, maxOf(maxFirst, firstRow))
        return if (target == firstRow) null else target
    }
}
