package uz.alien.voidide.workspace

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import uz.alien.voidide.editor.assist.EditSession
import uz.alien.voidide.editor.core.Language
import uz.alien.voidide.projects.EnvFile
import uz.alien.voidide.projects.ProjectException
import uz.alien.voidide.projects.ProjectStore
import uz.alien.voidide.pytools.RuffFormatter
import uz.alien.voidide.pytools.ToolUnavailable
import uz.alien.voidide.pytools.TyClient
import uz.alien.voidide.runner.PythonRunner
import uz.alien.voidide.settings.SettingsRepository
import java.io.File

/** Something the screen tells the user once (a snackbar), not state. */
sealed interface WorkspaceMessage {
    /** The code does not parse, so it cannot be formatted: ruff's own words. */
    data class FormatFailed(val message: String, val line: Int?) : WorkspaceMessage
    data class FormatUnavailable(val reason: ToolUnavailable) : WorkspaceMessage
    /** A file action the project store refused. */
    data class FileRefused(val reason: ProjectException.Reason, val path: String) : WorkspaceMessage
    /** The sample was changed: it is now the learner's own project, called [name]. */
    data class Kept(val name: String) : WorkspaceMessage
}

/**
 * One open project: its files (open ones as tabs, each with its editing session), saved to disk
 * a moment after each change, run from main.py with the project's .env, with ty's help and
 * ruff's formatting.
 */
class WorkspaceViewModel(
    private val settings: SettingsRepository,
    private val store: ProjectStore,
    projectId: String,
    tyFor: (File) -> TyClient,
    private val formatter: RuffFormatter,
    /** The app's runner: it outlives the workspace (a warm interpreter for the next Run). */
    val runner: PythonRunner,
) : ViewModel() {

    private val _project = MutableStateFlow(store.get(projectId)?.let(store::touch))
    /**
     * The project, or null if it is gone (deleted meanwhile): the screen then goes back. A
     * sample's draft until its first change, then the learner's own (see [ProjectStore.keep]):
     * the same folder, so nothing else here changes.
     */
    val projectState: StateFlow<ProjectStore.Project?> = _project.asStateFlow()
    private val project: ProjectStore.Project? get() = _project.value
    private val dir: File = project?.dir ?: File(projectId)

    /** A draft's files as the sample has them: a text that differs is a change. */
    private val sampleFiles: Map<String, String> = project?.takeIf { it.sample != null }?.let { p ->
        store.tree(p).filter { !it.isDir && it.isText }.associate { it.path to store.read(p, it.path) }
    }.orEmpty()

    /** Completions, signatures and errors for the shown file; started here, closed with us. */
    val ty: TyClient = tyFor(dir)

    private val _tree = MutableStateFlow<List<ProjectStore.Node>>(emptyList())
    val tree: StateFlow<List<ProjectStore.Node>> = _tree.asStateFlow()

    private val _openFiles = MutableStateFlow<List<String>>(emptyList())
    /** The files open as tabs (paths in the project). */
    val openFiles: StateFlow<List<String>> = _openFiles.asStateFlow()

    private val _current = MutableStateFlow<String?>(null)
    /** The file shown on the code page. */
    val current: StateFlow<String?> = _current.asStateFlow()

    /** Each open file's text and editing help; outlives the editor views (rotation, tab switches). */
    private val sessions = HashMap<String, EditSession>()
    private val saveJobs = HashMap<String, Job>()

    /**
     * Counts changes made to a session from outside its editor (formatting, a traceback's line):
     * the editors then take their session's text, as one undoable step.
     */
    private val _revision = MutableStateFlow(0)
    val revision: StateFlow<Int> = _revision.asStateFlow()

    // The view's own state while pinching, saved behind it: the stored value never pulls the
    // size back mid-gesture
    private val _wrap = MutableStateFlow(false)
    /** Long lines wrap (the menu's toggle, remembered for every project). */
    val wrap: StateFlow<Boolean> = _wrap.asStateFlow()

    private val _arrowKeys = MutableStateFlow(true)
    /** The floating arrow keys show (the menu's toggle, remembered). */
    val arrowKeys: StateFlow<Boolean> = _arrowKeys.asStateFlow()

    private val _textSize = MutableStateFlow(SettingsRepository.EDITOR_TEXT_SP_DEFAULT)
    val textSize: StateFlow<Float> = _textSize.asStateFlow()

    private val _messages = Channel<WorkspaceMessage>(Channel.BUFFERED)
    val messages: Flow<WorkspaceMessage> = _messages.receiveAsFlow()

    private var formatting = false

    /**
     * Lines sent before the program asked: each goes to the next input(), in order, of this run
     * or the next one (as typing ahead in a terminal).
     */
    private val typedAhead = ArrayDeque<String>()

    private val _breakpoints = MutableStateFlow<Map<String, Set<Int>>>(emptyMap())
    /** Each file's breakpoints: lines from 0 (as the editor counts them). Kept while the project is open. */
    val breakpoints: StateFlow<Map<String, Set<Int>>> = _breakpoints.asStateFlow()

    private val _page = MutableStateFlow<String?>(null)
    /** The project's HTML file shown as a web page (▶ without a main.py), or null. */
    val page: StateFlow<String?> = _page.asStateFlow()

    private val _pageRevision = MutableStateFlow(0)
    /** Goes up when the page must load again: ▶, or its files changed (live). */
    val pageRevision: StateFlow<Int> = _pageRevision.asStateFlow()
    private var pageReload: Job? = null

    /** The Python file the last run started from: the runner calls it main.py. */
    private var runEntry: String? = null

    /** The file the current Debug run started from: the runner calls it main.py. */
    private var debugEntry: String? = null

    init {
        viewModelScope.launch { _textSize.value = settings.editorTextSize.first() }
        viewModelScope.launch { _wrap.value = settings.editorWrap.first() }
        viewModelScope.launch { _arrowKeys.value = settings.arrowKeys.first() }
        val opened = project
        if (opened != null) {
            refreshTreeNow()
            // What ▶ starts first: a Python program, a page, a JavaScript program; else any text file
            val first = listOf(ProjectStore.MAIN, INDEX, MAIN_JS).firstOrNull { store.exists(opened, it) }
                ?: _tree.value.firstOrNull { !it.isDir && it.isText }?.path
            first?.let(::open)
            // ty reads the libraries' sources, which the runner puts on disk while it warms up
            // (the first time ever): start ty after that, with errors as soon as it is up
            viewModelScope.launch {
                runner.status.first { it.phase != PythonRunner.Phase.Starting }
                ty.start()
                _current.value?.let(::showInTy)
            }
            sessions[ProjectStore.MAIN]?.let { onTextChange(ProjectStore.MAIN, it.state.text) }
        }
        // The program asks: answer with what was typed ahead, if anything
        viewModelScope.launch {
            // Each time it starts waiting, once (not on every other change of the status)
            runner.status.map { it.phase }.distinctUntilChanged().collect { phase ->
                if (phase == PythonRunner.Phase.WaitingInput) typedAhead.removeFirstOrNull()?.let(runner::sendInput)
            }
        }
    }

    // --- Files -----------------------------------------------------------------

    /** [path]'s session, read from disk the first time. */
    fun session(path: String): EditSession = sessions.getOrPut(path) {
        val text = project?.let { runCatching { store.read(it, path) }.getOrNull() }.orEmpty()
        EditSession(text).also { it.language = Language.of(path) }
    }

    fun isPython(path: String) = path.endsWith(".py")

    /** Opens [path] as a tab (or shows its tab) on the code page. */
    fun open(path: String) {
        if (path !in _openFiles.value) _openFiles.value = _openFiles.value + path
        session(path)
        _current.value = path
        showInTy(path)
    }

    /** Closes [path]'s tab, after saving it; the next tab (or the one before) is shown. */
    fun close(path: String) {
        val files = _openFiles.value
        val at = files.indexOf(path).takeIf { it >= 0 } ?: return
        saveNow(path)
        sessions.remove(path)
        _openFiles.value = files - path
        if (_current.value == path) {
            val next = _openFiles.value.getOrNull(at) ?: _openFiles.value.getOrNull(at - 1)
            _current.value = next
            next?.let(::showInTy)
        }
    }

    /** Closes every tab but [path]'s (which is then shown). */
    fun closeOthers(path: String) {
        _openFiles.value.filter { it != path }.forEach(::close)
        open(path)
    }

    /**
     * The code changed in [path]'s editor: saved a moment later; main.py's heavy imports preload;
     * a shown web page loads again when typing pauses.
     */
    fun onTextChange(path: String, text: String) {
        if (path == ProjectStore.MAIN) runner.setPreloadHint(PythonRunner.heavyImports(text))
        if (text != sampleFiles[path]) keep()
        val p = project ?: return
        if (_page.value != null && Language.of(path) in WEB_LANGUAGES) {
            pageReload?.cancel()
            pageReload = viewModelScope.launch {
                delay(PAGE_RELOAD_DELAY_MS)
                saveAll()   // the page reads its files from disk
                _pageRevision.value++
            }
        }
        saveJobs[path]?.cancel()
        saveJobs[path] = viewModelScope.launch {
            delay(SAVE_DELAY_MS)
            withContext(Dispatchers.IO) { runCatching { store.write(p, path, text) } }
        }
    }

    fun createFile(path: String) = fileAction {
        val created = store.createFile(it, path)
        refreshTreeNow()
        open(created)
    }

    fun createFolder(path: String) = fileAction {
        store.createFolder(it, path)
        refreshTreeNow()
    }

    /** Renames [path]'s last part; open tabs under it follow. */
    fun rename(path: String, newName: String) = fileAction { p ->
        saveAll()
        val renamed = store.renamePath(p, path, newName)
        fun moved(old: String) = when {
            old == path -> renamed
            old.startsWith("$path/") -> renamed + old.removePrefix(path)
            else -> old
        }
        sessions.keys.toList().forEach { old -> moved(old).takeIf { it != old }?.let { sessions[it] = sessions.remove(old)!! } }
        _openFiles.value = _openFiles.value.map(::moved)
        _current.value = _current.value?.let(::moved)
        _breakpoints.value = _breakpoints.value.mapKeys { (file, _) -> moved(file) }
        refreshTreeNow()
        _current.value?.let(::showInTy)
    }

    /** Deletes [path] (a folder with all in it); its tabs close without saving. */
    fun delete(path: String) = fileAction { p ->
        fun under(file: String) = file == path || file.startsWith("$path/")
        _openFiles.value.filter(::under).forEach { file ->
            saveJobs.remove(file)?.cancel()
            sessions.remove(file)
        }
        val wasShown = _current.value?.let(::under) == true
        _openFiles.value = _openFiles.value.filterNot(::under)
        _breakpoints.value = _breakpoints.value.filterKeys { !under(it) }
        if (wasShown) _current.value = _openFiles.value.firstOrNull()?.also(::showInTy)
        store.deletePath(p, path)
        refreshTreeNow()
    }

    private fun fileAction(action: (ProjectStore.Project) -> Unit) {
        keep()
        val p = project ?: return
        try {
            action(p)
        } catch (e: ProjectException) {
            _messages.trySend(WorkspaceMessage.FileRefused(e.reason, e.path))
        }
    }

    /** A sample's draft, changed: from now on the learner's own project. */
    private fun keep() {
        val p = project?.takeIf { it.sample != null } ?: return
        val kept = runCatching { store.keep(p) }.getOrNull() ?: return
        _project.value = kept
        _messages.trySend(WorkspaceMessage.Kept(kept.name))
    }

    private fun refreshTreeNow() {
        project?.let { _tree.value = store.tree(it) }
    }

    /** ty follows the shown file: its completions and errors are for that one. */
    private fun showInTy(path: String) {
        val p = project ?: return
        if (!isPython(path)) return
        ty.openDocument(store.resolve(p, path))
        ty.updateText(session(path).state.text)
    }

    private fun saveNow(path: String) {
        val p = project ?: return
        saveJobs.remove(path)?.cancel()
        sessions[path]?.let { runCatching { store.write(p, path, it.state.text) } }
    }

    /** Every open file to disk now (before a run, a rename, leaving). */
    private fun saveAll() = sessions.keys.toList().forEach(::saveNow)

    // --- Running ----------------------------------------------------------------

    /**
     * Saves everything, then runs main.py (or, without one, the shown Python file) in the
     * project's folder, with the values of its .env in os.environ. A [debug] run stops at the
     * breakpoints (or at its first line when there are none): see [resume].
     */
    /** What ▶ started: a Python program (in the runner), a web page, or a JavaScript program. */
    sealed interface Started {
        data object Python : Started
        data object Page : Started
        /** [entry] is to be run by the screen's [ScriptHost] (it needs a browser). */
        data class Script(val entry: String) : Started
    }

    /**
     * Runs [file], or the project's own program when null ([entry]): saved first. A Python file
     * runs in the runner (from its folder, with the project's .env in os.environ; a [debug] run
     * stops at the breakpoints, see [resume]); an HTML file shows as a page; a JavaScript file is
     * for the screen's [ScriptHost] to run (it needs a browser).
     */
    fun run(debug: Boolean = false, file: String? = null): Started? {
        val p = project ?: return null
        saveAll()
        val target = file ?: entry() ?: return null
        when (Language.of(target)) {
            Language.Html -> {
                _page.value = target
                _pageRevision.value++
                return Started.Page
            }
            Language.JavaScript -> {
                _page.value = null
                return Started.Script(target)
            }
            else -> {}
        }
        _page.value = null
        val env = if (store.exists(p, ProjectStore.ENV)) EnvFile.parse(store.read(p, ProjectStore.ENV)) else emptyMap()
        runEntry = target
        debugEntry = target.takeIf { debug }
        runner.run(session(target).state.text, env = env, cwd = p.dir, breakpoints = if (debug) runnerBreakpoints(target) else null)
        return Started.Python
    }

    /**
     * What ▶ runs, whichever file is shown: the project's program (main.py, else its page
     * index.html, else main.js), or in a project without one the shown file, if it can run.
     */
    fun entry(): String? {
        val p = project ?: return null
        return listOf(ProjectStore.MAIN, INDEX, MAIN_JS).firstOrNull { store.exists(p, it) }
            ?: _current.value?.takeIf(::canRun)
    }

    /** Python, a page or a JavaScript program: a file ▶ can start. */
    fun canRun(path: String) = Language.of(path) in RUNNABLE


    /**
     * The project's file a web page asks for ([path] as in its address), or null: none, or
     * hidden (.env and .void/ never leave the project), or outside it. Called off the main thread.
     */
    fun pageFile(path: String): File? {
        val base = project?.dir?.canonicalFile ?: return null
        val name = path.trimStart('/')
        if (name.isEmpty() || name.split('/').any { it.startsWith(".") }) return null
        val file = File(base, name).canonicalFile
        return file.takeIf { it.path.startsWith(base.path + File.separator) && it.isFile }
    }


    /** A paused Debug run goes on by [step], with the breakpoints as they are now. */
    fun resume(step: PythonRunner.Step) {
        runner.resume(step, runnerBreakpoints(debugEntry ?: ProjectStore.MAIN))
    }

    fun setBreakpoints(path: String, lines: Set<Int>) {
        _breakpoints.value = if (lines.isEmpty()) _breakpoints.value - path else _breakpoints.value + (path to lines)
    }

    /** The project's file a Debug stop names: the runner calls the run file main.py. */
    fun pausedFile(pause: PythonRunner.Pause): String = projectFile(pause.file)

    /** The project's file the runner names [name] (it calls the run file main.py). */
    fun projectFile(name: String): String =
        if (name == PythonRunner.FILENAME) debugEntry ?: runEntry ?: ProjectStore.MAIN else name

    /** The breakpoints as the runner counts them: [entry] as main.py, lines from 1. */
    private fun runnerBreakpoints(entry: String): Map<String, Set<Int>> =
        _breakpoints.value.filterKeys(::isPython).entries.associate { (file, lines) ->
            (if (file == entry) PythonRunner.FILENAME else file) to lines.mapTo(mutableSetOf()) { it + 1 }
        }

    /** A line from the console's input: now if the program waits for it, else when it asks. */
    fun sendInput(line: String) {
        if (runner.status.value.phase == PythonRunner.Phase.WaitingInput) runner.sendInput(line)
        else typedAhead.addLast(line)
    }

    fun stop() = runner.stop()

    /** A Debug stop or a call in its stack was tapped: [path]'s tab (the editor shows the stopped line itself). */
    fun showPaused(path: String) {
        if (project?.let { store.exists(it, path) } == true) open(path)
    }

    /** A traceback's "line N" (of main.py) or a call in a Debug stop's stack was tapped: its tab, the cursor at that line's start. */
    fun goToLine(line: Int, path: String = ProjectStore.MAIN) {
        if (project?.let { store.exists(it, path) } != true) return
        open(path)
        val session = session(path)
        session.moveCursor(session.lineStart(line))
        _revision.value++
    }

    fun clearConsole() = runner.clearConsole()

    fun closeCanvas() = runner.closeCanvas()

    fun toggleWrap() {
        val on = !_wrap.value
        _wrap.value = on
        viewModelScope.launch { settings.setEditorWrap(on) }
    }

    fun toggleArrowKeys() {
        val on = !_arrowKeys.value
        _arrowKeys.value = on
        viewModelScope.launch { settings.setArrowKeys(on) }
    }

    fun changeTextSize(sp: Float) {
        _textSize.value = sp
        viewModelScope.launch { settings.setEditorTextSize(sp) }
    }

    /** Formats the shown Python file with ruff, keeping the cursor on the same code. */
    fun format() {
        val path = _current.value?.takeIf(::isPython) ?: return
        if (formatting) return
        formatting = true
        val session = session(path)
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
                        onTextChange(path, outcome.text)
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
        saveAll()
        ty.close()
    }

    private companion object {
        /** Typing pauses this long and the file is on disk. */
        const val SAVE_DELAY_MS = 400L
        /** Typing pauses this long and the shown web page loads again. */
        const val PAGE_RELOAD_DELAY_MS = 500L
        /** The page ▶ shows when the shown file is not one. */
        const val INDEX = "index.html"
        /** The program ▶ runs in a JavaScript project when the shown file is not one. */
        const val MAIN_JS = "main.js"
        val WEB_LANGUAGES = setOf(Language.Html, Language.Css, Language.JavaScript)
        val RUNNABLE = setOf(Language.Python, Language.Html, Language.JavaScript)
    }
}
