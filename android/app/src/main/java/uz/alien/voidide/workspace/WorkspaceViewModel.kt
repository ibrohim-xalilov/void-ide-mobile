package uz.alien.voidide.workspace

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.io.File
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import uz.alien.voidide.editor.assist.EditSession
import uz.alien.voidide.pytools.RuffFormatter
import uz.alien.voidide.pytools.ToolUnavailable
import uz.alien.voidide.pytools.TyClient
import uz.alien.voidide.runner.PythonRunner
import uz.alien.voidide.settings.SettingsRepository

/** Something the screen tells the user once (a snackbar), not state. */
sealed interface WorkspaceMessage {
    /** The code does not parse, so it cannot be formatted: ruff's own words. */
    data class FormatFailed(val message: String, val line: Int?) : WorkspaceMessage
    data class FormatUnavailable(val reason: ToolUnavailable) : WorkspaceMessage
}

/**
 * One open workspace. For now a scratch file kept in memory while the screen lives, run in the
 * scratch folder, with ty's help and ruff's formatting: project files and saving come with the
 * project store.
 */
class WorkspaceViewModel(
    private val settings: SettingsRepository,
    /** Completions, signatures and errors for the open file; started here, closed with us. */
    val ty: TyClient,
    private val formatter: RuffFormatter,
    /** The app's runner: it outlives the workspace (a warm interpreter for the next Run). */
    val runner: PythonRunner,
    /** Where the program runs: its files land there, and ty treats it as the project. */
    private val projectDir: File,
) : ViewModel() {

    /** The open file's name in its tab (projects bring several). */
    val fileName = PythonRunner.FILENAME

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
        // ty reads the libraries' sources, which the runner puts on disk while it warms up
        // (the first time ever): start ty after that, with errors as soon as it is up
        viewModelScope.launch {
            runner.status.first { it.phase != PythonRunner.Phase.Starting }
            ty.start()
            ty.updateText(session.state.text)
        }
        onTextChange(session.state.text)
        // The program asks: answer with what was typed ahead, if anything
        viewModelScope.launch {
            // Each time it starts waiting, once (not on every other change of the status)
            runner.status.map { it.phase }.distinctUntilChanged().collect { phase ->
                if (phase == PythonRunner.Phase.WaitingInput) typedAhead.removeFirstOrNull()?.let(runner::sendInput)
            }
        }
    }

    /** The code changed: the idle runner imports its heavy libraries ahead of the Run. */
    fun onTextChange(text: String) {
        runner.setPreloadHint(PythonRunner.heavyImports(text))
    }

    /**
     * Lines sent before the program asked: each goes to the next input(), in order, of this run
     * or the next one (as typing ahead in a terminal).
     */
    private val typedAhead = ArrayDeque<String>()

    fun run() {
        runner.run(session.state.text, cwd = projectDir)
    }

    /** A line from the console's input: now if the program waits for it, else when it asks. */
    fun sendInput(line: String) {
        if (runner.status.value.phase == PythonRunner.Phase.WaitingInput) runner.sendInput(line)
        else typedAhead.addLast(line)
    }

    fun stop() = runner.stop()

    /** A traceback's "line N" was tapped: the cursor goes to the start of that line. */
    fun goToLine(line: Int) {
        session.moveCursor(session.lineStart(line))
        _revision.value++
    }

    fun clearConsole() = runner.clearConsole()

    fun closeCanvas() = runner.closeCanvas()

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
    |# A scratch file: press ▶ to run it.
    |
    |def greet(name: str = "world") -> str:
    |  ""${'"'}Say hello.""${'"'}
    |  return f"Hello, {name}!"
    |
    |
    |name = input("Your name: ")
    |print(greet(name))
    |""".trimMargin()
