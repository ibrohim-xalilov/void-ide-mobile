package uz.alien.voidide.editor.core

/**
 * Undo and redo. Every change is recorded as "at [Edit.start], [Edit.removed]
 * became [Edit.inserted]"; typing that continues within a short time (also the
 * keyboard re-writing the word it composes) joins one step, so Undo takes back
 * a word or a burst of typing, not a single letter. A new line, a jump elsewhere
 * or a pause starts a new step.
 */
class EditHistory(private val mergeWindowMs: Long = 1_500, private val maxSteps: Int = 300) {

    data class Edit(
        val start: Int,
        val removed: String,
        val inserted: String,
        val selectionBefore: Pair<Int, Int>,
        val selectionAfter: Pair<Int, Int>,
    )

    /** One undo step: edits in the order they happened. */
    class Step internal constructor(val edits: MutableList<Edit>, var time: Long)

    /** Applies a replacement to the document: replace [start, end) with text. */
    fun interface Document {
        fun replace(start: Int, end: Int, text: String)
    }

    private val undo = ArrayDeque<Step>()
    private val redo = ArrayDeque<Step>()

    val canUndo: Boolean get() = undo.isNotEmpty()
    val canRedo: Boolean get() = redo.isNotEmpty()

    fun record(edit: Edit, now: Long) {
        if (edit.removed == edit.inserted) return
        redo.clear()
        val last = undo.lastOrNull()
        if (last != null && joins(last, edit, now)) {
            last.edits += edit
            last.time = now
            return
        }
        undo.addLast(Step(mutableListOf(edit), now))
        while (undo.size > maxSteps) undo.removeFirst()
    }

    /** Takes back the last step; returns the selection to restore, or null if there was none. */
    fun undo(doc: Document): Pair<Int, Int>? {
        val step = undo.removeLastOrNull() ?: return null
        for (e in step.edits.asReversed()) doc.replace(e.start, e.start + e.inserted.length, e.removed)
        redo.addLast(step)
        return step.edits.first().selectionBefore
    }

    fun redo(doc: Document): Pair<Int, Int>? {
        val step = redo.removeLastOrNull() ?: return null
        for (e in step.edits) doc.replace(e.start, e.start + e.removed.length, e.inserted)
        undo.addLast(step)
        return step.edits.last().selectionAfter
    }

    private companion object {
        /** Faster than anyone types: an edit this soon after the previous one is the app's help. */
        const val FOLLOW_UP_MS = 80L
    }

    /** A new document (another file): no undo into the previous one. */
    fun clear() {
        undo.clear()
        redo.clear()
    }

    private fun joins(step: Step, edit: Edit, now: Long): Boolean {
        if (now - step.time > mergeWindowMs) return false
        // The app's own follow-up right after an edit (Enter's indentation, a closing bracket)
        // belongs to it: one Undo takes both back.
        if (now - step.time <= FOLLOW_UP_MS) return true
        if ('\n' in edit.inserted || '\n' in edit.removed) return false
        val last = step.edits.last()
        if ('\n' in last.inserted) return false
        val lastEnd = last.start + last.inserted.length
        // Typing on at the end of the previous edit, the keyboard rewriting what it just
        // wrote, or Backspace eating the text right before it.
        return edit.start in last.start..lastEnd || edit.start + edit.removed.length == last.start
    }
}
