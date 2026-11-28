package uz.alien.voidide.editor.view

import android.graphics.Matrix
import android.graphics.Path
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.PopupWindow
import android.widget.TextView
import androidx.core.graphics.drawable.toDrawable
import androidx.core.graphics.PathParser

/**
 * Drop-shaped handles as SVG paths in a unit square (radius 1), the sharp
 * corner at (0, 0) touching the text: the cursor handle hangs straight down,
 * a selection's first handle to the left, its last to the right.
 */
internal object HandleShape {

    enum class Kind(val svg: String, val centerX: Float, val centerY: Float) {
        /** A circle under a point: the cursor handle. */
        Middle("M0,0 L0.7071,0.7071 A1,1 0 1,1 -0.7071,0.7071 Z", 0f, 1.4142f),
        /** Three quarters of a circle and one square corner (top right): selection start. */
        Left("M0,0 L0,1 A1,1 0 1,1 -1,0 Z", -1f, 1f),
        /** Mirrored: selection end. */
        Right("M0,0 L0,1 A1,1 0 1,0 1,0 Z", 1f, 1f),
    }

    private val unit = Kind.entries.associateWith { PathParser.createPathFromPathData(it.svg) }
    private val matrix = Matrix()

    /** The handle [kind] with radius [r] whose corner is at ([x], [y]), into [out]. */
    fun path(kind: Kind, x: Float, y: Float, r: Float, out: Path): Path {
        matrix.setScale(r, r)
        matrix.postTranslate(x, y)
        out.set(unit.getValue(kind))
        out.transform(matrix)
        return out
    }
}

/**
 * The small menu over a selection (Cut, Copy, Paste, Select all): a compact
 * pill instead of the system's floating toolbar. It never takes the focus, so
 * the keyboard stays open.
 */
internal class SelectionMenu(private val anchor: View) {

    private var popup: PopupWindow? = null

    val isShowing: Boolean get() = popup?.isShowing == true

    /**
     * Shows [items] centred on [centerX], above [top] if it fits in the view, otherwise
     * below [bottom] (coordinates inside the anchor view).
     */
    fun show(items: List<Pair<String, () -> Unit>>, dark: Boolean, centerX: Float, top: Float, bottom: Float) {
        dismiss()
        if (items.isEmpty() || anchor.windowToken == null) return
        val context = anchor.context
        val d = context.resources.displayMetrics.density
        val row = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            background = GradientDrawable().apply {
                cornerRadius = 18 * d
                setColor(if (dark) 0xFF3A3D43.toInt() else 0xFFFFFFFF.toInt())
                setStroke((1 * d).toInt(), if (dark) 0x33FFFFFF else 0x22000000)
            }
            setPadding((4 * d).toInt(), 0, (4 * d).toInt(), 0)
        }
        for ((label, action) in items) {
            row.addView(TextView(context).apply {
                text = label
                textSize = 13f
                setTextColor(if (dark) 0xFFE8EAED.toInt() else 0xFF202124.toInt())
                setPadding((10 * d).toInt(), (7 * d).toInt(), (10 * d).toInt(), (7 * d).toInt())
                setOnClickListener { action() }
            })
        }
        row.measure(View.MeasureSpec.UNSPECIFIED, View.MeasureSpec.UNSPECIFIED)
        val w = row.measuredWidth
        val h = row.measuredHeight
        val at = IntArray(2)
        anchor.getLocationInWindow(at)
        val margin = 6 * d
        val x = (at[0] + centerX - w / 2).coerceIn(at[0] + margin, at[0] + anchor.width - w - margin)
        val above = at[1] + top - h - margin
        val under = at[1] + bottom + margin
        // Over the selection, else under it; a selection taller than the view (Select all):
        // at the view's top. Never outside the view: the bars and the keyboard are there.
        val y = when {
            above >= at[1] -> above
            under + h <= at[1] + anchor.height -> under
            else -> at[1] + margin
        }
        popup = PopupWindow(row, ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, false).apply {
            setBackgroundDrawable(0.toDrawable())
            elevation = 6 * d
            isOutsideTouchable = false
            showAtLocation(anchor, Gravity.NO_GRAVITY, x.toInt(), y.toInt())
        }
    }

    fun dismiss() {
        popup?.dismiss()
        popup = null
    }
}
