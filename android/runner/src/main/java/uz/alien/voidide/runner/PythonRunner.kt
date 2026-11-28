package uz.alien.voidide.runner

import android.app.ActivityManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.Message
import android.os.Messenger
import android.os.Process
import android.os.RemoteException
import android.os.SystemClock
import android.os.Bundle
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import org.json.JSONObject
import java.io.File

/**
 * App-side handle to the `:runner` process.
 *
 * Lifecycle of one runner process: spawn -> warm up Python -> READY -> run one
 * program -> killed. After every run or Stop a fresh process is spawned right
 * away, so the next Run starts instantly and in a clean interpreter.
 *
 * Public methods may be called from any thread; all work happens on the main thread.
 */
class PythonRunner(context: Context) {

    enum class Phase { Starting, Ready, Running, WaitingInput, Failed }

    data class Status(
        val phase: Phase = Phase.Starting,
        val pythonVersion: String? = null,
        val pid: Int? = null,
        /** From spawning the process until Python is ready. */
        val startupMs: Long? = null,
        val lastRunMs: Long? = null,
        val lastExitCode: Int? = null,
        val completedRuns: Int = 0,
        val error: String? = null,
        /** Set while the program has a canvas open (and after it ends, until closed). */
        val canvas: CanvasSize? = null,
        /** Modules the warm runner is importing ahead of time / has imported. */
        val preloading: List<String> = emptyList(),
        val preloaded: List<String> = emptyList(),
        val preloadMs: Long? = null,
        /** The program serves HTTP here (seen in its output), e.g. "http://127.0.0.1:8000". */
        val serverUrl: String? = null,
    )

    data class CanvasSize(val width: Int, val height: Int)

    enum class Stream { Out, Err, In, System }

    /**
     * The runner's own lines in the console (a run began, ended, was stopped...). Facts, not
     * text: the app says them in the user's language.
     */
    sealed interface Note {
        /** A run began; [file] is the program's name. */
        data class Started(val file: String) : Note
        /** Stop before a waiting run could start. */
        data object Cancelled : Note
        data object Stopped : Note
        data class Finished(val exitCode: Int, val ms: Long) : Note
        /** The runner process died during the run (usually out of memory). */
        data object Crashed : Note
        /** Python could not start, or the runner could not be reached; [detail] is technical. */
        data class Failed(val detail: String?) : Note
    }
    /** How a stderr line is shown: see [stderrKind]. */
    enum class ErrKind { Info, Warning, Error }
    data class Span(val stream: Stream, val text: String)
    /** One console line: output [spans], or a runner [note] (then [spans] is empty). */
    data class Line(val spans: List<Span>, val note: Note? = null) {
        val text: String get() = spans.joinToString("") { it.text }
    }

    private val app = context.applicationContext
    private val main = Handler(Looper.getMainLooper())
    private val runnerProcessName = app.packageName + ":runner"
    /** Where a program runs when the caller does not say (tests, old callers). */
    private val defaultDir = File(app.filesDir, "scratch")

    private val _status = MutableStateFlow(Status())
    val status: StateFlow<Status> = _status.asStateFlow()

    private val consoleBuffer = ConsoleBuffer()
    private val _console = MutableStateFlow<List<Line>>(emptyList())
    val console: StateFlow<List<Line>> = _console.asStateFlow()

    // Main thread only.
    private var session: Session? = null
    private var spawnedAt = 0L
    private var pendingCode: String? = null
    private var pendingEnv: Map<String, String> = emptyMap()
    private var pendingCwd: File? = null
    private var preloadHint: List<String> = emptyList()
    private var frameSink: FrameSink? = null
    private var pendingFrame: Pair<Session, ByteArray>? = null   // arrived before a sink was attached
    private var started = false
    private var closed = false

    fun start() = onMain {
        if (started || closed) return@onMain
        started = true
        spawn()
    }

    /** [env] is added to the program's os.environ (e.g. BOT_TOKEN, kept out of the code). */
    /**
     * Runs [code] as main.py in [cwd] (the project folder: its other files can
     * be imported, and files it writes land there).
     */
    fun run(code: String, env: Map<String, String> = emptyMap(), cwd: File? = null) = onMain {
        if (closed) return@onMain
        val phase = _status.value.phase
        if (phase == Phase.Running || phase == Phase.WaitingInput || pendingCode != null) return@onMain
        note(Note.Started(FILENAME))
        pendingFrame = null
        _status.update { it.copy(canvas = null, serverUrl = null) }
        val s = session
        when {
            phase == Phase.Ready && s?.messenger != null -> startRun(s, code, env, cwd)
            phase == Phase.Failed -> { pendingCode = code; pendingEnv = env; pendingCwd = cwd; recycle() }
            else -> { pendingCode = code; pendingEnv = env; pendingCwd = cwd }   // runs once the warm-up finishes
        }
    }

    fun sendInput(line: String) = onMain {
        val s = session ?: return@onMain
        if (_status.value.phase != Phase.WaitingInput) return@onMain
        print(Stream.In, line + "\n")
        sendTo(s, Message.obtain(null, Protocol.MSG_INPUT).apply {
            data = Bundle().apply { putString(Protocol.KEY_TEXT, line) }
        })
        _status.update { it.copy(phase = Phase.Running) }
    }

    fun stop() = onMain {
        if (pendingCode != null) {
            pendingCode = null
            note(Note.Cancelled)
        }
        val phase = _status.value.phase
        if (phase == Phase.Running || phase == Phase.WaitingInput) {
            note(Note.Stopped)
            recycle()
        }
    }

    /**
     * Heavy modules the current code imports. The idle runner imports them in
     * advance, so the run does not pay for it (aiogram: ~20 s on a budget phone).
     */
    fun setPreloadHint(modules: List<String>) = onMain {
        if (modules == preloadHint) return@onMain
        preloadHint = modules
        sendPreloadIfIdle()
    }

    private fun sendPreloadIfIdle() {
        val s = session ?: return
        if (_status.value.phase != Phase.Ready || s.messenger == null) return
        val missing = preloadHint - s.preloadSent
        if (missing.isEmpty()) return
        s.preloadSent += missing
        _status.update { it.copy(preloading = it.preloading + missing) }
        sendTo(s, Message.obtain(null, Protocol.MSG_PRELOAD).apply {
            data = Bundle().apply { putString(Protocol.KEY_MODULES, missing.joinToString(",")) }
        })
    }

    /** Called by the UI once a [CanvasView] for the open canvas exists. */
    fun attachCanvas(sink: FrameSink) = onMain {
        frameSink = sink
        pendingFrame?.let { (s, frame) -> pendingFrame = null; deliverFrame(s, frame) }
    }

    fun detachCanvas(sink: FrameSink) = onMain {
        if (frameSink === sink) frameSink = null
    }

    /** Hides the canvas; a still-running program keeps going without drawing. */
    fun closeCanvas() = onMain {
        _status.update { it.copy(canvas = null) }
        pendingFrame?.let { (s, _) -> pendingFrame = null; ackFrame(s, -1) }
    }

    fun clearConsole() = onMain {
        consoleBuffer.clear()
        _console.value = emptyList()
    }

    fun close() = onMain {
        if (closed) return@onMain
        closed = true
        val old = session ?: return@onMain
        session = null
        runCatching { app.unbindService(old) }
        (old.pid.takeIf { it > 0 } ?: findRunnerPid())?.let(Process::killProcess)
    }

    // --- Process lifecycle -------------------------------------------------

    private fun spawn() {
        if (closed) return
        val s = Session()
        session = s
        spawnedAt = SystemClock.elapsedRealtime()
        _status.update {
            // A new process: whatever the last one served is gone.
            it.copy(phase = Phase.Starting, pid = null, error = null, serverUrl = null,
                preloading = emptyList(), preloaded = emptyList(), preloadMs = null)
        }
        val bound = app.bindService(Intent(app, RunnerService::class.java), s, Context.BIND_AUTO_CREATE)
        if (!bound) fail("bindService failed")
    }

    /** Kills the current runner process and spawns a fresh one once it is really gone. */
    private fun recycle() {
        val old = session
        session = null
        _status.update { it.copy(phase = Phase.Starting, pid = null) }
        if (old == null) return spawn()
        runCatching { app.unbindService(old) }
        val pid = old.pid.takeIf { it > 0 } ?: findRunnerPid() ?: return spawn()
        Process.killProcess(pid)
        // Binding again before the system has noticed the death could reuse the
        // dying process, so wait until it disappears from the process list.
        awaitDeathThenSpawn(pid, SystemClock.elapsedRealtime() + DEATH_TIMEOUT_MS)
    }

    private fun awaitDeathThenSpawn(pid: Int, deadline: Long) {
        if (closed || session != null) return
        if (findRunnerPid() != pid || SystemClock.elapsedRealtime() > deadline) spawn()
        else main.postDelayed({ awaitDeathThenSpawn(pid, deadline) }, 25)
    }

    private fun findRunnerPid(): Int? =
        app.getSystemService(ActivityManager::class.java)
            ?.runningAppProcesses
            ?.firstOrNull { it.processName == runnerProcessName }
            ?.pid

    private fun fail(detail: String?) {
        pendingCode = null
        note(Note.Failed(detail))
        _status.update { it.copy(phase = Phase.Failed, error = detail) }
    }

    private fun startRun(s: Session, code: String, env: Map<String, String>, cwd: File?) {
        _status.update { it.copy(phase = Phase.Running) }
        sendTo(s, Message.obtain(null, Protocol.MSG_RUN).apply {
            data = Bundle().apply {
                putString(Protocol.KEY_CODE, code)
                putString(Protocol.KEY_CWD, (cwd ?: defaultDir).path)
                putString(Protocol.KEY_ENV, JSONObject(env).toString())
            }
        })
    }

    private fun sendTo(s: Session, msg: Message) {
        val target = s.messenger ?: return
        try {
            target.send(msg)
        } catch (_: RemoteException) {
            onRunnerDied(s)
        }
    }

    private fun onRunnerMessage(s: Session, msg: Message) {
        val data = msg.data
        when (msg.what) {
            Protocol.MSG_READY -> {
                s.pid = msg.arg1
                _status.update {
                    it.copy(
                        phase = Phase.Ready,
                        pid = msg.arg1,
                        pythonVersion = data.getString(Protocol.KEY_PY_VERSION),
                        startupMs = SystemClock.elapsedRealtime() - spawnedAt,
                    )
                }
                pendingCode?.let { pendingCode = null; startRun(s, it, pendingEnv, pendingCwd) } ?: sendPreloadIfIdle()
            }
            Protocol.MSG_FATAL -> fail(data.getString(Protocol.KEY_TEXT))
            Protocol.MSG_OUTPUT -> {
                val stream = if (data.getString(Protocol.KEY_STREAM) == "err") Stream.Err else Stream.Out
                print(stream, data.getString(Protocol.KEY_TEXT).orEmpty())
                sendTo(s, Message.obtain(null, Protocol.MSG_OUTPUT_ACK))
            }
            Protocol.MSG_CANVAS_OPEN ->
                _status.update { it.copy(canvas = CanvasSize(msg.arg1, msg.arg2)) }
            Protocol.MSG_FRAME -> {
                val frame = data.getByteArray(Protocol.KEY_FRAME) ?: ByteArray(0)
                when {
                    frameSink != null -> deliverFrame(s, frame)
                    _status.value.canvas != null -> pendingFrame = s to frame   // view is coming
                    else -> ackFrame(s, -1)   // canvas closed: let the program run on
                }
            }
            Protocol.MSG_PRELOADED -> {
                val modules = data.getString(Protocol.KEY_MODULES).orEmpty().split(",").filter { it.isNotEmpty() }
                _status.update {
                    it.copy(preloading = it.preloading - modules.toSet(), preloaded = it.preloaded + modules,
                        preloadMs = data.getLong(Protocol.KEY_DURATION_MS))
                }
            }
            Protocol.MSG_INPUT_REQUEST -> _status.update { it.copy(phase = Phase.WaitingInput) }
            Protocol.MSG_FINISHED -> {
                val exitCode = msg.arg1
                val ms = data.getLong(Protocol.KEY_DURATION_MS)
                note(Note.Finished(exitCode, ms))
                _status.update {
                    it.copy(lastRunMs = ms, lastExitCode = exitCode, completedRuns = it.completedRuns + 1)
                }
                recycle()
            }
        }
    }

    private fun deliverFrame(s: Session, frame: ByteArray) {
        val sink = frameSink ?: return ackFrame(s, -1)
        sink.showFrame(frame) { drawMicros -> onMain { ackFrame(s, drawMicros) } }
    }

    private fun ackFrame(s: Session, drawMicros: Int) {
        if (session === s) sendTo(s, Message.obtain(null, Protocol.MSG_FRAME_ACK, drawMicros, 0))
    }

    private fun onRunnerDied(s: Session) {
        if (session !== s) return
        val phase = _status.value.phase
        if (phase == Phase.Running || phase == Phase.WaitingInput) {
            note(Note.Crashed)
        }
        recycle()
    }

    private inner class Session : ServiceConnection {
        var messenger: Messenger? = null
        var pid = 0
        var preloadSent: List<String> = emptyList()

        val replyTo = Messenger(Handler(Looper.getMainLooper()) { msg ->
            if (session === this@Session) onRunnerMessage(this@Session, msg)
            true
        })

        override fun onServiceConnected(name: ComponentName, binder: IBinder) {
            if (session !== this) return
            messenger = Messenger(binder)
            sendTo(this, Message.obtain(null, Protocol.MSG_HELLO).also { it.replyTo = replyTo })
        }

        override fun onServiceDisconnected(name: ComponentName) = onRunnerDied(this)
    }

    // --- Console -----------------------------------------------------------

    private fun print(stream: Stream, text: String) {
        consoleBuffer.append(stream, text)
        _console.value = consoleBuffer.snapshot()
        serverUrlIn(text)?.let { url -> _status.update { it.copy(serverUrl = url) } }
    }

    private fun note(note: Note) {
        consoleBuffer.note(note)
        _console.value = consoleBuffer.snapshot()
    }

    private fun onMain(block: () -> Unit) {
        if (Looper.myLooper() == Looper.getMainLooper()) block() else main.post(block)
    }

    companion object {
        private const val DEATH_TIMEOUT_MS = 3_000L
        /** The program's file name in tracebacks (void_runner.py runs the code under it). */
        const val FILENAME = "main.py"

        /** Libraries slow enough to import that the idle runner should load them early. */
        private val HEAVY_MODULES = setOf("aiogram", "pydantic", "aiohttp", "fastapi", "starlette", "uvicorn", "sqlalchemy")
        private val IMPORT_RE = Regex("""^\s*(?:import|from)\s+([A-Za-z_]\w*)""", RegexOption.MULTILINE)

        /** The heavy libraries [code] imports: hand them to [setPreloadHint] as the code changes. */
        fun heavyImports(code: String): List<String> =
            IMPORT_RE.findAll(code).map { it.groupValues[1] }.filter { it in HEAVY_MODULES }.distinct().toList()

        /**
         * Folders where Chaquopy puts the library sources it extracts (extractPackages in
         * runner/build.gradle.kts): the editor's ty reads them for completions. They are
         * there once the runner has been Ready at least once.
         */
        fun librarySources(context: Context): List<File> {
            val assets = File(context.filesDir, "chaquopy/AssetFinder")
            return listOf("app", "requirements").map { File(assets, it) }
        }

        // uvicorn: "Uvicorn running on http://127.0.0.1:8000 (Press CTRL+C to quit)"
        // http.server: "Serving HTTP on 0.0.0.0 port 8000 (http://0.0.0.0:8000/) ..."
        private val UVICORN = Regex("""Uvicorn running on (https?://[^\s]+)""")
        private val HTTP_SERVER = Regex("""Serving HTTP on \S+ port (\d+)""")

        // logging's default format ("INFO:root:...") and uvicorn's ("INFO:     ...").
        private val LOG_INFO = Regex("""^(INFO|DEBUG):""")
        private val LOG_WARNING = Regex("""^WARNING:""")
        // warnings.warn(): "main.py:3: DeprecationWarning: ..."
        private val PY_WARNING = Regex("""^\S+:\d+: \w*Warning: """)

        /**
         * Servers and `logging` write every message to stderr: a stderr line is
         * shown as an error only if it does not look like an info or warning log.
         */
        fun stderrKind(line: String): ErrKind = when {
            LOG_INFO.containsMatchIn(line) -> ErrKind.Info
            LOG_WARNING.containsMatchIn(line) || PY_WARNING.containsMatchIn(line) -> ErrKind.Warning
            else -> ErrKind.Error
        }

        /** The address a server announced in [text], as the app can open it (loopback). */
        fun serverUrlIn(text: String): String? {
            UVICORN.find(text)?.let { return it.groupValues[1].replace("0.0.0.0", "127.0.0.1") }
            HTTP_SERVER.find(text)?.let { return "http://127.0.0.1:${it.groupValues[1]}" }
            return null
        }
    }
}

/** Terminal-like line buffer: partial lines stay open until a newline arrives. */
private class ConsoleBuffer {
    private val lines = ArrayDeque<PythonRunner.Line>()
    private var lastLineOpen = false

    fun clear() {
        lines.clear()
        lastLineOpen = false
    }

    fun snapshot(): List<PythonRunner.Line> = lines.toList()

    fun note(note: PythonRunner.Note) {
        add(PythonRunner.Line(emptyList(), note))
        lastLineOpen = false
    }

    fun append(stream: PythonRunner.Stream, text: String) {
        val pieces = text.split('\n')
        for ((i, piece) in pieces.withIndex()) {
            if (i > 0) lastLineOpen = false
            if (i == pieces.lastIndex && piece.isEmpty()) break
            if (lastLineOpen && lines.isNotEmpty()) extendLast(stream, piece)
            else add(PythonRunner.Line(listOf(PythonRunner.Span(stream, clip(piece)))))
            lastLineOpen = true
        }
    }

    private fun extendLast(stream: PythonRunner.Stream, piece: String) {
        val last = lines.last()
        val room = MAX_LINE_CHARS - last.spans.sumOf { it.text.length }
        if (room <= 0 || piece.isEmpty()) return
        val text = clip(piece, room)
        val spans = last.spans.toMutableList()
        val tail = spans.last()
        if (tail.stream == stream) spans[spans.lastIndex] = tail.copy(text = tail.text + text)
        else spans += PythonRunner.Span(stream, text)
        lines[lines.lastIndex] = PythonRunner.Line(spans)
    }

    private fun add(line: PythonRunner.Line) {
        lines.addLast(line)
        while (lines.size > MAX_LINES) lines.removeFirst()
    }

    private fun clip(s: String, max: Int = MAX_LINE_CHARS) =
        if (s.length <= max) s else s.take(max) + "…"

    private companion object {
        const val MAX_LINES = 2_000
        const val MAX_LINE_CHARS = 4_000
    }
}
