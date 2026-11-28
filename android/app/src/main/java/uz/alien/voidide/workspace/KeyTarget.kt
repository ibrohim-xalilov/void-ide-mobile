package uz.alien.voidide.workspace

import android.view.KeyEvent
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.text.TextRange
import uz.alien.voidide.editor.view.CodeView

/**
 * Where the workspace's own keys type: the symbol row, the arrow pad and the top bar's undo
 * and redo work on whichever field the shown page has (the code, the console's input line),
 * not on the code only.
 */
interface KeyTarget {
    /** Puts [text] at the cursor, replacing a selection, as typing it would. */
    fun type(text: String)

    /** An arrow key ([KeyEvent.KEYCODE_DPAD_LEFT] and its siblings). */
    fun arrow(keyCode: Int)

    fun undo()
    fun redo()

    /** Shows the cursor there (focus); the keyboard stays as it is. */
    fun focus()
}

/** The code editor: its own keys, so a bracket gets its pair as when typed. */
class CodeKeys(private val view: CodeView) : KeyTarget {
    override fun type(text: String) = view.insert(text)
    override fun arrow(keyCode: Int) {
        view.onKeyDown(keyCode, KeyEvent(KeyEvent.ACTION_DOWN, keyCode))
    }
    override fun undo() {
        view.undo()
    }
    override fun redo() {
        view.redo()
    }
    override fun focus() {
        if (!view.hasFocus()) view.requestFocus()
    }
}

/** A one-line text field (the console's input): up and down go to its start and end. */
class FieldKeys(private val state: TextFieldState, private val focusRequester: FocusRequester) : KeyTarget {
    override fun type(text: String) = state.edit {
        val start = selection.min
        replace(start, selection.max, text)
        selection = TextRange(start + text.length)
    }

    override fun arrow(keyCode: Int) = state.edit {
        val at = selection.end
        selection = TextRange(
            when (keyCode) {
                KeyEvent.KEYCODE_DPAD_LEFT -> (at - 1).coerceAtLeast(0)
                KeyEvent.KEYCODE_DPAD_RIGHT -> (at + 1).coerceAtMost(length)
                KeyEvent.KEYCODE_DPAD_UP -> 0
                else -> length
            },
        )
    }

    override fun undo() = state.undoState.undo()
    override fun redo() = state.undoState.redo()
    override fun focus() {
        focusRequester.requestFocus()
    }
}
