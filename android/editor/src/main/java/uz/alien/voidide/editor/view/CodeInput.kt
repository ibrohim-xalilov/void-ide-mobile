package uz.alien.voidide.editor.view

import android.text.Editable
import android.text.Selection
import android.view.KeyEvent
import android.view.inputmethod.BaseInputConnection
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.ExtractedText
import android.view.inputmethod.ExtractedTextRequest

/**
 * The keyboard's way into [CodeView]: the platform's BaseInputConnection works
 * on the view's Editable directly, so composing a word (underlined, replaced
 * as the keyboard guesses) behaves exactly as in any Android text field. This
 * class only groups the keyboard's batch edits into one change for the view
 * and answers the few questions keyboards ask about the text.
 */
internal class CodeInput(private val view: CodeView) : BaseInputConnection(view, true) {

    private var batch = 0

    override fun getEditable(): Editable = view.buffer

    override fun beginBatchEdit(): Boolean {
        batch++
        view.beginBatch()
        return true
    }

    override fun endBatchEdit(): Boolean {
        if (batch > 0) {
            batch--
            view.endBatch()
        }
        return batch > 0
    }

    override fun closeConnection() {
        while (batch > 0) endBatchEdit()
        super.closeConnection()
    }

    override fun commitText(text: CharSequence?, newCursorPosition: Int): Boolean {
        view.beforeKeyboardEdit()
        return super.commitText(text, newCursorPosition)
    }

    override fun setComposingText(text: CharSequence?, newCursorPosition: Int): Boolean {
        view.beforeKeyboardEdit()
        return super.setComposingText(text, newCursorPosition)
    }

    override fun deleteSurroundingText(beforeLength: Int, afterLength: Int): Boolean {
        view.beforeKeyboardEdit()
        return super.deleteSurroundingText(beforeLength, afterLength)
    }

    /** Some keyboards send Enter as an editor action instead of a key. */
    override fun performEditorAction(actionCode: Int): Boolean {
        view.onKeyDown(KeyEvent.KEYCODE_ENTER, KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_ENTER))
        return true
    }

    override fun performContextMenuAction(id: Int): Boolean = view.contextAction(id)

    /** Keyboards with cursor control (space-bar swipe) read the whole text and selection. */
    override fun getExtractedText(request: ExtractedTextRequest?, flags: Int): ExtractedText {
        val buffer = view.buffer
        return ExtractedText().apply {
            text = buffer.toString()
            startOffset = 0
            partialStartOffset = -1
            partialEndOffset = -1
            selectionStart = Selection.getSelectionStart(buffer)
            selectionEnd = Selection.getSelectionEnd(buffer)
            this.flags = 0
        }
    }

    companion object {
        /**
         * Code is not prose: no autocorrect, capitals or word suggestions (on most keyboards,
         * a visible-password field is the only reliable way to say so), Enter is a new line.
         */
        fun configure(info: EditorInfo, selectionStart: Int, selectionEnd: Int) {
            info.inputType = EditorInfo.TYPE_CLASS_TEXT or EditorInfo.TYPE_TEXT_FLAG_MULTI_LINE or
                EditorInfo.TYPE_TEXT_FLAG_NO_SUGGESTIONS or EditorInfo.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD
            info.imeOptions = EditorInfo.IME_FLAG_NO_FULLSCREEN or EditorInfo.IME_FLAG_NO_EXTRACT_UI or
                EditorInfo.IME_FLAG_NO_ENTER_ACTION or EditorInfo.IME_ACTION_NONE
            info.initialSelStart = selectionStart
            info.initialSelEnd = selectionEnd
        }
    }
}
