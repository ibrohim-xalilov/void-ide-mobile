package uz.alien.voidide.runner

import android.app.Service
import android.content.Intent
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.Message
import android.os.Messenger
import android.os.Process
import android.os.RemoteException
import android.os.SystemClock
import android.os.Bundle
import com.chaquo.python.Python
import com.chaquo.python.android.AndroidPlatform
import java.util.concurrent.BlockingQueue
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.Semaphore
import java.util.concurrent.atomic.AtomicInteger

/**
 * Lives in the `:runner` process and runs exactly one program.
 *
 * Python starts as soon as the process is created, so the interpreter is warm
 * by the time the user taps Run. The app kills this process after the run (or
 * on Stop) and spawns a new one, so every run gets a clean interpreter and an
 * endless loop can never freeze the app.
 */
class RunnerService : Service() {

    private sealed interface Command
    private class RunRequest(val code: String, val cwd: String, val envJson: String, val debugJson: String?) : Command
    private class Preload(val modules: String) : Command

    private val commands = LinkedBlockingQueue<Command>()
    private val inputQueue = LinkedBlockingQueue<String>()
    private val resumeQueue = LinkedBlockingQueue<String>()
    private val gameInput = java.util.concurrent.ConcurrentLinkedQueue<String>()
    private val outputCredits = Semaphore(Protocol.OUTPUT_CREDITS)
    private val frameCredits = Semaphore(Protocol.FRAME_CREDITS)
    private val lastDrawMicros = AtomicInteger(-1)

    private val lock = Any()
    private var client: Messenger? = null
    private var greeting: Message? = null   // READY or FATAL, sent once the app says hello

    private val incoming = Messenger(Handler(Looper.getMainLooper(), ::handleMessage))

    override fun onCreate() {
        super.onCreate()
        Thread(null, ::pythonMain, "void-python", PYTHON_STACK_SIZE).start()
    }

    override fun onBind(intent: Intent): IBinder = incoming.binder

    private fun handleMessage(msg: Message): Boolean {
        when (msg.what) {
            Protocol.MSG_HELLO -> {
                synchronized(lock) { client = msg.replyTo }
                sendGreetingIfReady()
            }
            Protocol.MSG_PRELOAD -> commands.offer(Preload(msg.data.getString(Protocol.KEY_MODULES).orEmpty()))
            Protocol.MSG_RUN -> commands.offer(
                RunRequest(
                    code = msg.data.getString(Protocol.KEY_CODE).orEmpty(),
                    cwd = msg.data.getString(Protocol.KEY_CWD) ?: filesDir.path,
                    envJson = msg.data.getString(Protocol.KEY_ENV) ?: "{}",
                    debugJson = msg.data.getString(Protocol.KEY_DEBUG),
                )
            )
            Protocol.MSG_RESUME -> resumeQueue.offer(
                msg.data.getString(Protocol.KEY_STEP).orEmpty() + "\n" + (msg.data.getString(Protocol.KEY_BREAKPOINTS) ?: "{}")
            )
            Protocol.MSG_INPUT -> inputQueue.offer(msg.data.getString(Protocol.KEY_TEXT).orEmpty())
            Protocol.MSG_GAME_INPUT -> msg.data.getString(Protocol.KEY_TEXT)?.let(gameInput::offer)
            Protocol.MSG_OUTPUT_ACK -> outputCredits.release()
            Protocol.MSG_FRAME_ACK -> {
                lastDrawMicros.set(msg.arg1)
                frameCredits.release()
            }
            else -> return false
        }
        return true
    }

    private fun pythonMain() {
        val started = SystemClock.elapsedRealtime()
        val runner = try {
            if (!Python.isStarted()) Python.start(AndroidPlatform(this))
            Python.getInstance().getModule("void_runner")
        } catch (t: Throwable) {
            setGreeting(Message.obtain(null, Protocol.MSG_FATAL).apply {
                data = Bundle().apply { putString(Protocol.KEY_TEXT, t.toString()) }
            })
            return
        }
        // Library sources on disk for the editor's ty (see void_runner.py).
        runner.callAttr("prepare_editor_sources", EDITOR_SOURCES)
        setGreeting(Message.obtain(null, Protocol.MSG_READY, Process.myPid(), 0).apply {
            data = Bundle().apply { putString(Protocol.KEY_PY_VERSION, runner.callAttr("python_version").toString()); putLong(Protocol.KEY_WARMUP_MS, SystemClock.elapsedRealtime() - started) }
        })

        // Idle: import what the user's code will need (e.g. aiogram takes ~20 s on
        // a budget phone) until the run request arrives.
        var request: RunRequest
        while (true) {
            when (val command = commands.take()) {
                is RunRequest -> { request = command; break }
                is Preload -> {
                    val t = SystemClock.elapsedRealtime()
                    runner.callAttr("preload", command.modules)
                    send(Message.obtain(null, Protocol.MSG_PRELOADED).apply {
                        data = Bundle().apply {
                            putString(Protocol.KEY_MODULES, command.modules)
                            putLong(Protocol.KEY_DURATION_MS, SystemClock.elapsedRealtime() - t)
                        }
                    })
                }
            }
        }
        val bridge = PyBridge(::send, inputQueue, resumeQueue, outputCredits, frameCredits, lastDrawMicros, gameInput)
        val runStarted = SystemClock.elapsedRealtime()
        val exitCode = try {
            runner.callAttr("run", request.code, request.cwd, request.envJson, bridge, request.debugJson).toInt()
        } catch (t: Throwable) {
            bridge.write("err", "Runner internal error: $t\n")
            -1
        }
        send(Message.obtain(null, Protocol.MSG_FINISHED, exitCode, 0).apply {
            data = Bundle().apply { putLong(Protocol.KEY_DURATION_MS, SystemClock.elapsedRealtime() - runStarted) }
        })
    }

    private fun setGreeting(msg: Message) {
        synchronized(lock) { greeting = msg }
        sendGreetingIfReady()
    }

    private fun sendGreetingIfReady() {
        val msg = synchronized(lock) {
            if (client == null) return
            greeting.also { greeting = null }
        } ?: return
        send(msg)
    }

    private fun send(msg: Message) {
        val target = synchronized(lock) { client } ?: return
        try {
            target.send(msg)
        } catch (_: RemoteException) {
            // The app is gone; nobody will ever read our output.
            Process.killProcess(Process.myPid())
        }
    }

    private companion object {
        /** Deep recursion should end in RecursionError, not a native stack overflow. */
        const val PYTHON_STACK_SIZE = 16L * 1024 * 1024

        /** Must match extractPackages in runner/build.gradle.kts. */
        const val EDITOR_SOURCES = "canvas,nanogame,aiogram,fastapi,starlette,pydantic,pydantic_core,pydantic_settings," +
            "annotated_doc,annotated_types,typing_inspection,sqlalchemy,uvicorn,dotenv"
    }
}

/** The object Python sees as `bridge`. Its methods are called from Python threads. */
class PyBridge internal constructor(
    private val send: (Message) -> Unit,
    private val input: BlockingQueue<String>,
    private val resume: BlockingQueue<String>,
    private val credits: Semaphore,
    private val frameCredits: Semaphore,
    private val lastDrawMicros: AtomicInteger,
    private val gameInput: java.util.Queue<String>,
) {
    fun write(stream: String, text: String) {
        var start = 0
        while (start < text.length) {
            var end = minOf(text.length, start + Protocol.OUTPUT_CHUNK)
            if (end < text.length && Character.isHighSurrogate(text[end - 1])) end--
            credits.acquire()   // waits while the app is still drawing earlier output
            send(Message.obtain(null, Protocol.MSG_OUTPUT).apply {
                data = Bundle().apply { putString(Protocol.KEY_STREAM, stream); putString(Protocol.KEY_TEXT, text.substring(start, end)) }
            })
            start = end
        }
    }

    fun openCanvas(width: Int, height: Int) {
        send(Message.obtain(null, Protocol.MSG_CANVAS_OPEN, width, height))
    }

    /**
     * nanogame's window opens; [keys]: the program reads keys, so the window shows the pult;
     * [tilt]: it reads tilt, so the window starts the motion sensor; [dir]: the project folder
     * (pictures and sounds by name come from there).
     */
    fun gameOpen(keys: Boolean, tilt: Boolean, dir: String) {
        // nanogame keeps its own 60 frames a second: it may build a frame while the app still
        // draws the last two (canvas.open() is paced by drawing, one frame ahead)
        frameCredits.release(Protocol.GAME_FRAME_CREDITS - Protocol.FRAME_CREDITS)
        send(Message.obtain(null, Protocol.MSG_GAME_OPEN, if (keys) 1 else 0, if (tilt) 1 else 0).apply {
            data = Bundle().apply { putString(Protocol.KEY_TEXT, dir) }
        })
    }

    /** One event from nanogame (a sound, a vibration, a hint), as JSON. */
    fun gameEvent(json: String) {
        send(Message.obtain(null, Protocol.MSG_GAME_EVENT).apply {
            data = Bundle().apply { putString(Protocol.KEY_TEXT, json) }
        })
    }

    /** The window's input since the last call, as a JSON array of objects (never waits). */
    fun gameInput(): String {
        val sb = StringBuilder("[")
        while (true) {
            val item = gameInput.poll() ?: break
            if (sb.length > 1) sb.append(',')
            sb.append(item)
        }
        return sb.append(']').toString()
    }

    /**
     * Sends one frame. Blocks until the previous frame has been drawn, then
     * returns that frame's draw time in µs (-1 if it was not drawn).
     */
    fun submitFrame(frame: ByteArray): Int {
        frameCredits.acquire()
        val drawMicros = lastDrawMicros.get()
        send(Message.obtain(null, Protocol.MSG_FRAME).apply {
            data = Bundle().apply { putByteArray(Protocol.KEY_FRAME, frame) }
        })
        return drawMicros
    }

    /**
     * The debugger stopped: tells the app where ([stop], JSON) and waits for its next step.
     * Returns the step, a line break, then the breakpoints as JSON.
     */
    fun pause(stop: String): String {
        send(Message.obtain(null, Protocol.MSG_PAUSED).apply {
            data = Bundle().apply { putString(Protocol.KEY_TEXT, stop) }
        })
        return resume.take()
    }

    /** The program waits in input(); [where] ("main.py:6", Debug runs only) is the line that asks. */
    fun readLine(where: String?): String {
        send(Message.obtain(null, Protocol.MSG_INPUT_REQUEST).apply {
            if (where != null) data = Bundle().apply { putString(Protocol.KEY_TEXT, where) }
        })
        return input.take()
    }
}
