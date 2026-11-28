package uz.alien.voidide.workspace

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import uz.alien.voidide.editor.assist.EditSession
import uz.alien.voidide.pytools.RuffFormatter
import uz.alien.voidide.pytools.ToolUnavailable
import uz.alien.voidide.pytools.TyClient
import uz.alien.voidide.settings.SettingsRepository

/** Something the screen tells the user once (a snackbar), not state. */
sealed interface WorkspaceMessage {
    /** The code does not parse, so it cannot be formatted: ruff's own words. */
    data class FormatFailed(val message: String, val line: Int?) : WorkspaceMessage
    data class FormatUnavailable(val reason: ToolUnavailable) : WorkspaceMessage
}

/**
 * One open workspace. For now a scratch file kept in memory while the screen lives, with ty's
 * help and ruff's formatting: project files, saving and running come with the next modules.
 */
class WorkspaceViewModel(
    private val settings: SettingsRepository,
    /** Completions, signatures and errors for the open file; started here, closed with us. */
    val ty: TyClient,
    private val formatter: RuffFormatter,
) : ViewModel() {

    /** The open document and its editing help; outlives the editor view (rotation). */
    val session = EditSession(SCRATCH)

    /**
     * Counts changes made to [session] from outside the editor (formatting): the editor then
     * takes the session's text, as one undoable step.
     */
    private val _revision = MutableStateFlow(0)
    val revision: StateFlow<Int> = _revision.asStateFlow()

    // The view's own state while pinching, saved behind it: the stored value never pulls the
    // size back mid-gesture
    private val _textSize = MutableStateFlow(SettingsRepository.EDITOR_TEXT_SP_DEFAULT)
    val textSize: StateFlow<Float> = _textSize.asStateFlow()

    private val _messages = Channel<WorkspaceMessage>(Channel.BUFFERED)
    val messages: Flow<WorkspaceMessage> = _messages.receiveAsFlow()

    private var formatting = false

    init {
        viewModelScope.launch { _textSize.value = settings.editorTextSize.first() }
        ty.start()
        ty.updateText(session.state.text)   // errors as soon as ty is up
    }

    fun changeTextSize(sp: Float) {
        _textSize.value = sp
        viewModelScope.launch { settings.setEditorTextSize(sp) }
    }

    /** Formats the whole file with ruff, keeping the cursor on the same code. */
    fun format() {
        if (formatting) return
        formatting = true
        val before = session.state
        viewModelScope.launch {
            try {
                val outcome = withContext(Dispatchers.IO) { formatter.format(before.text) }
                when (outcome) {
                    is RuffFormatter.Outcome.Formatted -> {
                        // Typed on meanwhile: that text is newer than the formatted one
                        if (session.state.text != before.text || outcome.text == before.text) return@launch
                        session.load(outcome.text, RuffFormatter.mapCursor(before.text, before.end, outcome.text))
                        ty.updateText(outcome.text)
                        _revision.value++
                    }
                    is RuffFormatter.Outcome.Failed -> _messages.send(WorkspaceMessage.FormatFailed(outcome.message, outcome.line))
                    is RuffFormatter.Outcome.Unavailable -> _messages.send(WorkspaceMessage.FormatUnavailable(outcome.reason))
                }
            } finally {
                formatting = false
            }
        }
    }

    override fun onCleared() {
        ty.close()
    }
}

private val SCRATCH = """
    |# Scratch file: running comes later.
    |
    |def greet(name: str = "world") -> str:
    |  ""${'"'}Say hello.""${'"'}
    |  return f"Hello, {name}!"
    |
    |
    |for word in ["Python", "phone", "Void"]:
    |  print(greet(word))
    |""".trimMargin()
