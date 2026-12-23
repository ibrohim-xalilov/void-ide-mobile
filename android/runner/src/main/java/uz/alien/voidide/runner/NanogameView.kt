package uz.alien.voidide.runner

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import org.json.JSONObject
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** Gets what nanogame's program sends besides frames: sounds, vibrations (JSON with "t"); see GameHost. */
interface GameSink {
    fun onGameEvent(event: JSONObject)
}

/**
 * nanogame's window: draws the program's frames (format: python/nanogame/_android.py) and sends
 * the program its input as JSON objects through [sendInput]: touch ("down", "move", "up" with a
 * swipe), its own height ("size": x runs 0..400, y 0..height), text widths ("measure") and
 * picture sizes ("imgsize"), which only the drawing side knows.
 *
 * [dir] is the project folder: pictures by name come from there.
 */
@SuppressLint("ViewConstructor")
class NanogameView(
    context: Context,
    private val dir: File?,
    private val sendInput: (String) -> Unit,
) : View(context), FrameSink {

    private var frame: ByteArray? = null
    private var onDrawn: ((Int) -> Unit)? = null
    private var scale = 1f
    private var logicalHeight = 0

    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER }
    private val imagePaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val path = Path()
    private val rect = RectF()
    private val alphas = FloatArray(MAX_DEPTH)
    private val measured = HashSet<String>()
    private val images = HashMap<String, Bitmap?>()
    private val emojis = HashMap<String, Bitmap>()

    // Touch: where the finger went down, for swipes
    private var downX = 0f
    private var downY = 0f
    private var downAt = 0L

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

    /**
     * The game is 400 wide and as tall as the window. When the window changes (full screen on
     * or off, the keyboard goes), the program is told the new height: screen.height follows it
     * and screen.resized is True for a frame, so the game can put things in place again.
     */
    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        if (w <= 0 || h <= 0) return
        scale = w / WIDTH
        val height = (h / scale).roundToInt()
        if (height != logicalHeight) {
            logicalHeight = height
            send(JSONObject().put("t", "size").put("h", logicalHeight))
        }
    }

    // ------------------------------------------------------------------ drawing

    override fun onDraw(canvas: Canvas) {
        canvas.clipRect(0, 0, width, height)
        val f = frame
        val started = System.nanoTime()
        if (f != null) {
            canvas.save()
            canvas.scale(scale, scale)
            runCatching { drawFrame(canvas, f) }   // a corrupt frame: what was drawn stays
            canvas.restore()
        } else {
            canvas.drawColor(Color.BLACK)
        }
        val done = onDrawn
        if (done != null) {
            onDrawn = null
            done(((System.nanoTime() - started) / 1000).toInt())
        }
    }

    private fun drawFrame(canvas: Canvas, frame: ByteArray) {
        val b = ByteBuffer.wrap(frame).order(ByteOrder.LITTLE_ENDIAN)
        var depth = 0
        alphas[0] = 1f
        while (b.hasRemaining()) {
            val alpha = alphas[depth]
            when (b.get().toInt()) {
                BG_COLOR -> canvas.drawColor(b.int)
                BG_IMAGE -> {
                    canvas.drawColor(Color.BLACK)
                    val img = image(string(b, frame))
                    if (img != null) {   // cover the window
                        val k = max(WIDTH / img.width, logicalHeight / img.height.toFloat())
                        val w = img.width * k
                        val h = img.height * k
                        rect.set((WIDTH - w) / 2, (logicalHeight - h) / 2, (WIDTH + w) / 2, (logicalHeight + h) / 2)
                        canvas.drawBitmap(img, null, rect, imagePaint)
                    }
                }
                PUSH -> {
                    val x = b.float; val y = b.float; val angle = b.float; val s = b.float
                    val op = b.float; val flip = b.get().toInt() != 0
                    canvas.save()
                    canvas.translate(x, y)
                    if (angle != 0f) canvas.rotate(angle)
                    if (s != 1f) canvas.scale(s, s)
                    if (flip) canvas.scale(-1f, 1f)
                    if (depth < MAX_DEPTH - 1) depth++
                    alphas[depth] = alpha * op.coerceIn(0f, 1f)
                }
                POP -> {
                    canvas.restore()
                    if (depth > 0) depth--
                }
                CIRCLE -> {
                    val x = b.float; val y = b.float; b.float; val op = b.float
                    val r = b.float; val outline = b.float; val color = b.int
                    canvas.drawCircle(x, y, max(0f, r), paint(color, alpha * op, outline))
                }
                RECT -> {
                    val x = b.float; val y = b.float; val angle = b.float; val op = b.float
                    val w = b.float; val h = b.float; val round = b.float; val outline = b.float
                    val color = b.int
                    canvas.save()
                    canvas.translate(x, y)
                    if (angle != 0f) canvas.rotate(angle)
                    rect.set(-w / 2, -h / 2, w / 2, h / 2)
                    val rd = min(round, min(abs(w), abs(h)) / 2)
                    val p = paint(color, alpha * op, outline)
                    if (rd > 0f) canvas.drawRoundRect(rect, rd, rd, p) else canvas.drawRect(rect, p)
                    canvas.restore()
                }
                LINE -> {
                    val x1 = b.float; val y1 = b.float; val x2 = b.float; val y2 = b.float
                    val thick = b.float; val op = b.float; val color = b.int
                    canvas.drawLine(x1, y1, x2, y2, paint(color, alpha * op, max(thick, 0.1f)))
                }
                POLYGON -> {
                    val x = b.float; val y = b.float; val angle = b.float; val op = b.float
                    val outline = b.float; val color = b.int
                    val n = b.short.toInt() and 0xFFFF
                    path.rewind()
                    for (i in 0 until n) {
                        val px = b.float; val py = b.float
                        if (i == 0) path.moveTo(px, py) else path.lineTo(px, py)
                    }
                    path.close()
                    canvas.save()
                    canvas.translate(x, y)
                    if (angle != 0f) canvas.rotate(angle)
                    canvas.drawPath(path, paint(color, alpha * op, outline))
                    canvas.restore()
                }
                TEXT -> {
                    val x = b.float; val y = b.float; val angle = b.float; val op = b.float
                    val size = b.float; val color = b.int
                    val s = string(b, frame)
                    text(canvas, s, x, y, angle, size, color, alpha * op, flip = false)
                    measure(s, size)
                }
                SPRITE -> {
                    val x = b.float; val y = b.float; val angle = b.float; val op = b.float
                    val size = b.float; val w = b.float; val h = b.float
                    val flip = b.get().toInt() != 0; val file = b.get().toInt() != 0
                    val name = string(b, frame)
                    if (file) {
                        val img = image(name) ?: continue
                        canvas.save()
                        canvas.translate(x, y)
                        if (angle != 0f) canvas.rotate(angle)
                        if (flip) canvas.scale(-1f, 1f)
                        rect.set(-w / 2, -h / 2, w / 2, h / 2)
                        imagePaint.alpha = (255 * (alpha * op).coerceIn(0f, 1f)).roundToInt()
                        canvas.drawBitmap(img, null, rect, imagePaint)
                        canvas.restore()
                    } else {
                        emoji(canvas, name, x, y, angle, size, alpha * op, flip)
                    }
                }
                else -> return   // corrupt frame
            }
        }
    }

    private fun paint(color: Int, alpha: Float, outline: Float): Paint {
        val p = if (outline > 0f) stroke.also { it.strokeWidth = outline } else fill
        p.color = color
        p.alpha = (Color.alpha(color) * alpha.coerceIn(0f, 1f)).roundToInt()
        return p
    }

    private fun text(canvas: Canvas, s: String, x: Float, y: Float, angle: Float, size: Float,
                     color: Int, alpha: Float, flip: Boolean) {
        textPaint.textSize = max(1f, size)
        textPaint.color = color
        textPaint.alpha = (Color.alpha(color) * alpha.coerceIn(0f, 1f)).roundToInt()
        val fm = textPaint.fontMetrics
        canvas.save()
        canvas.translate(x, y)
        if (angle != 0f) canvas.rotate(angle)
        if (flip) canvas.scale(-1f, 1f)
        canvas.drawText(s, 0f, -(fm.ascent + fm.descent) / 2, textPaint)
        canvas.restore()
    }

    /**
     * An emoji sprite. Drawn from a picture made once per emoji: color emoji drawn as text are
     * rasterized again for every new size, and sprites change size every frame (things coming
     * nearer in a 2.5D road), which cost most of a frame on a budget phone.
     */
    private fun emoji(canvas: Canvas, s: String, x: Float, y: Float, angle: Float, size: Float,
                      alpha: Float, flip: Boolean) {
        // A picture per size step (32, 64 … 512 px on screen): a big emoji stays sharp
        var px = EMOJI_MIN_PX
        val onScreen = size * scale
        while (px < onScreen && px < EMOJI_MAX_PX) px *= 2
        val bmp = emojis.getOrPut("$px\u0000$s") {
            textPaint.textSize = px.toFloat()
            textPaint.color = Color.WHITE
            textPaint.alpha = 255
            val fm = textPaint.fontMetrics
            val w = max(1, textPaint.measureText(s).roundToInt())
            val h = max(1, (fm.descent - fm.ascent).roundToInt())
            Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).also {
                Canvas(it).drawText(s, w / 2f, -fm.ascent, textPaint)
            }
        }
        // The same box as drawText(s) at this size would take, centered on x, y
        val k = size / px
        val w = bmp.width * k
        val h = bmp.height * k
        canvas.save()
        canvas.translate(x, y)
        if (angle != 0f) canvas.rotate(angle)
        if (flip) canvas.scale(-1f, 1f)
        rect.set(-w / 2, -h / 2, w / 2, h / 2)
        imagePaint.alpha = (255 * alpha.coerceIn(0f, 1f)).roundToInt()
        canvas.drawBitmap(bmp, null, rect, imagePaint)
        canvas.restore()
    }

    /** A text's width is known only here: the program learns it for its edges and touches(). */
    private fun measure(s: String, size: Float) {
        val key = "$size\u0000$s"
        if (!measured.add(key)) return
        send(JSONObject().put("t", "measure").put("s", s).put("size", size.toDouble())
            .put("w", textPaint.measureText(s).toDouble()))
    }

    private fun image(name: String): Bitmap? = images.getOrPut(name) {
        val file = dir?.let { File(it, name) }?.takeIf { it.isFile } ?: return@getOrPut null
        val bmp = BitmapFactory.decodeFile(file.path) ?: return@getOrPut null
        send(JSONObject().put("t", "imgsize").put("name", name).put("w", bmp.width).put("h", bmp.height))
        bmp
    }

    private fun string(b: ByteBuffer, frame: ByteArray): String {
        val len = b.short.toInt() and 0xFFFF
        val s = String(frame, b.position(), len, Charsets.UTF_8)
        b.position(b.position() + len)
        return s
    }

    // ------------------------------------------------------------------ touch

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        val x = event.x / scale
        val y = event.y / scale
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                parent?.requestDisallowInterceptTouchEvent(true)
                downX = x; downY = y; downAt = SystemClock.uptimeMillis()
                send(JSONObject().put("t", "down").put("x", x.toDouble()).put("y", y.toDouble()))
            }
            MotionEvent.ACTION_MOVE ->
                send(JSONObject().put("t", "move").put("x", x.toDouble()).put("y", y.toDouble()))
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                val dx = x - downX
                val dy = y - downY
                val swipe = if (max(abs(dx), abs(dy)) > SWIPE_MIN && SystemClock.uptimeMillis() - downAt < SWIPE_MS) {
                    if (abs(dx) > abs(dy)) (if (dx > 0) "right" else "left") else (if (dy > 0) "down" else "up")
                } else null
                send(JSONObject().put("t", "up").put("x", x.toDouble()).put("y", y.toDouble())
                    .put("swipe", swipe ?: JSONObject.NULL))
            }
        }
        return true
    }


    private fun send(json: JSONObject) = sendInput(json.toString())

    private companion object {
        const val WIDTH = 400f
        const val MAX_DEPTH = 64
        /** Emoji pictures are made in power-of-two sizes between these (screen pixels). */
        const val EMOJI_MIN_PX = 32
        const val EMOJI_MAX_PX = 512

        const val SWIPE_MIN = 30f     // logical units
        const val SWIPE_MS = 700L

        const val BG_COLOR = 1
        const val BG_IMAGE = 2
        const val PUSH = 16
        const val POP = 17
        const val CIRCLE = 32
        const val RECT = 33
        const val LINE = 34
        const val POLYGON = 35
        const val TEXT = 36
        const val SPRITE = 37
    }
}
