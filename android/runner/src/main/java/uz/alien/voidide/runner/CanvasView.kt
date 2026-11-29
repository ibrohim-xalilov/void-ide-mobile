package uz.alien.voidide.runner

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.os.SystemClock
import android.view.View
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** Receives frames from [PythonRunner]; [onDrawn] must be called exactly once per frame. */
interface FrameSink {
    fun showFrame(frame: ByteArray, onDrawn: (drawMicros: Int) -> Unit)
}

/**
 * Draws frames built by Python's `canvas` module (format: see python/canvas/__init__.py).
 * The logical canvas is scaled to fit the view and letterboxed.
 */
class CanvasView(context: Context) : View(context), FrameSink {

    private var logicalWidth = 400
    private var logicalHeight = 700
    private var frame: ByteArray? = null
    private var onDrawn: ((Int) -> Unit)? = null

    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val hudPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        textSize = 12f * resources.displayMetrics.density
        setShadowLayer(3f, 0f, 0f, Color.BLACK)
    }

    /**
     * Frames per second and draw time in the corner: a developer's measure, not the learner's
     * (the app shows it in debug builds only).
     */
    var showStats: Boolean = false
        set(value) { if (field != value) { field = value; invalidate() } }

    // HUD: measured over one-second windows, counting only newly drawn frames.
    private var windowStart = 0L
    private var windowFrames = 0
    private var windowDrawNanos = 0L
    private var hudText = ""

    fun setLogicalSize(width: Int, height: Int) {
        if (width == logicalWidth && height == logicalHeight) return
        logicalWidth = width.coerceAtLeast(1)
        logicalHeight = height.coerceAtLeast(1)
        invalidate()
    }

    override fun showFrame(frame: ByteArray, onDrawn: (Int) -> Unit) {
        this.onDrawn?.invoke(-1)   // never leave a frame unacknowledged
        this.frame = frame
        this.onDrawn = onDrawn
        postInvalidateOnAnimation()
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        onDrawn?.invoke(-1)
        onDrawn = null
    }

    override fun onDraw(canvas: Canvas) {
        // drawColor() would paint the whole window when hosted in Compose; stay in bounds.
        canvas.clipRect(0, 0, width, height)
        canvas.drawColor(Color.BLACK)
        val f = frame ?: return
        val scale = minOf(width.toFloat() / logicalWidth, height.toFloat() / logicalHeight)
        val dx = (width - logicalWidth * scale) / 2f
        val dy = (height - logicalHeight * scale) / 2f

        val started = System.nanoTime()
        canvas.save()
        canvas.translate(dx, dy)
        canvas.scale(scale, scale)
        canvas.clipRect(0f, 0f, logicalWidth.toFloat(), logicalHeight.toFloat())
        drawCommands(canvas, f)
        canvas.restore()
        val drawNanos = System.nanoTime() - started

        val done = onDrawn
        if (done != null) {
            onDrawn = null
            updateHud(drawNanos)
            done((drawNanos / 1000).toInt())
        }
        if (showStats) canvas.drawText(hudText, 8f, hudPaint.textSize + 6f, hudPaint)
    }

    private fun drawCommands(canvas: Canvas, frame: ByteArray) {
        val b = ByteBuffer.wrap(frame).order(ByteOrder.LITTLE_ENDIAN)
        while (b.hasRemaining()) {
            when (b.get().toInt()) {
                1 -> canvas.drawColor(b.int)
                2 -> {
                    val x = b.float; val y = b.float; val w = b.float; val h = b.float
                    val paint = paintFor(b.float, b.int)
                    canvas.drawRect(x, y, x + w, y + h, paint)
                }
                3 -> {
                    val x = b.float; val y = b.float; val r = b.float
                    canvas.drawCircle(x, y, r, paintFor(b.float, b.int))
                }
                4 -> {
                    val x1 = b.float; val y1 = b.float; val x2 = b.float; val y2 = b.float
                    val w = b.float
                    stroke.strokeWidth = w
                    stroke.color = b.int
                    canvas.drawLine(x1, y1, x2, y2, stroke)
                }
                5 -> {
                    val x = b.float; val y = b.float
                    textPaint.textSize = b.float
                    textPaint.color = b.int
                    val len = b.short.toInt() and 0xFFFF
                    val text = String(frame, b.position(), len, Charsets.UTF_8)
                    b.position(b.position() + len)
                    canvas.drawText(text, x, y, textPaint)
                }
                else -> return   // corrupt frame: draw what we have
            }
        }
    }

    private fun paintFor(strokeWidth: Float, color: Int): Paint =
        if (strokeWidth > 0f) stroke.also { it.strokeWidth = strokeWidth; it.color = color }
        else fill.also { it.color = color }

    private fun updateHud(drawNanos: Long) {
        val now = SystemClock.elapsedRealtime()
        if (windowStart == 0L) windowStart = now
        windowFrames++
        windowDrawNanos += drawNanos
        val elapsed = now - windowStart
        if (elapsed >= 1000) {
            val fps = windowFrames * 1000f / elapsed
            val drawMs = windowDrawNanos / 1e6f / windowFrames
            hudText = "%.1f FPS · draw %.2f ms".format(fps, drawMs)
            windowStart = now
            windowFrames = 0
            windowDrawNanos = 0
        }
    }
}
