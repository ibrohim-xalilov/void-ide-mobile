package uz.alien.voidide.editor.view

import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test
import org.junit.runner.RunWith
import uz.alien.voidide.editor.core.SmartScroll
import uz.alien.voidide.editor.view.CodeView
import uz.alien.voidide.editor.theme.EditorTheme

/** Our own code view draws in both modes and every theme (stage 2: showing code). */
@RunWith(AndroidJUnit4::class)
class CodeViewTest {

    private fun render(view: CodeView): Bitmap {
        view.measure(View.MeasureSpec.makeMeasureSpec(720, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(1200, View.MeasureSpec.EXACTLY))
        view.layout(0, 0, 720, 1200)
        return Bitmap.createBitmap(720, 1200, Bitmap.Config.ARGB_8888).also { view.draw(Canvas(it)) }
    }

    @Test
    fun anEmptyFileDraws() {
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            val context = InstrumentationRegistry.getInstrumentation().targetContext
            // A new file: setText("") changes nothing, yet its one empty line must draw
            val view = CodeView(context).apply { setText("") }
            render(view)
            view.insert("x = 1")
            assertEquals("x = 1", view.text)
            render(view)
        }
    }

    @Test
    fun doubleTapSelectsTheWordLikeOnALaptop() {
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            val context = InstrumentationRegistry.getInstrumentation().targetContext
            val word = "a_very_long_variable_name_right_here"
            val view = CodeView(context).apply { setText("$word = 1\nx = 2") }
            render(view)
            val t = android.os.SystemClock.uptimeMillis()
            fun send(action: Int, at: Long) {
                val e = android.view.MotionEvent.obtain(t, t + at, action, 360f, 10f, 0)
                view.onTouchEvent(e)
                e.recycle()
            }
            send(android.view.MotionEvent.ACTION_DOWN, 0)
            send(android.view.MotionEvent.ACTION_UP, 40)
            send(android.view.MotionEvent.ACTION_DOWN, 140)
            send(android.view.MotionEvent.ACTION_UP, 180)
            assertEquals(0, view.selectionStart)
            assertEquals(word.length, view.selectionEnd)
        }
    }

    @Test
    fun keyboardCompositionLeavesTheCursorAfterTheWord() {
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            val context = InstrumentationRegistry.getInstrumentation().targetContext
            val view = CodeView(context).apply { setText("# ▶ press, then") }
            render(view)
            view.setSelection(10)   // after "press,"
            val ic = view.onCreateInputConnection(android.view.inputmethod.EditorInfo())
            // What a keyboard does: spaces committed one by one, then a word composed letter by letter.
            repeat(10) { ic.commitText(" ", 1) }
            for (n in 1..7) ic.setComposingText("dhhhbbg".take(n), 1)
            ic.finishComposingText()
            assertEquals("# ▶ press,          dhhhbbg then", view.text)
            assertEquals(10 + 10 + 7, view.selectionEnd)   // right after the "g"
        }
    }

    @Test
    fun editsKeepLinesInStepAndUndoInSteps() {
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            val context = InstrumentationRegistry.getInstrumentation().targetContext
            val view = CodeView(context).apply { setText("if x:\n  pass") }
            render(view)
            view.setSelection(5)
            view.insert("\n")
            view.insert("  y = 1")
            assertEquals("if x:\n  y = 1\n  pass", view.text)
            assertEquals(1 to 7, view.position(view.selectionEnd))   // lines follow the text at once
            view.undo()
            assertEquals("if x:\n  pass", view.text)
            view.redo()
            assertEquals("if x:\n  y = 1\n  pass", view.text)
        }
    }

    @Test
    fun drawsCodeInBothModesAndAllThemes() {
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            val context = InstrumentationRegistry.getInstrumentation().targetContext
            val code = "def f(x):\n  \"\"\"doc\n  string\"\"\"\n  return f\"{x!r} 🌍 你好\"  # note\n" + "y = 1 + 2\n".repeat(200) +
                "z = " + "long_name + ".repeat(40) + "1\n"
            for (theme in EditorTheme.ALL) {
                val view = CodeView(context).apply { setText(code); this.theme = theme }
                for (wrap in listOf(false, true)) {
                    view.wrap = wrap
                    val bitmap = render(view)
                    // The background is the theme's, and something (code) is drawn over it.
                    assertEquals(theme.background, bitmap.getPixel(719, 1199))
                    val distinct = (0 until 720 step 4).flatMap { x -> (0 until 300 step 4).map { y -> bitmap.getPixel(x, y) } }.toSet()
                    assertNotEquals("nothing drawn: ${theme.id} wrap=$wrap", 1, distinct.size)
                }
                // Smart scroll to the far end of the long line and back does not throw.
                view.wrap = false
                view.reveal(204, 400, SmartScroll.Cause.Navigate, lineChanged = true)
                view.reveal(0, 0, SmartScroll.Cause.Navigate, lineChanged = true)
                assertEquals(code, view.text)
            }
        }
    }
}
