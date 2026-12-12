package uz.alien.voidide.workspace

import android.annotation.SuppressLint
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.webkit.ConsoleMessage
import android.webkit.JsPromptResult
import android.webkit.JsResult
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import uz.alien.voidide.runner.PythonRunner
import uz.alien.voidide.runner.PythonRunner.Note
import uz.alien.voidide.runner.PythonRunner.Stream
import java.io.ByteArrayInputStream
import java.io.File

/**
 * Runs a project's JavaScript file as a program, the way `node main.js` would, in a browser the
 * learner never sees (the phone's own JavaScript engine: nothing added to the app). Its output
 * goes to the program's console ([runner]'s, as a Python run's does), with the same notes: started,
 * finished with an exit code (1 after an uncaught error), stopped.
 *
 * It ends as a Node program does: when its code has run and no timer or fetch() is pending (a
 * setInterval runs until Stop). prompt() asks in the console, as Python's input(): the program
 * waits there ([waiting]). alert() prints; confirm() asks in a dialog ([asking]). Browser
 * things work too (fetch, setTimeout, Math, JSON); Node's own (require, fs, process) do not.
 *
 * The browser shows nothing and goes nowhere: its only page is the program's, at https://void.run/,
 * the project's files beside it ([file]); no file access, no bridge from the program to the app.
 */
@SuppressLint("SetJavaScriptEnabled")
class ScriptHost(private val context: Context, private val file: (String) -> File?, private val runner: PythonRunner) {

    /** The file running, as the project names it, or null. */
    var running by mutableStateOf<String?>(null)
        private set

    /** prompt()'s question while the program waits for a line in the console, or null. */
    var waiting by mutableStateOf<String?>(null)
        private set

    /** confirm() waiting for the learner's answer in a dialog, or null. */
    var asking by mutableStateOf<JsAsk?>(null)
        private set

    private var prompt: JsPromptResult? = null
    /** Lines typed before the program asked: the next prompt()s take them. */
    private val typedAhead = ArrayDeque<String>()
    private var started = 0L
    private var runs = 0

    private val main = Handler(Looper.getMainLooper())
    /** The address of the run in progress: loaded again if the renderer had to go meanwhile. */
    private var runUrl: String? = null

    private var view: WebView = newView()

    private fun newView(): WebView = WebView(context).apply {
        settings.javaScriptEnabled = true
        settings.domStorageEnabled = true
        settings.allowFileAccess = false
        settings.allowContentAccess = false
        settings.cacheMode = WebSettings.LOAD_NO_CACHE
        webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest) = true

            // Ended (see [unstick]), or reclaimed: a new browser, and the run that was asked for, if any
            override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
                view.destroy()
                if (view === this@ScriptHost.view) {
                    this@ScriptHost.view = newView()
                    if (running != null) runUrl?.let(this@ScriptHost.view::loadUrl)
                }
                return true
            }

            override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? {
                if (request.url.host != HOST) return null
                val path = request.url.path.orEmpty()
                if (path == "/" || path.isEmpty()) {
                    val entry = request.url.getQueryParameter("run").orEmpty()
                    return WebResourceResponse("text/html", "utf-8", page(entry).byteInputStream())
                }
                val found = file(path)
                    ?: return WebResourceResponse("text/plain", "utf-8", 404, "Not Found", emptyMap(), ByteArrayInputStream(ByteArray(0)))
                return WebResourceResponse("text/javascript", "utf-8", found.inputStream())
            }
        }
        webChromeClient = object : WebChromeClient() {
            override fun onConsoleMessage(message: ConsoleMessage): Boolean {
                val text = message.message()
                if (text.startsWith(EXIT)) {
                    finish(text.removePrefix(EXIT).toIntOrNull() ?: 0)
                    return true
                }
                if (running == null) return true
                val error = message.messageLevel() == ConsoleMessage.MessageLevel.ERROR
                val source = Uri.parse(message.sourceId()).path.orEmpty().trimStart('/')
                if (error) {
                    runner.write(Stream.Err, (if (source.isNotEmpty()) "$source:${message.lineNumber()}: " else "") + text + "\n")
                } else {
                    runner.write(Stream.Out, text + "\n")
                }
                return true
            }

            override fun onJsAlert(view: WebView, url: String, message: String, result: JsResult): Boolean {
                runner.write(Stream.Out, message + "\n")
                result.confirm()
                return true
            }

            override fun onJsConfirm(view: WebView, url: String, message: String, result: JsResult): Boolean {
                asking = JsAsk(message, input = null, cancellable = true, result)
                return true
            }

            override fun onJsPrompt(view: WebView, url: String, message: String, defaultValue: String?, result: JsPromptResult): Boolean {
                // input()'s way: the question, then the answer typed right after it
                if (message.isNotEmpty()) runner.write(Stream.Out, message)
                typedAhead.removeFirstOrNull()?.let { line ->
                    runner.write(Stream.In, line + "\n")
                    result.confirm(line)
                    return true
                }
                prompt = result
                waiting = message
                return true
            }
        }
    }

    /** Runs [entry] (a .js file of the project) afresh: a running one is stopped first. */
    fun run(entry: String) {
        if (running != null) stop()
        typedAhead.clear()
        running = entry
        started = SystemClock.elapsedRealtime()
        runner.announce(Note.Started(entry))
        val url = "https://$HOST/?run=${Uri.encode(entry)}&n=${runs++}"
        runUrl = url
        view.loadUrl(url)
    }

    /** A line typed in the console: prompt()'s answer, or kept for the next one. */
    fun send(line: String) {
        val waitingPrompt = prompt
        if (waitingPrompt == null) {
            if (running != null) typedAhead.addLast(line)
            return
        }
        prompt = null
        waiting = null
        runner.write(Stream.In, line + "\n")
        waitingPrompt.confirm(line)
    }

    /** confirm()'s answer from its dialog. */
    fun answer(ok: Boolean) {
        val ask = asking ?: return
        asking = null
        if (ok) ask.result.confirm() else ask.result.cancel()
    }

    /** ■: the program ends where it is. */
    fun stop() {
        if (running == null) return
        release()
        running = null
        runUrl = null
        view.loadUrl("about:blank")
        runner.announce(Note.Stopped)
        unstick()
    }

    /**
     * A program in an endless loop never yields, so it never leaves its page: when the browser
     * does not answer at once, its renderer is ended (the system starts a new one; the page
     * window's browser shares it and is made anew too). Android 10 and later; before that it runs
     * on until the app is left.
     */
    private fun unstick() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return
        val stuck = view
        var answered = false
        stuck.evaluateJavascript("1") { answered = true }
        main.postDelayed({
            if (!answered && stuck === view) stuck.webViewRenderProcess?.terminate()
        }, UNRESPONSIVE_MS)
    }

    fun destroy() {
        release()
        main.removeCallbacksAndMessages(null)
        view.destroy()
    }

    private fun finish(exitCode: Int) {
        if (running == null) return
        release()
        running = null
        runner.announce(Note.Finished(exitCode, SystemClock.elapsedRealtime() - started))
    }

    /** Lets go of whatever the program waits on: it is ending. */
    private fun release() {
        prompt?.cancel()
        prompt = null
        waiting = null
        asking?.result?.cancel()
        asking = null
    }

    private companion object {
        const val HOST = "void.run"
        /** A browser that has not answered "1" in this long is stuck in the program. */
        const val UNRESPONSIVE_MS = 700L

        /** What the program's page tells the app (the only thing): `exit:<code>`. */
        const val EXIT = "\u0000void:exit:"

        /**
         * The program's page: the counting of what is still pending (timers, fetch()) and of
         * uncaught errors, then the program itself as a classic script (its top-level names
         * are global, as in a console).
         */
        fun page(entry: String): String = """
            <!DOCTYPE html><meta charset="utf-8">
            <script>
            (() => {
              let pending = 0, loaded = false, failed = false, told = false;
              const timers = new Set();
              const end = () => {
                if (!told && loaded && pending === 0 && timers.size === 0) {
                  told = true;
                  console.log('${"\\u0000"}void:exit:' + (failed ? 1 : 0));
                }
              };
              const later = (f, args) => () => { try { typeof f === 'function' ? f(...args) : (0, eval)(f); } finally { end(); } };
              const st = window.setTimeout, ct = window.clearTimeout, si = window.setInterval, ci = window.clearInterval;
              window.setTimeout = (f, ms, ...args) => {
                const id = st(() => { timers.delete(id); later(f, args)(); }, ms);
                timers.add(id);
                return id;
              };
              window.clearTimeout = id => { ct(id); timers.delete(id); end(); };
              window.setInterval = (f, ms, ...args) => { const id = si(later(f, args), ms); timers.add(id); return id; };
              window.clearInterval = id => { ci(id); timers.delete(id); end(); };
              const fetch0 = window.fetch;
              window.fetch = (...args) => { pending++; return fetch0(...args).finally(() => { pending--; setTimeout(end); }); };
              window.addEventListener('error', () => { failed = true; });
              window.addEventListener('unhandledrejection', e => { failed = true; console.error('Uncaught (in promise) ' + e.reason); end(); });
              window.addEventListener('load', () => { loaded = true; setTimeout(end); });
            })();
            </script>
            <script src="/${entry.split('/').joinToString("/") { Uri.encode(it) }}"></script>
        """.trimIndent()
    }
}
