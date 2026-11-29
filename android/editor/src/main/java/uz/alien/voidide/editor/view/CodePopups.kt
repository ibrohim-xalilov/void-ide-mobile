package uz.alien.voidide.editor.view

import android.graphics.Canvas
import android.graphics.CornerPathEffect
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.TextUtils
import android.text.style.ForegroundColorSpan
import android.text.style.ReplacementSpan
import android.text.style.StyleSpan
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.PopupWindow
import android.widget.ScrollView
import android.widget.TextView
import androidx.core.graphics.drawable.toDrawable
import uz.alien.voidide.editor.R

/** One suggestion as the popup shows it: a coloured kind letter, the name, a hint. */
data class SuggestionRow(val label: String, val hint: String?, val kind: String, val kindColor: Int)

/**
 * The small windows the code view shows over the text: suggestions under the
 * cursor line, the signature of the call above it, an error's message. None
 * takes the focus, so the keyboard stays open and typing goes on.
 */
internal class CodePopup(private val anchor: View) {

    private var popup: PopupWindow? = null
    private val d = anchor.resources.displayMetrics.density

    /**
     * Shown as far as the code view is concerned. The window itself may be hidden for a
     * while: when the line it belongs to is scrolled out of the view, it waits off screen
     * and comes back with the line, instead of floating over the keyboard or the bars.
     */
    var isShowing: Boolean = false
        private set

    fun dismiss() {
        isShowing = false
        popup?.dismiss()
        popup = null
    }

    /**
     * Shows [content] at ([x], [y]) inside the anchor (top-left corner), kept inside it.
     * Called again while showing, it moves and refreshes instead of flickering.
     * [lineVisible] false: the cursor's line is out of the view, so the window hides until it is back.
     */
    fun show(content: View, x: Float, y: Float, width: Int, height: Int, lineVisible: Boolean = true) {
        if (anchor.windowToken == null) return
        isShowing = true
        if (!lineVisible) {
            popup?.dismiss()
            popup = null
            return
        }
        val at = IntArray(2)
        anchor.getLocationInWindow(at)
        val px = (at[0] + x).toInt().coerceIn(at[0], at[0] + maxOf(0, anchor.width - width))
        // Never past the view's edges: under it are the symbol bar and the keyboard.
        val py = at[1] + y.toInt().coerceIn(0, maxOf(0, anchor.height - height))
        val p = popup
        if (p != null && p.isShowing && p.contentView === content) {
            p.update(px, py, width, height)
            return
        }
        popup?.dismiss()   // not dismiss(): that would mark it hidden, and scrolling would stop moving it
        popup = PopupWindow(content, width, height, false).apply {
            setBackgroundDrawable(0.toDrawable())
            // No window animation: it would fade and grow on every new list, pulling the eye
            animationStyle = 0
            elevation = 6 * d
            isOutsideTouchable = false
            isClippingEnabled = true
            showAtLocation(anchor, Gravity.NO_GRAVITY, px, py)
        }
    }

    fun background(dark: Boolean) = GradientDrawable().apply {
        cornerRadius = 10 * d
        setColor(if (dark) 0xFF2B2D30.toInt() else 0xFFFFFFFF.toInt())
        setStroke((1 * d).toInt(), if (dark) 0x33FFFFFF else 0x22000000)
    }
}

/** The list of suggestions (scrolls when longer than a few rows); a tap picks one. */
internal class SuggestionList(private val anchor: View) {

    private val popup = CodePopup(anchor)
    private val d = anchor.resources.displayMetrics.density
    private val list = LinearLayout(anchor.context).apply { orientation = LinearLayout.VERTICAL }
    private val scroll = ScrollView(anchor.context).apply { addView(list); isVerticalScrollBarEnabled = true }

    val isShowing: Boolean get() = popup.isShowing
    val rowHeight: Int get() = (34 * d).toInt()

    /**
     * Shows [rows] under the cursor row ([below] is its bottom) or above it ([above] is its
     * top). [x] is where the word being typed starts. The side is chosen when the list opens,
     * where there is more room, and kept until it closes: a list that jumped between over and
     * under the line on every key (5 rows do not fit below, 2 do) would pull the eye away.
     */
    fun show(rows: List<SuggestionRow>, dark: Boolean, x: Float, above: Float, below: Float, onPick: (Int) -> Unit) {
        if (rows.isEmpty()) return dismiss()
        list.removeAllViews()
        val text = if (dark) 0xFFE8EAED.toInt() else 0xFF202124.toInt()
        val dim = if (dark) 0xFF9AA0A6.toInt() else 0xFF6B6F76.toInt()
        rows.forEachIndexed { i, row ->
            list.addView(LinearLayout(anchor.context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding((10 * d).toInt(), 0, (10 * d).toInt(), 0)
                addView(TextView(context).apply {
                    this.text = row.kind
                    textSize = 11f
                    typeface = Typeface.DEFAULT_BOLD
                    gravity = Gravity.CENTER
                    setTextColor(row.kindColor)
                    background = GradientDrawable().apply {
                        cornerRadius = 4 * d
                        setColor((row.kindColor and 0x00FFFFFF) or 0x33000000)
                    }
                }, LinearLayout.LayoutParams((18 * d).toInt(), (18 * d).toInt()))
                addView(TextView(context).apply {
                    this.text = row.label
                    textSize = 14f
                    typeface = Typeface.MONOSPACE
                    setTextColor(text)
                    maxLines = 1
                    ellipsize = TextUtils.TruncateAt.END
                    setPadding((8 * d).toInt(), 0, (8 * d).toInt(), 0)
                }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
                row.hint?.let { hint ->
                    addView(TextView(context).apply {
                        this.text = hint
                        textSize = 11f
                        setTextColor(dim)
                        maxLines = 1
                        ellipsize = TextUtils.TruncateAt.END
                    }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT))
                }
                isClickable = true
                setOnClickListener { onPick(i) }
            }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, rowHeight))
        }
        scroll.background = popup.background(dark)
        scroll.scrollTo(0, 0)
        val width = minOf((anchor.width * 0.92f).toInt(), (340 * d).toInt())
        val height = minOf(rows.size, VISIBLE_ROWS) * rowHeight + (2 * d).toInt()
        shownWidth = width
        shownHeight = height
        move(x, above, below)
    }

    private var shownWidth = 0
    private var shownHeight = 0

    /** Under the line or over it, for as long as the list is open; null while it is closed. */
    private var under: Boolean? = null

    /** Follows the cursor's line (scrolling), on the side chosen when the list opened. */
    fun move(x: Float, above: Float, below: Float) {
        val roomBelow = anchor.height - below
        val roomAbove = above
        val full = VISIBLE_ROWS * rowHeight + (2 * d).toInt()
        // Below is where the eye already is: it wins when a full list fits, or has more room
        val side = under ?: (roomBelow >= full || roomBelow >= roomAbove).also { under = it }
        // Little room on the chosen side (the line scrolled to an edge): fewer rows, it scrolls
        val height = minOf(shownHeight, maxOf(rowHeight, (if (side) roomBelow else roomAbove).toInt()))
        val y = if (side) below else above - height
        topWhenAbove = if (side) null else y
        popup.show(scroll, x - 24 * d, y, shownWidth, height, lineVisible = below > 0f && above < anchor.height)
    }

    /** Where the list starts when it is over the line (the signature then goes over it); else null. */
    var topWhenAbove: Float? = null
        private set

    fun dismiss() {
        topWhenAbove = null
        under = null
        popup.dismiss()
    }

    private companion object {
        const val VISIBLE_ROWS = 5
    }
}

/**
 * One card over the cursor's line with everything about that spot: the errors
 * there (a list, one line each) and the signature of the call. Being one window,
 * nothing overlaps. Long or many messages are cut short; a tap on the card opens
 * them in full (scrolling if needed), another tap folds them again.
 */
internal class InfoCard(private val anchor: View) {

    /** An error or warning: [message] in full; folded, only its first line shows. */
    data class Problem(val message: String, val error: Boolean)

    private val popup = CodePopup(anchor)
    private val d = anchor.resources.displayMetrics.density
    private val column = LinearLayout(anchor.context).apply { orientation = LinearLayout.VERTICAL }
    private val scroll = ScrollView(anchor.context).apply { addView(column) }

    private var problems: List<Problem> = emptyList()
    private var signature: Pair<String, IntRange?>? = null
    private var expanded = false

    val isShowing: Boolean get() = popup.isShowing
    val hasContent: Boolean get() = problems.isNotEmpty() || signature != null

    fun setProblems(list: List<Problem>) {
        if (list != problems) expanded = false
        problems = list
    }

    fun setSignature(label: String?, active: IntRange?) {
        signature = label?.let { it to active }
    }

    fun dismiss() {
        expanded = false
        popup.dismiss()
    }

    /**
     * Shows the card over [top] (the line's top, or the top of the suggestion list over it),
     * or under [bottom] when there is no room over it. [x] is the cursor's x.
     */
    fun show(colors: Colors, x: Float, top: Float, bottom: Float, lineVisible: Boolean = true) {
        val dark = colors.dark
        val accent = colors.accent
        if (!hasContent) return popup.dismiss()
        val text = if (dark) 0xFFE8EAED.toInt() else 0xFF202124.toInt()
        val dim = if (dark) 0xFF9AA0A6.toInt() else 0xFF6B6F76.toInt()
        column.removeAllViews()
        val shown = if (expanded) problems else problems.take(FOLDED_PROBLEMS)
        var cut = problems.size > shown.size
        for (problem in shown) {
            val first = problem.message.lineSequence().first().trim()
            if (!expanded && (first != problem.message.trim())) cut = true
            val body = SpannableStringBuilder("  ").append(if (expanded) problem.message.trim() else first)
            body.setSpan(ProblemIcon(problem.error, if (problem.error) colors.error else colors.warning, d),
                0, 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            column.addView(line(body, text, 13f).apply {
                if (!expanded) { maxLines = 2; ellipsize = TextUtils.TruncateAt.END }
            })
        }
        if (cut || expanded) {
            val more = problems.size - shown.size
            val res = anchor.resources
            val toggle = when {
                expanded -> res.getString(R.string.editor_problems_less)
                more > 0 -> res.getQuantityString(R.plurals.editor_problems_more, more, more)
                else -> res.getString(R.string.editor_problems_details)
            }
            column.addView(line(toggle, dim, 12f))
        }
        signature?.let { (label, active) ->
            val span = SpannableStringBuilder(label)
            if (active != null && active.first >= 0 && active.last < label.length) {
                span.setSpan(StyleSpan(Typeface.BOLD), active.first, active.last + 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                span.setSpan(ForegroundColorSpan(accent), active.first, active.last + 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            }
            column.addView(TextView(anchor.context).apply {
                this.text = span
                textSize = 13f
                typeface = Typeface.MONOSPACE
                setTextColor(text)
                maxLines = if (expanded) 6 else 2
                ellipsize = TextUtils.TruncateAt.END
                setPadding(0, if (problems.isEmpty()) 0 else (4 * d).toInt(), 0, 0)
            })
        }
        column.setPadding((12 * d).toInt(), (7 * d).toInt(), (12 * d).toInt(), (7 * d).toInt())
        scroll.background = popup.background(dark)
        val expandable = cut || expanded
        scroll.setOnClickListener(if (expandable) View.OnClickListener {
            expanded = !expanded
            show(colors, x, top, bottom, lineVisible)
        } else null)
        column.setOnClickListener(if (expandable) View.OnClickListener { scroll.performClick() } else null)
        val maxWidth = (anchor.width * 0.94f).toInt()
        column.measure(View.MeasureSpec.makeMeasureSpec(maxWidth, View.MeasureSpec.AT_MOST), View.MeasureSpec.UNSPECIFIED)
        val width = column.measuredWidth
        val height = minOf(column.measuredHeight, (anchor.height * if (expanded) 0.45f else 0.3f).toInt())
        val over = top - height - 4 * d
        val y = if (over >= 0f) over else bottom + 4 * d
        popup.show(scroll, x - 24 * d, y, width, height, lineVisible)
    }

    private fun line(value: CharSequence, color: Int, size: Float) = TextView(anchor.context).apply {
        text = value
        textSize = size
        setTextColor(color)
    }

    /** The theme's colours the card uses: [accent] for the active parameter, [error] and [warning] for the icons. */
    data class Colors(val dark: Boolean, val accent: Int, val error: Int, val warning: Int)

    private companion object {
        /** Folded, this many problems are listed; the rest behind "▾ N more". */
        const val FOLDED_PROBLEMS = 2
    }
}

/**
 * A Debug stop's values in full: what the tapped name holds, or every value shown after the
 * tapped line. Each is its name, its type, then the value; long ones scroll. It closes with the
 * next tap in the code, a scroll, an edit or the next step.
 */
internal class ValueCard(private val anchor: View) {

    data class Item(val name: String, val type: String, val value: String)

    /** The theme's colours for the name, the type and the value (as the code colours them). */
    data class Colors(val dark: Boolean, val name: Int, val type: Int, val value: Int)

    private val popup = CodePopup(anchor)
    private val d = anchor.resources.displayMetrics.density
    private val column = LinearLayout(anchor.context).apply { orientation = LinearLayout.VERTICAL }
    private val scroll = ScrollView(anchor.context).apply { addView(column) }

    val isShowing: Boolean get() = popup.isShowing

    fun dismiss() = popup.dismiss()

    /** Under the row from [top] to [bottom] (over it when there is no room under it), from [x]. */
    fun show(items: List<Item>, colors: Colors, x: Float, top: Float, bottom: Float) {
        if (items.isEmpty()) return dismiss()
        val dim = if (colors.dark) 0xFF9AA0A6.toInt() else 0xFF6B6F76.toInt()
        column.removeAllViews()
        for ((i, item) in items.withIndex()) {
            val head = SpannableStringBuilder(item.name)
            head.setSpan(ForegroundColorSpan(colors.name), 0, head.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            head.setSpan(StyleSpan(Typeface.BOLD), 0, head.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            val typeStart = head.length + 2
            head.append("  ").append(item.type)
            head.setSpan(ForegroundColorSpan(colors.type), typeStart, head.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            column.addView(text(head, dim).apply { if (i > 0) setPadding(0, (8 * d).toInt(), 0, 0) })
            column.addView(text(item.value, colors.value))
        }
        column.setPadding((12 * d).toInt(), (8 * d).toInt(), (12 * d).toInt(), (8 * d).toInt())
        scroll.background = popup.background(colors.dark)
        val maxWidth = (anchor.width * 0.94f).toInt()
        column.measure(View.MeasureSpec.makeMeasureSpec(maxWidth, View.MeasureSpec.AT_MOST), View.MeasureSpec.UNSPECIFIED)
        val height = minOf(column.measuredHeight, (anchor.height * 0.45f).toInt())
        val under = bottom + 4 * d
        val y = if (under + height <= anchor.height) under else top - height - 4 * d
        popup.show(scroll, x - 12 * d, y, column.measuredWidth, height)
    }

    private fun text(value: CharSequence, color: Int) = TextView(anchor.context).apply {
        text = value
        textSize = 13f
        typeface = Typeface.MONOSPACE
        setTextColor(color)
    }
}

/**
 * The icon in front of a problem, drawn with shapes instead of an emoji (an emoji looks
 * different on every phone and ignores the theme): an error is a round badge with "!",
 * a warning a triangle with "!", in the colours of the wavy underlines.
 */
internal class ProblemIcon(private val error: Boolean, private val color: Int, private val d: Float) : ReplacementSpan() {

    private val shape = Paint(Paint.ANTI_ALIAS_FLAG)
    private val path = Path()

    private fun size(paint: Paint) = paint.textSize * 1.05f

    override fun getSize(paint: Paint, text: CharSequence?, start: Int, end: Int, fm: Paint.FontMetricsInt?): Int {
        fm?.let { paint.getFontMetricsInt(it) }
        return (size(paint) + 2 * d).toInt()   // the icon and a small gap after it
    }

    override fun draw(canvas: Canvas, text: CharSequence?, start: Int, end: Int, x: Float, top: Int, y: Int, bottom: Int, paint: Paint) {
        val s = size(paint)
        val cx = x + s / 2
        val cy = y + (paint.ascent() + paint.descent()) / 2   // the middle of the letters
        shape.color = color
        shape.style = Paint.Style.FILL
        shape.pathEffect = null
        if (error) {
            canvas.drawCircle(cx, cy, s / 2, shape)
        } else {
            // A triangle with rounded corners, its weight a little low like the sign.
            path.reset()
            path.moveTo(cx, cy - s * 0.52f)
            path.lineTo(cx + s * 0.55f, cy + s * 0.44f)
            path.lineTo(cx - s * 0.55f, cy + s * 0.44f)
            path.close()
            shape.pathEffect = CornerPathEffect(s * 0.14f)
            canvas.drawPath(path, shape)
            shape.pathEffect = null
        }
        // The "!": a rounded bar and a dot, in a colour that stands out on the badge.
        shape.color = if (error) 0xFFFFFFFF.toInt() else 0xFF202124.toInt()
        val w = s * 0.13f
        val barTop = if (error) cy - s * 0.27f else cy - s * 0.18f
        val barBottom = if (error) cy + s * 0.07f else cy + s * 0.13f
        canvas.drawRoundRect(cx - w / 2, barTop, cx + w / 2, barBottom, w / 2, w / 2, shape)
        canvas.drawCircle(cx, barBottom + w * 1.35f, w * 0.62f, shape)
    }
}
