package uz.alien.voidide.editor.view

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Typeface
import android.icu.text.BreakIterator
import android.os.SystemClock
import android.text.Editable
import android.text.Selection
import android.text.SpanWatcher
import android.text.Spannable
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.TextWatcher
import android.util.TypedValue
import android.view.GestureDetector
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.view.View
import android.view.inputmethod.BaseInputConnection
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import android.view.inputmethod.InputMethodManager
import android.widget.OverScroller
import androidx.core.graphics.withClip
import androidx.core.graphics.withScale
import uz.alien.voidide.editor.core.BracketMatcher
import uz.alien.voidide.editor.core.CharWidth
import uz.alien.voidide.editor.core.EditHistory
import uz.alien.voidide.editor.core.HighlightCache
import uz.alien.voidide.editor.core.Language
import uz.alien.voidide.editor.core.Token
import uz.alien.voidide.editor.core.TokenKind
import uz.alien.voidide.editor.core.SmartScroll
import uz.alien.voidide.editor.core.TextLayout
import uz.alien.voidide.editor.theme.EditorTheme
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

/**
 * Void IDE's own code editor view.
 *
 * - Shows code: colours from the [language]'s lexer, line numbers, two modes: one row per
 *   line with horizontal scrolling ([wrap] = false, the default) or word wrap with
 *   a hanging indent.
 * - Edits it: the keyboard works on [buffer] through [CodeInput] (composition as
 *   in any Android field), hardware keys, cursor and selection with handles, a
 *   cut/copy/paste menu, undo/redo ([EditHistory]), the bracket pair at the cursor.
 * - Scrolls smartly ([SmartScroll]): typing and cursor keys keep the cursor
 *   comfortable, taps and the user's own scrolling are never undone.
 *
 * Language help (pairs, indentation, suggestions) is not here: the app reacts
 * to [Listener.onChanged] and edits back through [replace].
 */
class CodeView(context: Context) : View(context) {

    /** Told about every change by the user (keyboard, touch, undo), once per batch. */
    fun interface Listener {
        fun onChanged(view: CodeView, textChanged: Boolean)
    }

    var listener: Listener? = null

    var theme: EditorTheme = EditorTheme.VOID_DARK
        set(value) { field = value; invalidate() }

    var wrap: Boolean = false
        set(value) { if (field != value) { field = value; relayout() } }

    /** The file's language: its colours and bracket matching ([Language.Plain]: plain text). */
    var language: Language = Language.Python
        set(value) {
            if (field == value) return
            field = value
            highlight = value.lexer?.let { HighlightCache(it) }
            highlight?.update(lines)
            invalidate()
        }

    /** A Python file: the debugger and ty's help are for these only. */
    val python: Boolean get() = language == Language.Python

    /** Text size in sp; pinch changes it within [MIN_SP]..[MAX_SP]. */
    var textSizeSp: Float = 13f
        set(value) { val v = value.coerceIn(MIN_SP, MAX_SP); if (v != field) { field = v; relayout() } }

    /** Called when the text size changes by pinching (to remember it). */
    var onTextSizeChanged: ((Float) -> Unit)? = null

    // --- Document ------------------------------------------------------------------

    /** The text, with the selection and the keyboard's composing region as spans. */
    internal val buffer: Editable = SpannableStringBuilder()
    private var lines: List<String> = listOf("")
    private var lineStarts = IntArray(1)
    private var highlight: HighlightCache<*>? = language.lexer?.let { HighlightCache(it) }
    private val history = EditHistory()

    val text: String get() = buffer.toString()
    val selectionStart: Int get() = Selection.getSelectionStart(buffer).coerceAtLeast(0)
    val selectionEnd: Int get() = Selection.getSelectionEnd(buffer).coerceAtLeast(0)
    /** The keyboard is in the middle of a word (its text is provisional). */
    val isComposing: Boolean get() = BaseInputConnection.getComposingSpanStart(buffer) >= 0

    val canUndo: Boolean get() = history.canUndo
    val canRedo: Boolean get() = history.canRedo

    // --- Change tracking -----------------------------------------------------------

    private var batch = 0
    private var textChanged = false
    private var selectionMoved = false
    private var silent = false          // changes made by setText: not reported, not recorded
    private var replaying = false       // undo/redo: not recorded again
    private var nextCause = SmartScroll.Cause.Edit
    private var removedText = ""
    private var selectionBeforeEdit = 0 to 0
    private var lastCursorLine = 0
    /** Up/down keep the column the cursor came from, even across short lines. */
    private var goalX: Float? = null

    private val watcher = object : TextWatcher, SpanWatcher {
        override fun beforeTextChanged(s: CharSequence, start: Int, count: Int, after: Int) {
            removedText = s.subSequence(start, start + count).toString()
            selectionBeforeEdit = selectionStart to selectionEnd
        }

        override fun onTextChanged(s: CharSequence, start: Int, before: Int, count: Int) {
            if (marks.isNotEmpty()) marks = shiftMarks(marks, start, before, count)
            if (breakpoints.isNotEmpty() && !silent) shiftBreakpoints(start, removedText, s.subSequence(start, start + count))
            if (!silent && !replaying) {
                val inserted = s.subSequence(start, start + count).toString()
                val after = start + count
                history.record(EditHistory.Edit(start, removedText, inserted, selectionBeforeEdit, after to after), SystemClock.uptimeMillis())
            }
        }

        override fun afterTextChanged(s: Editable) {
            // Lines follow the text at once: the keyboard may let a frame be drawn in the middle
            // of its batch, and the cursor must not be placed with the old lines (it would jump).
            rebuildLines()
            textChanged = true
            if (batch == 0) flush()
        }

        override fun onSpanAdded(text: Spannable, what: Any, start: Int, end: Int) = spanMoved(what)
        override fun onSpanRemoved(text: Spannable, what: Any, start: Int, end: Int) = spanMoved(what)
        override fun onSpanChanged(text: Spannable, what: Any, ostart: Int, oend: Int, nstart: Int, nend: Int) = spanMoved(what)

        private fun spanMoved(what: Any) {
            if (what === Selection.SELECTION_START || what === Selection.SELECTION_END) {
                selectionMoved = true
                if (batch == 0) flush()
            } else {
                invalidate()   // e.g. the keyboard's composing underline moved
            }
        }
    }

    init {
        isFocusable = true
        isFocusableInTouchMode = true
        // Inclusive at both ends: the watcher keeps covering the whole text as it grows.
        buffer.setSpan(watcher, 0, 0, Spanned.SPAN_INCLUSIVE_INCLUSIVE)
        Selection.setSelection(buffer, 0)
        // The one empty line it starts with is lexed too: an empty file (setText("") changes
        // nothing, so no edit would do it) must draw
        highlight?.update(lines)
    }

    /** A line's tokens, or none for plain text. */
    private fun tokens(line: Int): List<Token> = highlight?.tokens(line) ?: emptyList()

    private fun rebuildLines() {
        lines = buffer.toString().split('\n')
        lineStarts = IntArray(lines.size).also { starts ->
            var at = 0
            for (i in lines.indices) { starts[i] = at; at += lines[i].length + 1 }
        }
        highlight?.update(lines)
        relayout()
    }

    /** While typing the cursor stays solid; it blinks again after a pause. */
    private fun restartBlink() {
        blinkOn = true
        removeCallbacks(blink)
        if (hasFocus()) postDelayed(blink, BLINK_MS)
    }

    internal fun beginBatch() {
        batch++
    }

    internal fun endBatch() {
        if (batch > 0 && --batch == 0) flush()
    }

    /** One change (or a batch of them) is complete: lay out, report, scroll, tell the keyboard. */
    private fun flush() {
        val changed = textChanged
        val moved = selectionMoved
        textChanged = false
        selectionMoved = false
        if (!changed && !moved) return
        if (changed || moved) {
            restartBlink()
            if (changed) {
                insertionHandle = false
                menu.dismiss()
                valueCard.dismiss()
                // Typing changes what is wrong: the old errors leave the card (the signature stays).
                card.setProblems(emptyList())
                refreshCard()
            }
            reportSelectionToKeyboard()
            val (line, offset) = position(selectionEnd)
            if (!silent) reveal(line, offset, if (changed) SmartScroll.Cause.Edit else nextCause, lineChanged = line != lastCursorLine)
            lastCursorLine = line
            nextCause = SmartScroll.Cause.Edit
            invalidate()
            if (!silent) listener?.onChanged(this, changed)
        }
    }

    // --- Public editing ------------------------------------------------------------

    /** Another document: no undo into the previous one, the keyboard starts over. */
    fun setText(text: String, cursor: Int = 0) {
        silent = true
        try {
            buffer.replace(0, buffer.length, text)
            Selection.setSelection(buffer, cursor.coerceIn(0, buffer.length))
        } finally {
            silent = false
        }
        history.clear()
        scrollXpx = 0f
        scrollYpx = 0f
        lastCursorLine = position(cursor.coerceIn(0, buffer.length)).first
        imm()?.restartInput(this)
        invalidate()
    }

    /** Replaces [start, end) with [text] as one undoable change (the app's help, a picked suggestion). */
    fun replace(start: Int, end: Int, text: String, cursor: Int = start + text.length) {
        nextCause = SmartScroll.Cause.Edit
        // The keyboard was composing a word: that word is final now, and the keyboard must
        // start again from the new text (it would otherwise rewrite stale letters).
        val composing = isComposing
        if (composing) BaseInputConnection.removeComposingSpans(buffer)
        beginBatch()
        try {
            buffer.replace(start, end, text)
            Selection.setSelection(buffer, cursor.coerceIn(0, buffer.length))
        } finally {
            endBatch()
        }
        if (composing) imm()?.restartInput(this)
    }

    fun setSelection(start: Int, end: Int = start, cause: SmartScroll.Cause = SmartScroll.Cause.Navigate) {
        nextCause = cause
        // One change: the start and end spans move separately, and a second report would
        // scroll for the wrong cause (a drag jumped over words).
        beginBatch()
        try {
            Selection.setSelection(buffer, start.coerceIn(0, buffer.length), end.coerceIn(0, buffer.length))
        } finally {
            endBatch()
        }
    }

    fun undo(): Boolean = replay { history.undo(it) }

    fun redo(): Boolean = replay { history.redo(it) }

    private fun replay(action: (EditHistory.Document) -> Pair<Int, Int>?): Boolean {
        BaseInputConnection.removeComposingSpans(buffer)
        replaying = true
        beginBatch()
        val selection = try {
            action(EditHistory.Document { start, end, s -> buffer.replace(start, end, s) })
        } finally {
            replaying = false
        }
        selection?.let { Selection.setSelection(buffer, it.first.coerceIn(0, buffer.length), it.second.coerceIn(0, buffer.length)) }
        endBatch()
        imm()?.restartInput(this)
        return selection != null
    }

    /** Typed text (keys, the symbol bar): replaces the selection. */
    fun insert(text: String) {
        val a = min(selectionStart, selectionEnd)
        val b = max(selectionStart, selectionEnd)
        replace(a, b, text)
    }

    /** Called by [CodeInput] before the keyboard changes the text. */
    internal fun beforeKeyboardEdit() {
        nextCause = SmartScroll.Cause.Edit
        goalX = null
        insertionHandle = false
    }

    /** (line, offset in line) of a position in the text. */
    fun position(index: Int): Pair<Int, Int> {
        var lo = 0
        var hi = lineStarts.size - 1
        while (lo < hi) {
            val mid = (lo + hi + 1) / 2
            if (lineStarts[mid] <= index) lo = mid else hi = mid - 1
        }
        return lo to (index - lineStarts[lo]).coerceIn(0, lines[lo].length)
    }

    fun index(line: Int, offset: Int): Int = lineStarts[line] + offset

    // --- Language help: suggestions, signature, errors (data comes from the app) -----

    /** An error or warning over [start, end) of the text; tapping it shows [message]. */
    data class Mark(val start: Int, val end: Int, val error: Boolean, val message: String)

    private var marks: List<Mark> = emptyList()
    private val suggestions = SuggestionList(this)
    /** Errors at the tapped spot and the call's signature: one card over the line. */
    private val card = InfoCard(this)

    val suggestionsShowing: Boolean get() = suggestions.isShowing

    /** Errors and warnings to underline (positions in the current text). */
    fun setMarks(list: List<Mark>) {
        marks = list.filter { it.start in 0..buffer.length }
            .map { onSomethingVisible(it.copy(end = it.end.coerceIn(it.start, buffer.length))) }
        invalidate()
    }

    /**
     * A mark must underline something. One over nothing visible, at a line's end (ty's
     * "Expected `:`, found newline" after `def f() -> str`: the line break itself), moves onto
     * the word before it: what the missing thing should follow. Its message is unchanged.
     */
    private fun onSomethingVisible(m: Mark): Mark {
        if ((m.start until m.end).any { !buffer[it].isWhitespace() }) return m
        // A point on a character (not the line break) underlines that character
        if (m.start < buffer.length && buffer[m.start] != '\n') return m
        var end = m.start
        while (end > 0 && buffer[end - 1].isWhitespace() && buffer[end - 1] != '\n') end--
        if (end == 0 || buffer[end - 1] == '\n') return m   // an empty line: nothing before it
        fun isWordChar(c: Char) = c.isLetterOrDigit() || c == '_'
        var start = end - 1
        if (isWordChar(buffer[start])) while (start > 0 && isWordChar(buffer[start - 1])) start--
        return m.copy(start = start, end = end)
    }

    // --- Debugging: breakpoints and the line the program is stopped at -----------------

    /**
     * Lines (from 0) with a breakpoint, drawn as a dot behind their number. With
     * [onBreakpointsChanged] set, a tap on a line number sets or removes one there.
     */
    var breakpoints: Set<Int> = emptySet()
        set(value) { if (field != value) { field = value; invalidate() } }

    /** The user set or removed a breakpoint, or an edit moved them (lines added or removed above). */
    var onBreakpointsChanged: ((Set<Int>) -> Unit)? = null

    /** The line (from 0) a debugged program is stopped at: highlighted and scrolled into view. */
    var executionLine: Int? = null
        set(value) {
            if (field == value) return
            field = value
            if (value != null) post { if (executionLine == value && value < lines.size) reveal(value, 0, SmartScroll.Cause.Navigate, lineChanged = true) }
            invalidate()
        }

    /** A variable's value at a Debug stop: [value] as Python shows it (it may be long). */
    data class DebugValue(val name: String, val type: String, val value: String)

    private var debugValues: Map<String, DebugValue> = emptyMap()
    private var debugLines: Set<Int> = emptySet()
    private val valueCard = ValueCard(this)
    /** Where each line's values were drawn last (view coordinates): a tap there shows them in full. */
    private val valueHits = ArrayList<Pair<RectF, List<DebugValue>>>()

    /**
     * The variables of a Debug stop (name -> value). Each line of [lines] (from 0: the stopped
     * code's own, up to the stopped line, not those of functions inside it) shows the values of
     * the names it uses after its end, cut short; a tap on such a name, or on those values,
     * shows them in full. Empty: none.
     */
    fun setDebugValues(values: Map<String, DebugValue>, lines: Set<Int>) {
        valueCard.dismiss()
        if (values == debugValues && lines == debugLines) return
        debugValues = values
        debugLines = if (values.isEmpty()) emptySet() else lines
        invalidate()
    }

    /** The values [line] uses, in the order its names come: those the stop has a value for. */
    private fun valuesOf(line: Int): List<DebugValue> {
        if (debugValues.isEmpty() || line !in debugLines || line >= lines.size) return emptyList()
        val text = lines[line]
        return tokens(line).asSequence()
            .filter { it.kind == TokenKind.Name || it.kind == TokenKind.SelfName }
            .mapNotNull { debugValues[text.substring(it.start, it.end)] }
            .distinct().toList()
    }

    /** The name at [index] with a value of the stop, and where its word starts. */
    private fun valueAt(index: Int): Pair<DebugValue, Int>? {
        if (debugValues.isEmpty()) return null
        val (line, offset) = position(index)
        if (line !in debugLines) return null
        val token = tokens(line).firstOrNull {
            offset in it.start..it.end && (it.kind == TokenKind.Name || it.kind == TokenKind.SelfName)
        } ?: return null
        val value = debugValues[lines[line].substring(token.start, token.end)] ?: return null
        return value to index(line, token.start)
    }

    private fun showValues(values: List<DebugValue>, x: Float, top: Float, bottom: Float) {
        val t = theme
        valueCard.show(values.map { ValueCard.Item(it.name, it.type, it.value) },
            ValueCard.Colors(t.dark, t.text, t.colorOf(TokenKind.ClassDef), t.colorOf(TokenKind.Str)),
            x, top, bottom)
    }

    /** The values after a line: "a = 1, b = 'Ali'", each cut short, the whole too. */
    private fun valuesText(values: List<DebugValue>): String {
        val text = values.joinToString(", ") { v ->
            val one = v.value.replace('\n', ' ')
            v.name + " = " + if (one.length > MAX_INLINE_VALUE) one.take(MAX_INLINE_VALUE - 1) + "…" else one
        }
        return if (text.length > MAX_INLINE_VALUES) text.take(MAX_INLINE_VALUES - 1) + "…" else text
    }

    private val valuePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = Typeface.MONOSPACE }

    /** [values] after the row that ends a line, from [x]: faint, on a faint pill; remembered for taps. */
    private fun drawValues(canvas: Canvas, values: List<DebugValue>, x: Float, top: Float): Float {
        val t = theme
        val text = valuesText(values)
        valuePaint.textSize = paint.textSize * 0.9f
        val w = valuePaint.measureText(text)
        val pad = dp(6f)
        val box = RectF(x, top + dp(2f), x + w + 2 * pad, top + rowHeight - dp(2f))
        fillPaint.color = (t.lineNumber and 0x00FFFFFF) or 0x40000000
        canvas.drawRoundRect(box, box.height() / 2, box.height() / 2, fillPaint)
        valuePaint.color = t.currentLineNumber
        val fm = valuePaint.fontMetrics
        canvas.drawText(text, x + pad, box.centerY() - (fm.ascent + fm.descent) / 2, valuePaint)
        valueHits += box to values
        return box.right
    }

    // --- Debugging: what the last step printed, after the line that ran -------------

    private var outputLine: Int? = null
    private var outputText: String = ""
    private var outputError = false
    /** Where the output was drawn last (view coordinates): a tap there calls [onOutputTapped]. */
    private var outputHit: RectF? = null

    /** A tap on the shown output (the app opens its console). */
    var onOutputTapped: (() -> Unit)? = null

    /**
     * What the last Debug step printed, after [line] (from 0: the line the step ran, not the one
     * it stopped at, so it reads as that line's doing): [text] is its last line (cut short),
     * [suffix] the app's note after it (how many lines came before). [error]: it went to stderr.
     * Null [line]: none.
     */
    fun setDebugOutput(line: Int?, text: String, suffix: String, error: Boolean) {
        val shown = if (line == null) "" else "› " + text.let {
            if (it.length > MAX_INLINE_VALUES) it.take(MAX_INLINE_VALUES - 1) + "…" else it
        } + if (suffix.isNotEmpty()) "  $suffix" else ""
        if (line == outputLine && shown == outputText && error == outputError) return
        outputLine = line
        outputText = shown
        outputError = error
        invalidate()
    }

    /** The output after a line, from [x]: in the cursor's colour (the console's), on a faint pill. */
    private fun drawOutput(canvas: Canvas, x: Float, top: Float) {
        val t = theme
        valuePaint.textSize = paint.textSize * 0.9f
        val w = valuePaint.measureText(outputText)
        val pad = dp(6f)
        val box = RectF(x, top + dp(2f), x + w + 2 * pad, top + rowHeight - dp(2f))
        val accent = if (outputError) t.error else t.cursor
        fillPaint.color = (accent and 0x00FFFFFF) or 0x26000000
        canvas.drawRoundRect(box, box.height() / 2, box.height() / 2, fillPaint)
        valuePaint.color = if (outputError) t.error else t.text
        val fm = valuePaint.fontMetrics
        canvas.drawText(outputText, x + pad, box.centerY() - (fm.ascent + fm.descent) / 2, valuePaint)
        outputHit = box
    }

    private fun toggleBreakpoint(line: Int) {
        breakpoints = if (line in breakpoints) breakpoints - line else breakpoints + line
        onBreakpointsChanged?.invoke(breakpoints)
    }

    /**
     * Breakpoints stay with their code while lines are added or removed: an edit at [start]
     * that took out [removed] and put in [inserted] moves the ones below it; a breakpoint on a
     * removed line goes with it. Called before the lines are rebuilt (they are still the old ones).
     */
    private fun shiftBreakpoints(start: Int, removed: String, inserted: CharSequence) {
        val r = removed.count { it == '\n' }
        val i = inserted.count { it == '\n' }
        if (r == 0 && i == 0) return
        val (line, offset) = position(start)
        // New lines typed at a line's very start push that line (and its breakpoint) down
        val pushed = offset == 0 && r == 0
        val moved = breakpoints.mapNotNullTo(mutableSetOf()) { b ->
            when {
                b < line || (b == line && !pushed) -> b
                b <= line + r && b != line -> null
                else -> b + i - r
            }
        }
        if (moved != breakpoints) {
            breakpoints = moved
            onBreakpointsChanged?.invoke(moved)
        }
    }

    /**
     * Where [line] (from 0) is in the view now: the top of its first row, in view pixels (above
     * 0 or past the height when it is scrolled out). The app keeps its own windows off it.
     */
    fun lineTop(line: Int): Float =
        if (line in lines.indices) layout.rowOf(line, 0) * rowHeight - scrollYpx else -1f

    /** The bottom of [line]'s last row, as [lineTop]. */
    fun lineBottom(line: Int): Float =
        if (line in lines.indices) (layout.rowOf(line, lines[line].length) + 1) * rowHeight - scrollYpx else -1f

    /** The line shown at [y] (view pixels), or null below the last one. */
    private fun lineAtY(y: Float): Int? {
        val row = ((y + scrollYpx) / rowHeight).toInt()
        return if (row in 0 until layout.rowCount) layout.lineOfRow(row).first else null
    }

    /** The stopped line's tone: the warning colour, faint. */
    private fun executionTint(t: EditorTheme) = (t.warning and 0x00FFFFFF) or 0x40000000

    /** Suggestions in a list under the cursor's line; [onPick] gets the tapped row's index. */
    fun showSuggestions(rows: List<SuggestionRow>, onPick: (Int) -> Unit) {
        if (rows.isEmpty() || !hasFocus()) return hideSuggestions()
        val (x, bottom) = suggestionsPoint()
        suggestions.show(rows, theme.dark, x, bottom - rowHeight, bottom, onPick)
        refreshCard()   // over the list if the list went up
    }

    /**
     * Where the list sits: x of the word being typed (it stays put while the word grows,
     * instead of sliding along with every letter), the bottom of the cursor's row.
     */
    private fun suggestionsPoint(): Pair<Float, Float> {
        var start = selectionEnd
        while (start > 0 && (buffer[start - 1].isLetterOrDigit() || buffer[start - 1] == '_')) start--
        val (x, wordBottom) = screenPoint(start)
        val (_, bottom) = screenPoint(selectionEnd)
        // A word broken over two rows (word wrap): the cursor's own x
        return (if (wordBottom == bottom) x else screenPoint(selectionEnd).first) to bottom
    }

    fun hideSuggestions() {
        val wasAbove = suggestions.topWhenAbove != null
        suggestions.dismiss()
        if (wasAbove) refreshCard()
    }

    /** The signature of the call at the cursor, in the card over its line; [active]: the parameter being typed. */
    fun showSignature(label: String, active: IntRange?) {
        card.setSignature(label, active)
        refreshCard()
    }

    fun hideSignature() {
        card.setSignature(null, null)
        refreshCard()
    }

    private fun refreshCard() {
        if (!hasFocus() || !card.hasContent) return card.dismiss()
        val (x, bottom) = screenPoint(selectionEnd)
        val top = suggestions.topWhenAbove?.takeIf { suggestions.isShowing } ?: (bottom - rowHeight)
        card.show(InfoCard.Colors(theme.dark, theme.colorOf(TokenKind.FunctionDef), theme.error, theme.warning), x, top, bottom,
            lineVisible = bottom > 0f && bottom - rowHeight < height)
    }

    private fun dismissPopups() {
        suggestions.dismiss()
        card.setProblems(emptyList())
        card.setSignature(null, null)
        card.dismiss()
    }

    /** After scrolling: the list and the card stay with the cursor's line. */
    private fun movePopups() {
        if (suggestions.isShowing) {
            val (x, bottom) = suggestionsPoint()
            suggestions.move(x, bottom - rowHeight, bottom)
        }
        if (card.isShowing) refreshCard()
    }

    /** A tap: the errors at that spot (each message once) go into the card. */
    private fun showMarkAt(index: Int) {
        val here = marks.filter { index >= it.start && index <= maxOf(it.end, it.start + 1) }
            .distinctBy { it.message.lineSequence().first().trim() }
            .sortedBy { !it.error }
        card.setProblems(here.map { InfoCard.Problem(it.message, it.error) })
        refreshCard()
    }

    /** Keeps underlines on their words while typing, until the app sends fresh ones. */
    private fun shiftMarks(list: List<Mark>, start: Int, removed: Int, added: Int): List<Mark> {
        val delta = added - removed
        val editEnd = start + removed
        return list.mapNotNull { m ->
            when {
                m.end <= start -> m
                m.start >= editEnd -> m.copy(start = m.start + delta, end = m.end + delta)
                // The edit touched the marked text: keep it around the change.
                else -> m.copy(end = maxOf(m.start, m.end + delta))
            }
        }
    }

    private val wavePath = Path()
    private val wavePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }

    /** Wavy lines under the marked parts of one row. */
    private fun drawMarks(canvas: Canvas, line: Int, start: Int, end: Int, x0: Float, y: Float) {
        val lineStart = lineStarts[line]
        val text = lines[line]
        for (m in marks) {
            val a = maxOf(m.start - lineStart, start)
            // A mark on a single point (e.g. "expected ':'") underlines one character.
            val b = minOf(maxOf(m.end, m.start + 1) - lineStart, maxOf(end, start + 1))
            if (a >= b || a > text.length) continue
            val left = x0 + widths.of(text, start, a)
            val right = x0 + widths.of(text, start, minOf(b, text.length)) + (if (b > text.length) charWidth / 2 else 0f)
            wavePaint.color = if (m.error) theme.error else theme.warning
            wavePaint.strokeWidth = dp(1.2f)
            val amp = dp(1.6f)
            val step = dp(3f)
            wavePath.reset()
            wavePath.moveTo(left, y)
            var x = left
            var up = true
            while (x < right) {
                val next = minOf(x + step, right)
                wavePath.quadTo((x + next) / 2, if (up) y - amp else y + amp, next, y)
                x = next
                up = !up
            }
            canvas.drawPath(wavePath, wavePaint)
        }
    }

    // --- Keyboard ------------------------------------------------------------------

    override fun onCheckIsTextEditor(): Boolean = true

    override fun onKeyPreIme(keyCode: Int, event: KeyEvent): Boolean {
        if (keyCode == KeyEvent.KEYCODE_BACK && event.action == KeyEvent.ACTION_UP &&
            (suggestions.isShowing || card.isShowing)
        ) {
            dismissPopups()
            return true
        }
        return super.onKeyPreIme(keyCode, event)
    }

    override fun onCreateInputConnection(outAttrs: EditorInfo): InputConnection {
        CodeInput.configure(outAttrs, selectionStart, selectionEnd)
        return CodeInput(this)
    }

    private fun imm() = context.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager

    private fun reportSelectionToKeyboard() {
        imm()?.updateSelection(this, selectionStart, selectionEnd,
            BaseInputConnection.getComposingSpanStart(buffer), BaseInputConnection.getComposingSpanEnd(buffer))
    }

    /** The on-screen keyboard is up (unknown: taken as up, so taps behave as usual). */
    private fun keyboardVisible(): Boolean =
        androidx.core.view.ViewCompat.getRootWindowInsets(this)
            ?.isVisible(androidx.core.view.WindowInsetsCompat.Type.ime()) ?: true

    /**
     * Landscape is for reading code: the keyboard would cover most of the short screen
     * (or take it whole), so it never comes up there. Taps, selection and copying still work.
     */
    private fun landscape() = resources.configuration.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE

    private fun hideKeyboard() {
        imm()?.hideSoftInputFromWindow(windowToken, 0)
    }

    override fun onConfigurationChanged(newConfig: android.content.res.Configuration) {
        super.onConfigurationChanged(newConfig)
        if (landscape()) hideKeyboard()
    }

    override fun onWindowFocusChanged(hasWindowFocus: Boolean) {
        super.onWindowFocusChanged(hasWindowFocus)
        // After turning the phone the system may bring the keyboard back by itself.
        if (hasWindowFocus && landscape()) post { hideKeyboard() }
    }

    fun showKeyboard() {
        requestFocus()
        if (landscape()) return
        imm()?.showSoftInput(this, 0)
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
        val shift = event.isShiftPressed
        if (event.isCtrlPressed) {
            when (keyCode) {
                KeyEvent.KEYCODE_Z -> return if (shift) redo() else undo()
                KeyEvent.KEYCODE_Y -> return redo()
                KeyEvent.KEYCODE_A -> return contextAction(android.R.id.selectAll)
                KeyEvent.KEYCODE_C -> return contextAction(android.R.id.copy)
                KeyEvent.KEYCODE_X -> return contextAction(android.R.id.cut)
                KeyEvent.KEYCODE_V -> return contextAction(android.R.id.paste)
            }
        }
        when (keyCode) {
            KeyEvent.KEYCODE_DEL -> deleteBackward()
            KeyEvent.KEYCODE_FORWARD_DEL -> deleteForward()
            KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER -> { beforeKeyboardEdit(); insert("\n") }
            KeyEvent.KEYCODE_TAB -> { beforeKeyboardEdit(); insert("  ") }
            KeyEvent.KEYCODE_DPAD_LEFT -> moveHorizontally(-1, shift)
            KeyEvent.KEYCODE_DPAD_RIGHT -> moveHorizontally(1, shift)
            KeyEvent.KEYCODE_DPAD_UP -> moveVertically(-1, shift)
            KeyEvent.KEYCODE_DPAD_DOWN -> moveVertically(1, shift)
            KeyEvent.KEYCODE_PAGE_UP -> moveVertically(-max(1, visibleRows() - 2), shift)
            KeyEvent.KEYCODE_PAGE_DOWN -> moveVertically(max(1, visibleRows() - 2), shift)
            KeyEvent.KEYCODE_MOVE_HOME -> moveHome(shift)
            KeyEvent.KEYCODE_MOVE_END -> moveEnd(shift)
            else -> {
                val ch = event.unicodeChar
                if (ch == 0 || event.isCtrlPressed) return super.onKeyDown(keyCode, event)
                beforeKeyboardEdit()
                insert(String(Character.toChars(ch)))
            }
        }
        return true
    }

    private fun deleteBackward() {
        beforeKeyboardEdit()
        val a = min(selectionStart, selectionEnd)
        val b = max(selectionStart, selectionEnd)
        if (a != b) replace(a, b, "") else if (a > 0) replace(previousBoundary(a), a, "")
    }

    private fun deleteForward() {
        beforeKeyboardEdit()
        val a = min(selectionStart, selectionEnd)
        val b = max(selectionStart, selectionEnd)
        if (a != b) replace(a, b, "") else if (a < buffer.length) replace(a, nextBoundary(a), "")
    }

    /** Character boundaries as the user sees them: an emoji with its modifiers is one. */
    private fun previousBoundary(at: Int): Int {
        val from = max(0, at - 64)
        val it = BreakIterator.getCharacterInstance()
        it.setText(buffer.subSequence(from, at).toString())
        val p = it.preceding(at - from)
        return if (p == BreakIterator.DONE) at - 1 else from + p
    }

    private fun nextBoundary(at: Int): Int {
        val to = min(buffer.length, at + 64)
        val it = BreakIterator.getCharacterInstance()
        it.setText(buffer.subSequence(at, to).toString())
        val n = it.following(0)
        return if (n == BreakIterator.DONE) at + 1 else at + n
    }

    private fun moveHorizontally(direction: Int, extend: Boolean) {
        goalX = null
        val a = min(selectionStart, selectionEnd)
        val b = max(selectionStart, selectionEnd)
        val target = when {
            !extend && a != b -> if (direction < 0) a else b
            direction < 0 -> if (selectionEnd > 0) previousBoundary(selectionEnd) else 0
            else -> if (selectionEnd < buffer.length) nextBoundary(selectionEnd) else buffer.length
        }
        moveCursor(target, extend)
    }

    private fun moveVertically(rows: Int, extend: Boolean) {
        val (line, offset) = position(selectionEnd)
        val x = goalX ?: layout.xOf(line, offset)
        val target = layout.rowOf(line, offset) + rows
        // Up on the first row goes to the very start, down on the last to the very end (as on a laptop).
        if (target < 0 || target > layout.rowCount - 1) {
            goalX = null
            moveCursor(if (target < 0) 0 else buffer.length, extend)
            return
        }
        val row = target
        val (l, o) = layout.offsetAt(row, x)
        moveCursor(index(l, o), extend)
        goalX = x
    }

    /** Home goes to the code start of the line, a second Home to the very start. */
    private fun moveHome(extend: Boolean) {
        goalX = null
        val (line, offset) = position(selectionEnd)
        val codeStart = lines[line].length - lines[line].trimStart(' ').length
        moveCursor(index(line, if (offset == codeStart) 0 else codeStart), extend)
    }

    private fun moveEnd(extend: Boolean) {
        goalX = null
        val (line, _) = position(selectionEnd)
        moveCursor(index(line, lines[line].length), extend)
    }

    private fun moveCursor(to: Int, extend: Boolean) {
        val keep = goalX
        BaseInputConnection.removeComposingSpans(buffer)
        if (extend) setSelection(selectionStart, to) else setSelection(to)
        goalX = keep
    }

    // --- Clipboard and the selection menu ------------------------------------------

    private fun clipboard() = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager

    internal fun contextAction(id: Int): Boolean {
        val a = min(selectionStart, selectionEnd)
        val b = max(selectionStart, selectionEnd)
        when (id) {
            android.R.id.selectAll -> setSelection(0, buffer.length, SmartScroll.Cause.Tap)
            android.R.id.copy -> if (a != b) clipboard()?.setPrimaryClip(ClipData.newPlainText("code", buffer.subSequence(a, b).toString()))
            android.R.id.cut -> if (a != b) {
                clipboard()?.setPrimaryClip(ClipData.newPlainText("code", buffer.subSequence(a, b).toString()))
                replace(a, b, "")
            }
            android.R.id.paste -> {
                val clip = clipboard()?.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(context)?.toString()
                if (!clip.isNullOrEmpty()) replace(a, b, clip.replace("\r\n", "\n").replace('\t', ' '))
            }
            else -> return false
        }
        if (id == android.R.id.selectAll) post { showMenu() } else menu.dismiss()
        return true
    }

    private val menu = SelectionMenu(this)

    /** Cut, Copy, Paste, Select all over the selection (Paste and Select all at the cursor). */
    private fun showMenu() {
        val a = min(selectionStart, selectionEnd)
        val b = max(selectionStart, selectionEnd)
        val items = buildList<Pair<String, () -> Unit>> {
            // The system's own words, already in the phone's language
            fun label(id: Int) = context.getString(id)
            if (a != b) add(label(android.R.string.cut) to { contextAction(android.R.id.cut) })
            if (a != b) add(label(android.R.string.copy) to { contextAction(android.R.id.copy) })
            if (clipboard()?.hasPrimaryClip() == true) add(label(android.R.string.paste) to { contextAction(android.R.id.paste) })
            if (a != 0 || b != buffer.length) add(label(android.R.string.selectAll) to { contextAction(android.R.id.selectAll) })
        }
        val (x1, bottom1) = screenPoint(a)
        val (x2, bottom2) = screenPoint(b)
        val top = min(bottom1, bottom2) - rowHeight
        // The selection is wholly out of the view: no menu floating over other things.
        if (max(bottom1, bottom2) <= 0f || top >= height) return menu.dismiss()
        val below = max(bottom1, bottom2) + handleRadius() * 2.6f
        val centerX = if (bottom1 == bottom2) (x1 + x2) / 2 else width / 2f
        menu.show(items, theme.dark, centerX, top, below)
    }

    // --- Layout and scrolling --------------------------------------------------------

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply { typeface = Typeface.MONOSPACE }
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val widths = PaintWidths(Paint(paint))
    private var layout = TextLayout(widths, 0f)
    private var longestLine = 0f
    private var rowHeight = 1f
    private var baseline = 0f
    private var charWidth = 1f
    private var gutterWidth = 0f
    private var textLeft = 0f
    private val rightPadding = dp(12f)
    private var scrollXpx = 0f
    private var scrollYpx = 0f
    private val scroller = OverScroller(context)

    /** Scrolls so [offset] in [line] is comfortable to work at; see [SmartScroll]. */
    fun reveal(line: Int, offset: Int, cause: SmartScroll.Cause, lineChanged: Boolean) {
        if (width == 0 || height == 0 || layout.rowCount == 0) return
        val row = layout.rowOf(line, offset)
        val firstRow = ceil(scrollYpx / rowHeight).toInt()
        val targetRow = SmartScroll.vertical(visibleRows(), firstRow, row, layout.rowCount, cause)
        val targetY = targetRow?.let { (it * rowHeight).coerceIn(0f, max(maxScrollY(), scrollYpx)) } ?: scrollYpx
        val targetX = if (wrap) 0f else SmartScroll.horizontal(
            textWidth(), scrollXpx, layout.xOf(line, offset), layout.indentX(line), charWidth, cause, lineChanged, layout.xOf(line, lines[line].length),
        )?.coerceIn(0f, max(maxScrollX(), scrollXpx)) ?: scrollXpx   // never pulled back: see scrollToPx
        if (targetX != scrollXpx || targetY != scrollYpx) {
            scroller.forceFinished(true)
            scroller.startScroll(scrollXpx.toInt(), scrollYpx.toInt(),
                (targetX - scrollXpx).toInt(), (targetY - scrollYpx).toInt(), SCROLL_ANIMATION_MS)
            postInvalidateOnAnimation()
        }
    }

    private fun visibleRows() = max(1, (height / rowHeight).toInt())
    private fun textWidth() = max(0f, width - textLeft - rightPadding)
    private fun maxScrollX() = if (wrap) 0f else max(0f, longestLine + charWidth - textWidth())
    /** Room under the last line, so the end of the file is not stuck at the bottom edge. */
    private fun maxScrollY() = max(0f, layout.rowCount * rowHeight + 3 * rowHeight - height)

    private fun scrollToPx(x: Float, y: Float) {
        // The limits never pull the view back: when deleting shortens a long line (or the
        // file), the text stays where it is and only its end comes closer; the view moves
        // left (up) when the cursor reaches that edge, or when the user scrolls.
        val nx = x.coerceIn(0f, max(maxScrollX(), scrollXpx))
        val ny = y.coerceIn(0f, max(maxScrollY(), scrollYpx))
        if (nx != scrollXpx || ny != scrollYpx) {
            scrollXpx = nx
            scrollYpx = ny
            menu.dismiss()
            valueCard.dismiss()
            movePopups()
            invalidate()
        }
    }

    override fun computeScroll() {
        if (scroller.computeScrollOffset()) {
            scrollToPx(scroller.currX.toFloat(), scroller.currY.toFloat())
            postInvalidateOnAnimation()
        }
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        relayout()
        // The keyboard opened (the view got shorter): keep the cursor in sight.
        if (h < oldh) post {
            // A debugged program's line comes first (the focus may be in the app's field for
            // input(), under that line); else the cursor, while the code has the focus
            val stopped = executionLine?.takeIf { it < lines.size }
            when {
                stopped != null -> reveal(stopped, 0, SmartScroll.Cause.Navigate, lineChanged = true)
                hasFocus() -> {
                    val (line, offset) = position(selectionEnd)
                    reveal(line, offset, SmartScroll.Cause.Navigate, lineChanged = false)
                }
            }
        }
    }

    private fun relayout() {
        paint.textSize = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, textSizeSp, resources.displayMetrics)
        widths.clear(paint)
        val fm = paint.fontMetrics
        val textHeight = fm.descent - fm.ascent
        rowHeight = textHeight * LINE_SPACING
        baseline = (rowHeight - textHeight) / 2 - fm.ascent
        charWidth = paint.measureText("m")
        val digits = max(2, lines.size.toString().length)
        gutterWidth = paint.measureText("9") * digits + dp(16f)
        textLeft = gutterWidth + dp(8f)
        layout = TextLayout(widths, indentUnit = 2 * widths.of(' '.code))
        layout.update(lines, wrap, textWidth())
        longestLine = if (wrap) 0f else lines.indices.maxOfOrNull { layout.xOf(it, lines[it].length) } ?: 0f
        scrollToPx(scrollXpx, scrollYpx)
        invalidate()
    }

    /** Where a text position is drawn: x, and y of the bottom of its row (view coordinates). */
    private fun screenPoint(index: Int): Pair<Float, Float> {
        val (line, offset) = position(index)
        val row = layout.rowOf(line, offset)
        val x = textLeft - (if (wrap) 0f else scrollXpx) + layout.xOf(line, offset)
        return x to (row + 1) * rowHeight - scrollYpx
    }

    /** The text position at view coordinates (taps, handles). */
    private fun indexAt(x: Float, y: Float): Int {
        val row = ((y + scrollYpx) / rowHeight).toInt().coerceIn(0, max(0, layout.rowCount - 1))
        val (line, offset) = layout.offsetAt(row, x - textLeft + (if (wrap) 0f else scrollXpx))
        return index(line, offset)
    }

    // --- Drawing ---------------------------------------------------------------------

    private var blinkOn = true
    private val blink = object : Runnable {
        override fun run() {
            blinkOn = !blinkOn
            invalidate()
            postDelayed(this, BLINK_MS)
        }
    }

    override fun onFocusChanged(gainFocus: Boolean, direction: Int, previouslyFocusedRect: Rect?) {
        super.onFocusChanged(gainFocus, direction, previouslyFocusedRect)
        removeCallbacks(blink)
        if (gainFocus) postDelayed(blink, BLINK_MS) else { menu.dismiss(); insertionHandle = false; dismissPopups() }
        blinkOn = true
        invalidate()
    }

    override fun onDetachedFromWindow() {
        removeCallbacks(blink)
        dismissPopups()
        super.onDetachedFromWindow()
    }

    override fun onDraw(canvas: Canvas) {
        // drawColor() fills the whole canvas, and hosted in Compose that can be more than this
        // view (the tabs above it in the same card): stay in bounds
        canvas.clipRect(0, 0, width, height)
        if (zoom == 1f) return drawContent(canvas)
        // Long-press magnifier: the whole code grows around the finger.
        canvas.drawColor(theme.background)
        canvas.withScale(zoom, zoom, zoomPivotX, zoomPivotY) { drawContent(this) }
    }

    private fun drawContent(canvas: Canvas) {
        val t = theme
        canvas.drawColor(t.background)
        if (layout.rowCount == 0) return
        val first = (scrollYpx / rowHeight).toInt().coerceAtLeast(0)
        val last = min(layout.rowCount - 1, ((scrollYpx + height) / rowHeight).toInt())
        val selA = min(selectionStart, selectionEnd)
        val selB = max(selectionStart, selectionEnd)
        val (cursorLine, cursorOffset) = position(selectionEnd)
        val brackets = if (selA == selB) BracketMatcher.find(lines, ::tokens, cursorLine, cursorOffset) else null
        val shift = if (wrap) 0f else scrollXpx
        valueHits.clear()
        outputHit = null

        // Code, clipped to its area (it scrolls sideways under the fixed line numbers).
        canvas.withClip(gutterWidth, 0f, width.toFloat(), height.toFloat()) {
            for (row in first..last) {
                val top = row * rowHeight - scrollYpx
                val (line, piece) = layout.lineOfRow(row)
                val x0 = textLeft - shift + piece.indent
                if (line == executionLine) {
                    fillPaint.color = executionTint(t)
                    canvas.drawRect(gutterWidth, top, width.toFloat(), top + rowHeight, fillPaint)
                } else if (line == cursorLine && selA == selB) {
                    fillPaint.color = t.currentLine
                    canvas.drawRect(gutterWidth, top, width.toFloat(), top + rowHeight, fillPaint)
                }
                // Selection on this row.
                val rowA = lineStarts[line] + piece.start
                val rowB = lineStarts[line] + piece.end
                val lastRowOfLine = piece.end == lines[line].length
                if (selA != selB && selA <= rowB && selB >= rowA) {
                    val a = max(selA, rowA) - lineStarts[line]
                    val b = min(selB, rowB) - lineStarts[line]
                    val left = x0 + widths.of(lines[line], piece.start, a)
                    var right = x0 + widths.of(lines[line], piece.start, b)
                    if (lastRowOfLine && selB > rowB) right += charWidth / 2   // the selected line break
                    fillPaint.color = t.selection
                    canvas.drawRect(left, top, right, top + rowHeight, fillPaint)
                }
                // The bracket pair at the cursor.
                brackets?.let { (p, q) ->
                    for (b in listOf(p, q)) if (b.line == line && b.offset >= piece.start && b.offset < max(piece.end, piece.start + 1)) {
                        val left = x0 + widths.of(lines[line], piece.start, b.offset)
                        fillPaint.color = (t.cursor and 0x00FFFFFF) or 0x40000000
                        canvas.drawRoundRect(RectF(left, top + dp(1f), left + widths.of(lines[line], b.offset, b.offset + 1), top + rowHeight - dp(1f)), dp(2f), dp(2f), fillPaint)
                    }
                }
                drawRow(canvas, line, piece.start, piece.end, x0, top + baseline)
                if (lastRowOfLine && (debugValues.isNotEmpty() || outputLine == line)) {
                    var after = x0 + widths.of(lines[line], piece.start, piece.end) + 2 * charWidth
                    val values = valuesOf(line)
                    if (values.isNotEmpty()) after = drawValues(canvas, values, after, top) + charWidth
                    if (outputLine == line) drawOutput(canvas, after, top)
                }
                if (marks.isNotEmpty()) drawMarks(canvas, line, piece.start, piece.end, x0, top + rowHeight - dp(3f))
                // The keyboard's composing word, underlined.
                val ca = BaseInputConnection.getComposingSpanStart(buffer)
                val cb = BaseInputConnection.getComposingSpanEnd(buffer)
                if (ca >= 0 && cb > ca && min(ca, cb) <= rowB && max(ca, cb) >= rowA) {
                    val a = max(min(ca, cb), rowA) - lineStarts[line]
                    val b = min(max(ca, cb), rowB) - lineStarts[line]
                    fillPaint.color = t.text
                    val y = top + rowHeight - dp(2f)
                    canvas.drawRect(x0 + widths.of(lines[line], piece.start, a), y, x0 + widths.of(lines[line], piece.start, b), y + dp(1f), fillPaint)
                }
            }
            // Cursor and handles.
            if (hasFocus()) {
                val (cx, cBottom) = screenPoint(selectionEnd)
                if (selA == selB && blinkOn && cx >= gutterWidth) {
                    val top = cBottom - rowHeight + dp(2f)
                    val bottom = cBottom - dp(2f)
                    if (cursorInItalics(cursorLine, cursorOffset)) {
                        // In slanted text the cursor leans with the letters (pivot on the baseline).
                        // As tall as the letters (ascent to descent) and as thin as their strokes.
                        val base = cBottom - rowHeight + baseline
                        val fm = paint.fontMetrics
                        val y1 = base + fm.descent
                        val y2 = base + fm.ascent
                        cursorPaint.color = t.cursor
                        cursorPaint.strokeWidth = dp(1.5f)
                        canvas.drawLine(cx + ITALIC_SKEW * (y1 - base), y1, cx + ITALIC_SKEW * (y2 - base), y2, cursorPaint)
                    } else {
                        fillPaint.color = t.cursor
                        canvas.drawRect(cx - dp(1f), top, cx + dp(1f), bottom, fillPaint)
                    }
                }
            }
        }

        // Line numbers: only on a line's first row (continuation rows show just the hanging indent).
        fillPaint.color = t.gutterBackground
        canvas.drawRect(0f, 0f, gutterWidth, height.toFloat(), fillPaint)
        paint.textSkewX = 0f
        paint.textAlign = Paint.Align.RIGHT
        for (row in first..last) {
            val (line, piece) = layout.lineOfRow(row)
            val top = row * rowHeight - scrollYpx
            if (line == executionLine) {
                fillPaint.color = executionTint(t)
                canvas.drawRect(0f, top, gutterWidth, top + rowHeight, fillPaint)
            }
            if (piece.start != 0) continue
            val breakpoint = line in breakpoints
            if (breakpoint) {
                // A pill of the error colour behind the number
                fillPaint.color = t.error
                val inset = dp(1f)
                canvas.drawRoundRect(RectF(dp(4f), top + inset, gutterWidth - dp(3f), top + rowHeight - inset),
                    rowHeight / 2, rowHeight / 2, fillPaint)
            }
            paint.color = when {
                breakpoint -> Color.WHITE
                line == executionLine || line == cursorLine -> t.currentLineNumber
                else -> t.lineNumber
            }
            canvas.drawText((line + 1).toString(), gutterWidth - dp(8f), top + baseline, paint)
        }
        paint.textAlign = Paint.Align.LEFT

        // Handles last, over everything: a drop at the start of a line reaches into the
        // line numbers and must not be cut there. Hidden when its spot is scrolled under them.
        if (hasFocus()) {
            if (selA != selB) {
                drawHandle(canvas, HandleShape.Kind.Left, screenPoint(selA))
                drawHandle(canvas, HandleShape.Kind.Right, screenPoint(selB))
            } else if (insertionHandle) {
                drawHandle(canvas, HandleShape.Kind.Middle, screenPoint(selectionEnd))
            }
        }
    }

    private val handlePath = Path()

    /** A drop-shaped handle with its corner at the bottom of the text row, at x. */
    private fun drawHandle(canvas: Canvas, kind: HandleShape.Kind, at: Pair<Float, Float>) {
        val (x, bottom) = at
        if (x < gutterWidth) return
        fillPaint.color = theme.cursor
        canvas.drawPath(HandleShape.path(kind, x, bottom, handleRadius(), handlePath), fillPaint)
    }

    private fun handleRadius() = dp(11f)

    private val cursorPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeCap = Paint.Cap.BUTT }

    /** The cursor sits in (or at the end of) slanted text: a comment's Latin-like letters. */
    private fun cursorInItalics(line: Int, offset: Int): Boolean {
        val text = lines[line]
        val token = tokens(line).firstOrNull { offset > it.start && offset <= it.end } ?: return false
        if (token.kind !in theme.italic) return false
        val before = if (offset > 0) text.codePointBefore(offset) else ' '.code
        return slants(before) || before == ' '.code
    }

    /** One row: coloured token by token, uncoloured gaps (spaces, unknown chars) in the text colour. */
    private fun drawRow(canvas: Canvas, line: Int, start: Int, end: Int, x0: Float, y: Float) {
        val text = lines[line]
        var x = x0
        var pos = start
        for (token in tokens(line)) {
            if (token.end <= pos) continue
            if (token.start >= end) break
            if (token.start > pos) x = drawPiece(canvas, text, pos, min(token.start, end), x, y, null)
            val a = max(token.start, pos)
            val b = min(token.end, end)
            if (a < b) x = drawPiece(canvas, text, a, b, x, y, token.kind)
            pos = b
            if (pos >= end) break
        }
        if (pos < end) drawPiece(canvas, text, pos, end, x, y, null)
    }

    /**
     * Draws text[a, b) from x. Every word (and every change between slanted and upright
     * letters) is placed at the x the cursor uses — the sum of measured character widths —
     * so the text and the cursor never drift apart, however many spaces a line has.
     */
    private fun drawPiece(canvas: Canvas, text: String, a: Int, b: Int, x: Float, y: Float, kind: TokenKind?): Float {
        val w = widths.of(text, a, b)
        // Off-screen pieces and blanks are measured, not drawn.
        if (x + w < gutterWidth || x > width || !hasInk(text, a, b)) return x + w
        paint.color = theme.colorOf(kind)
        val italic = kind != null && kind in theme.italic
        var runX = x
        var i = a
        while (i < b) {
            // Skip spaces: they only move the pen.
            if (text[i] == ' ') {
                runX += widths.of(' '.code)
                i++
                continue
            }
            val runStart = i
            val slanted = italic && slants(text.codePointAt(i))
            while (i < b && text[i] != ' ' && (italic && slants(text.codePointAt(i))) == slanted) {
                i += Character.charCount(text.codePointAt(i))
            }
            val runWidth = widths.of(text, runStart, i)
            if (runX + runWidth >= gutterWidth && runX <= width) {
                paint.textSkewX = if (slanted) ITALIC_SKEW else 0f
                canvas.drawText(text, runStart, i, runX, y, paint)
            }
            runX += runWidth
        }
        paint.textSkewX = 0f
        return x + w
    }

    private fun slants(codePoint: Int) = codePoint < 0x0530   // Latin, Greek, Cyrillic, Armenian

    private fun hasInk(text: String, a: Int, b: Int): Boolean {
        for (i in a until b) if (text[i] != ' ') return true
        return false
    }

    // --- Touch -------------------------------------------------------------------------

    /** The handle under the finger: 0 none, 1 selection start, 2 selection end, 3 insertion. */
    private var dragging = 0
    private var insertionHandle = false
        set(value) {
            field = value
            removeCallbacks(hideInsertionHandle)
            if (value) postDelayed(hideInsertionHandle, HANDLE_VISIBLE_MS)
            invalidate()
        }
    private val hideInsertionHandle = Runnable { insertionHandle = false }
    private var axis = 0   // 0: undecided, 1: horizontal, 2: vertical (one axis per drag)

    private val gestures = GestureDetector(context, object : GestureDetector.SimpleOnGestureListener() {
        override fun onDown(e: MotionEvent): Boolean {
            scroller.forceFinished(true)
            axis = 0
            return true
        }

        override fun onSingleTapUp(e: MotionEvent): Boolean {
            menu.dismiss()
            // A line number: its breakpoint on or off (the cursor and the keyboard stay as they are)
            if (onBreakpointsChanged != null && e.x < textLeft) {
                lineAtY(e.y)?.let(::toggleBreakpoint)
                return true
            }
            // A Debug stop: a tap on a name with a value, or on the values after a line, shows
            // them in full. Only that: the cursor and the keyboard stay as they are
            outputHit?.takeIf { it.contains(e.x, e.y) && onOutputTapped != null }?.let {
                onOutputTapped?.invoke()
                return true
            }
            if (debugValues.isNotEmpty()) {
                val wasShowing = valueCard.isShowing
                valueCard.dismiss()
                valueHits.firstOrNull { it.first.contains(e.x, e.y) }?.let { (box, values) ->
                    showValues(values, box.left, box.top, box.bottom)
                    return true
                }
                valueAt(indexAt(e.x, e.y))?.let { (value, start) ->
                    val (x, bottom) = screenPoint(start)
                    showValues(listOf(value), x, bottom - rowHeight, bottom)
                    return true
                }
                // A tap that only closed the card does nothing else
                if (wasShowing) return true
            }
            // Keyboard hidden: this tap only brings the keyboard back; the cursor does not move.
            // Why: someone who wants to type taps the code anywhere just to get the keyboard,
            // often far from where they were working. Moving the cursor there would make them
            // lose their place, and what they type would land in the wrong spot. So the first
            // tap means "I want to type", and only a tap with the keyboard open places the cursor.
            // This holds on a file just opened too (the cursor is then at the start).
            // Landscape has no keyboard (it is for reading), so there every tap places the cursor.
            if (!landscape() && !keyboardVisible()) {
                showKeyboard()
                return true
            }
            BaseInputConnection.removeComposingSpans(buffer)
            goalX = null
            val at = indexAt(e.x, e.y)
            setSelection(at, cause = SmartScroll.Cause.Tap)
            insertionHandle = true
            showKeyboard()
            showMarkAt(at)
            return true
        }

        override fun onDoubleTap(e: MotionEvent): Boolean {
            // Two quick taps on a line number are two taps there (the first one was handled)
            if (onBreakpointsChanged != null && e.x < textLeft) return true
            selectWordAt(indexAt(e.x, e.y))
            showKeyboard()
            post { showMenu() }
            return true
        }

        /**
         * Long press: the code zooms in around the finger so the exact spot is easy to hit; the
         * cursor follows the finger (shown just above it) until it lifts, then the code zooms back.
         */
        override fun onLongPress(e: MotionEvent) {
            BaseInputConnection.removeComposingSpans(buffer)
            requestFocus()
            setSelection(indexAt(e.x, e.y), cause = SmartScroll.Cause.Tap)
            val (x, bottom) = screenPoint(selectionEnd)
            beginDrag(-1, x, bottom - rowHeight / 2, e.x, e.y)
            placedByLongPress = true
            startMagnifier()
        }

        override fun onScroll(e1: MotionEvent?, e2: MotionEvent, dx: Float, dy: Float): Boolean {
            if (axis == 0) axis = if (!wrap && abs(dx) > abs(dy) * 1.5f) 1 else 2
            if (axis == 1) parent?.requestDisallowInterceptTouchEvent(true)
            scrollToPx(scrollXpx + if (axis == 1) dx else 0f, scrollYpx + if (axis == 2) dy else 0f)
            return true
        }

        override fun onFling(e1: MotionEvent?, e2: MotionEvent, vx: Float, vy: Float): Boolean {
            scroller.fling(
                scrollXpx.toInt(), scrollYpx.toInt(),
                if (axis == 1) -vx.toInt() else 0, if (axis == 1) 0 else -vy.toInt(),
                0, maxScrollX().toInt(), 0, maxScrollY().toInt(),
            )
            postInvalidateOnAnimation()
            return true
        }
    })

    private val scale = ScaleGestureDetector(context, object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
        private var anchorRow = 0f

        override fun onScaleBegin(detector: ScaleGestureDetector): Boolean {
            anchorRow = (scrollYpx + detector.focusY) / rowHeight
            return true
        }

        override fun onScale(detector: ScaleGestureDetector): Boolean {
            textSizeSp *= detector.scaleFactor
            scrollToPx(scrollXpx, anchorRow * rowHeight - detector.focusY)   // the row under the fingers stays
            return true
        }

        override fun onScaleEnd(detector: ScaleGestureDetector) {
            onTextSizeChanged?.invoke(textSizeSp)
        }
    })

    /** The selection end that stays put while the other one is dragged (-1: the cursor handle). */
    private var dragAnchor = -1
    /** From the finger to the text point it moves (the handle hangs under the text). */
    private var dragDx = 0f
    private var dragDy = 0f

    /** The handle under (x, y): its text position and kind, or null. */
    private fun handleAt(x: Float, y: Float): Pair<Int, HandleShape.Kind>? {
        if (!hasFocus()) return null
        val r = handleRadius()
        fun hit(index: Int, kind: HandleShape.Kind): Boolean {
            val (hx, bottom) = screenPoint(index)
            // Generous around the drop (a fingertip is bigger), but only below the text row:
            // a second tap on the word itself is a double tap, not a grab.
            return y > bottom - dp(2f) && hypot(x - (hx + kind.centerX * r), y - (bottom + kind.centerY * r)) < r * 2.4f
        }
        val a = min(selectionStart, selectionEnd)
        val b = max(selectionStart, selectionEnd)
        return when {
            a != b && hit(b, HandleShape.Kind.Right) -> b to HandleShape.Kind.Right
            a != b && hit(a, HandleShape.Kind.Left) -> a to HandleShape.Kind.Left
            a == b && insertionHandle && hit(a, HandleShape.Kind.Middle) -> a to HandleShape.Kind.Middle
            else -> null
        }
    }

    private fun selectWordAt(index: Int) {
        var a = index
        var b = index
        fun word(c: Char) = c.isLetterOrDigit() || c == '_'
        while (a > 0 && word(buffer[a - 1])) a--
        while (b < buffer.length && word(buffer[b])) b++
        if (a == b && b < buffer.length && buffer[b] != '\n') b++
        BaseInputConnection.removeComposingSpans(buffer)
        setSelection(a, b, SmartScroll.Cause.Tap)
    }

    // --- Placing with the finger: handles, long press, magnifier, edge scrolling ------------

    /*
     * One mechanism for every "put a position where my finger is" gesture:
     * - dragging a handle (cursor or selection end), and
     * - a long press on the text (places the cursor).
     * Holding still for a long-press time zooms the code in around the finger (the
     * magnifier); near an edge of the view the code scrolls on by itself, faster the
     * closer the finger is, so a selection can grow beyond one screen.
     */

    private var zoom = 1f
    private var zoomPivotX = 0f
    private var zoomPivotY = 0f
    /** The magnifier is on (or zooming in) for the current gesture. */
    private var magnified = false
    private var zoomAnimator: android.animation.ValueAnimator? = null
    /** The finger was put on the text by a long press (not on a handle): show the keyboard after. */
    private var placedByLongPress = false
    private var touchX = 0f
    private var touchY = 0f
    private var downX = 0f
    private var downY = 0f

    private fun zoomLift() = dp(44f)

    private fun animateZoom(to: Float, then: (() -> Unit)? = null) {
        zoomAnimator?.cancel()
        zoomAnimator = android.animation.ValueAnimator.ofFloat(zoom, to).apply {
            duration = ZOOM_MS
            interpolator = android.view.animation.DecelerateInterpolator()
            addUpdateListener { zoom = it.animatedValue as Float; invalidate() }
            addListener(object : android.animation.AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: android.animation.Animator) {
                    zoom = to
                    invalidate()
                    then?.invoke()
                }
            })
            start()
        }
    }

    /**
     * Zooms in so the text point now under control — the finger plus (dragDx, dragDy) — is
     * drawn [zoomLift] above the fingertip at full zoom (then the finger does not hide it).
     */
    private fun startMagnifier() {
        if (magnified) return
        val dx = touchX + dragDx
        val dy = touchY + dragDy
        zoomPivotX = (dx * MAGNIFY - touchX) / (MAGNIFY - 1f)
        zoomPivotY = (dy * MAGNIFY - (touchY - zoomLift())) / (MAGNIFY - 1f)
        magnified = true
        menu.dismiss()
        performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS)
        animateZoom(MAGNIFY)
    }

    private val magnifyWhenStill = Runnable { if (dragging != 0) startMagnifier() }

    /** The point in the (unmagnified) view the finger at (x, y) controls now. */
    private fun dragPoint(x: Float, y: Float): Pair<Float, Float> =
        if (magnified) {
            val sy = y - zoomLift()
            (zoomPivotX + (x - zoomPivotX) / MAGNIFY) to (zoomPivotY + (sy - zoomPivotY) / MAGNIFY)
        } else {
            (x + dragDx) to (y + dragDy)
        }

    /** The screen row being worked on: it changes only when the finger clearly leaves it. */
    private var stickyRow = 0
    /** The code is scrolling sideways at an edge: the finger is moving along one line. */
    private var edgeSideways = false

    /**
     * The row for view y, with hysteresis: a trembling finger stays on its row. It moves to
     * another only past 0.75 of a row from the row's middle (1.5 while scrolling sideways).
     */
    private fun stickyRowAt(y: Float): Int {
        val last = max(0, layout.rowCount - 1)
        val middle = (stickyRow + 0.5f) * rowHeight - scrollYpx
        val reach = rowHeight * (if (edgeSideways) 1.5f else 0.75f)
        if (abs(y - middle) > reach) stickyRow = ((y + scrollYpx) / rowHeight).toInt().coerceIn(0, last)
        return stickyRow.coerceIn(0, last)
    }

    /** Moves the cursor or the dragged selection end to the finger. */
    private fun dragTo(x: Float, y: Float) {
        val (px, py) = dragPoint(x, y)
        val (line, offset) = layout.offsetAt(stickyRowAt(py), px - textLeft + (if (wrap) 0f else scrollXpx))
        val at = index(line, offset)
        // Either end may pass the other: whichever comes first is the start.
        if (dragAnchor < 0) setSelection(at, cause = SmartScroll.Cause.Tap)
        else if (at != dragAnchor) setSelection(dragAnchor, at, SmartScroll.Cause.Tap)
    }

    /** Near an edge the code scrolls on by itself, every frame, while the finger stays there. */
    private val edgeScroll = object : Runnable {
        var running = false
        /** When the finger reached the edge (0: not at an edge). */
        var edgeSince = 0L
        /** The previous frame, for speeds per second (not per frame: screens differ in frame rate). */
        var lastFrame = 0L

        override fun run() {
            if (dragging == 0) { running = false; edgeSince = 0L; edgeSideways = false; return }
            val zone = dp(44f)
            // A steady speed (no speeding up: it overshot), set by how deep the finger is in the
            // edge zone. Sideways slower than up and down: characters are narrower than lines.
            val now = SystemClock.uptimeMillis()
            if (edgeSince == 0L) { edgeSince = now; lastFrame = now - 16 }
            val seconds = ((now - lastFrame) / 1000f).coerceIn(0f, 0.05f)
            lastFrame = now
            /** Screen px this frame for a finger [depth] into the edge zone, at [perSecond] dp/s. */
            fun speed(depth: Float, perSecond: Float) = (depth / zone).coerceIn(0f, 1f) * dp(perSecond) * seconds
            val dy = when {
                touchY < zone -> -speed(zone - touchY, EDGE_DP_PER_S_VERTICAL)
                touchY > height - zone -> speed(touchY - (height - zone), EDGE_DP_PER_S_VERTICAL)
                else -> 0f
            }
            // The finger decides, not the cursor: magnified, the line numbers are off-screen,
            // so the left edge is the view's own.
            val leftEdge = if (magnified) zone else gutterWidth + zone / 2
            val dx = if (wrap && !magnified) 0f else when {
                touchX < leftEdge -> -speed(leftEdge - touchX, EDGE_DP_PER_S_SIDEWAYS)
                touchX > width - zone -> speed(touchX - (width - zone), EDGE_DP_PER_S_SIDEWAYS)
                else -> 0f
            }
            // Scrolling sideways only: up-and-down trembling must not change the line.
            edgeSideways = dx != 0f && dy == 0f
            var moved = false
            var restX = dx
            var restY = dy
            if (magnified) {
                // First move the magnified window over the view, then scroll the code itself.
                // Not past the end of the cursor's own line (view x where it ends, plus a little).
                val lineEndOnScreen = textLeft - scrollXpx + cursorLineEnd() + 2 * charWidth
                val (px, rx) = pan(zoomPivotX, width.toFloat(), dx, maxRight = lineEndOnScreen)
                val (py, ry) = pan(zoomPivotY, height.toFloat(), dy)
                if (px != zoomPivotX || py != zoomPivotY) {
                    zoomPivotX = px
                    zoomPivotY = py
                    moved = true
                    invalidate()
                }
                restX = rx
                restY = ry
            }
            // To the right only as far as the lines on screen go: past them is empty space.
            // To the right only as far as the cursor's line goes: other, longer lines do not count.
            if (restX > 0f) restX = min(restX, max(0f, cursorLineEnd() + 2 * charWidth - textWidth() - scrollXpx))
            val beforeX = scrollXpx
            val beforeY = scrollYpx
            scrollToPx(scrollXpx + (if (wrap) 0f else restX), scrollYpx + restY)
            if (scrollXpx != beforeX || scrollYpx != beforeY) moved = true
            if (!moved) { running = false; edgeSince = 0L; edgeSideways = false; return }
            dragTo(touchX, touchY)
            postOnAnimation(this)
        }

        /**
         * Moves the magnifier's pivot so its window over a view of [size] px moves by [delta]
         * screen px; returns the new pivot and what is left over for scrolling (view px).
         * The window shows view coordinates [p(1 − 1/z), p(1 − 1/z) + size/z].
         */
        private fun pan(pivot: Float, size: Float, delta: Float, maxRight: Float = size): Pair<Float, Float> {
            val z = MAGNIFY
            val wanted = delta / z
            val lo = pivot * (1f - 1f / z)
            val hi = lo + size / z
            val can = if (wanted < 0f) max(wanted, -max(lo, 0f)) else min(wanted, max(min(size, maxRight) - hi, 0f))
            return (pivot + can * z / (z - 1f)) to (wanted - can)
        }
    }

    /** Where the line of the moving end (cursor or dragged handle) ends, x from the text start. */
    private fun cursorLineEnd(): Float {
        val line = position(selectionEnd).first
        return layout.xOf(line, lines[line].length)
    }

    private fun ensureEdgeScroll() {
        if (!edgeScroll.running) {
            edgeScroll.running = true
            postOnAnimation(edgeScroll)
        }
    }

    /** Starts a finger-placing gesture: [anchor] stays, the other end follows the finger. */
    private fun beginDrag(anchor: Int, textX: Float, textY: Float, x: Float, y: Float) {
        dragAnchor = anchor
        stickyRow = ((textY + scrollYpx) / rowHeight).toInt().coerceIn(0, max(0, layout.rowCount - 1))
        edgeSideways = false
        dragDx = textX - x
        dragDy = textY - y
        touchX = x
        touchY = y
        downX = x
        downY = y
        dragging = 1
        menu.dismiss()
        parent?.requestDisallowInterceptTouchEvent(true)
        removeCallbacks(hideInsertionHandle)
    }

    private fun endDrag() {
        dragging = 0
        removeCallbacks(magnifyWhenStill)
        removeCallbacks(edgeScroll)
        edgeScroll.running = false
        edgeScroll.edgeSince = 0L
        val wasMagnified = magnified
        magnified = false
        val keyboard = placedByLongPress
        placedByLongPress = false
        val after = {
            if (selectionStart == selectionEnd) insertionHandle = true
            if (keyboard) showKeyboard()
            showMenu()
        }
        if (wasMagnified) animateZoom(1f) { after() } else after()
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (dragging != 0) {
            touchX = event.x
            touchY = event.y
            when (event.actionMasked) {
                MotionEvent.ACTION_MOVE -> {
                    // Moving right away is a plain drag; holding still first brings the magnifier.
                    if (!magnified && hypot(event.x - downX, event.y - downY) > touchSlop) removeCallbacks(magnifyWhenStill)
                    dragTo(event.x, event.y)
                    ensureEdgeScroll()
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    if (placedByLongPress) gestures.onTouchEvent(event)
                    endDrag()
                }
            }
            return true
        }
        if (event.actionMasked == MotionEvent.ACTION_DOWN) {
            val hit = handleAt(event.x, event.y)
            if (hit != null) {
                val (index, kind) = hit
                val a = min(selectionStart, selectionEnd)
                val b = max(selectionStart, selectionEnd)
                val anchor = when (kind) {
                    HandleShape.Kind.Left -> b
                    HandleShape.Kind.Right -> a
                    HandleShape.Kind.Middle -> -1
                }
                val (x, bottom) = screenPoint(index)
                beginDrag(anchor, x, bottom - rowHeight / 2, event.x, event.y)
                postDelayed(magnifyWhenStill, android.view.ViewConfiguration.getLongPressTimeout().toLong())
                return true
            }
        }
        scale.onTouchEvent(event)
        if (!scale.isInProgress) gestures.onTouchEvent(event)
        if (event.actionMasked == MotionEvent.ACTION_UP) performClick()
        return true
    }

    private val touchSlop = android.view.ViewConfiguration.get(context).scaledTouchSlop.toFloat()

    override fun performClick(): Boolean = super.performClick()

    private fun dp(v: Float) = v * resources.displayMetrics.density

    companion object {
        const val MIN_SP = 9f
        const val MAX_SP = 28f
        /** After a line, a value is cut at this many characters, all its values together at the next. */
        private const val MAX_INLINE_VALUE = 24
        private const val MAX_INLINE_VALUES = 64
        private const val LINE_SPACING = 1.35f
        private const val SCROLL_ANIMATION_MS = 160
        private const val BLINK_MS = 500L
        private const val HANDLE_VISIBLE_MS = 4_000L
        /** How much the long-press magnifier enlarges the code. */
        private const val MAGNIFY = 1.8f
        private const val ZOOM_MS = 180L
        /** Comment italics: a slant, not an italic font (monospace fonts rarely have one). */
        private const val ITALIC_SKEW = -0.2f
        /** Edge scrolling with the finger at the very edge, in dp/s (steady). */
        private const val EDGE_DP_PER_S_SIDEWAYS = 200f
        private const val EDGE_DP_PER_S_VERTICAL = 400f
    }
}

/** Character widths measured with the view's paint, cached (ASCII in an array). */
private class PaintWidths(private val paint: Paint) : CharWidth {
    private val ascii = FloatArray(128) { -1f }
    private val others = HashMap<Int, Float>()

    /** New text size or font: copy them from [from] (upright, never the italic skew). */
    fun clear(from: Paint) {
        paint.set(from)
        paint.textSkewX = 0f
        ascii.fill(-1f)
        others.clear()
    }

    override fun of(codePoint: Int): Float {
        if (codePoint < 128) {
            val cached = ascii[codePoint]
            if (cached >= 0f) return cached
            return paint.measureText(codePoint.toChar().toString()).also { ascii[codePoint] = it }
        }
        return others.getOrPut(codePoint) { paint.measureText(String(Character.toChars(codePoint))) }
    }

    fun of(text: String, start: Int, end: Int): Float {
        var x = 0f
        var i = start
        val stop = min(end, text.length)
        while (i < stop) {
            val cp = text.codePointAt(i)
            x += of(cp)
            i += Character.charCount(cp)
        }
        return x
    }
}
