package uz.alien.voidide.workspace

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.view.ViewGroup
import android.webkit.ConsoleMessage
import android.webkit.JsPromptResult
import android.webkit.JsResult
import android.webkit.MimeTypeMap
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.viewinterop.AndroidView
import org.json.JSONObject
import uz.alien.voidide.R
import uz.alien.voidide.runner.OfflineAssets
import uz.alien.voidide.runner.PythonRunner
import uz.alien.voidide.runner.PythonRunner.Line
import uz.alien.voidide.runner.PythonRunner.Span
import uz.alien.voidide.runner.PythonRunner.Stream
import uz.alien.voidide.ui.components.PageDialog
import java.io.ByteArrayInputStream
import java.io.File

/**
 * The workspace's one browser, alive as long as the workspace (not only while its window shows),
 * with a console of its own (the browser console, apart from the program's): a FastAPI project
 * has both, its server's output in one and its page's JavaScript in the other.
 *
 * It shows the project's own web page ([show]: its files come through [file] at
 * https://void.page/, a made-up address never on the network) or the learner's server
 * ([showServer], the phone's loopback address only; FastAPI's /docs gets Swagger UI from the APK,
 * so it works offline). The page loads again as its files change even while the code is shown,
 * so its errors are in [lines] as they are typed. No file access, no bridge from page JavaScript
 * to the app, and the page cannot go elsewhere; libraries from the internet (a CDN) still load.
 * alert(), confirm() and prompt() wait in [asking] for [PageDialogs].
 */
@SuppressLint("SetJavaScriptEnabled")
class PageHost(private val context: Context, private val file: (String) -> File?) {

    /** The project's HTML file shown, or null (none, or a server). */
    var entry by mutableStateOf<String?>(null)
        private set
    private var revision = -1

    /** The learner's server shown (its address), or null. */
    var server by mutableStateOf<String?>(null)
        private set

    /** A dialog the page's script waits on, or null. */
    var asking by mutableStateOf<JsAsk?>(null)
        private set

    /** The browser console: a page's console.log and errors, and the lines typed in it with their values. */
    var lines by mutableStateOf<List<Line>>(emptyList())
        private set

    /**
     * The browser. A new one when the renderer went away (a JavaScript program that would not
     * stop was ended, or the system reclaimed it): [PagePanel] shows whichever is current.
     */
    var view: WebView by mutableStateOf(newView())
        private set

    private fun newView(): WebView = WebView(context).apply {
        settings.javaScriptEnabled = true
        settings.domStorageEnabled = true   // localStorage, as in a real browser
        settings.allowFileAccess = false
        settings.allowContentAccess = false
        settings.cacheMode = WebSettings.LOAD_NO_CACHE   // every load shows the files as they are
        webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean =
                !allowed(request.url)

            override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? {
                if (request.url.host != PAGE_HOST) {
                    val asset = OfflineAssets.forUrl(request.url.toString()) ?: return null
                    return WebResourceResponse(asset.mimeType, "utf-8", context.assets.open(asset.path))
                }
                val found = request.url.path?.let(file)
                    ?: return WebResourceResponse("text/plain", "utf-8", 404, "Not Found", emptyMap(), ByteArrayInputStream(ByteArray(0)))
                val extension = found.extension.lowercase()
                val mime = MimeTypeMap.getSingleton().getMimeTypeFromExtension(extension) ?: TEXT_TYPES[extension] ?: "application/octet-stream"
                val text = mime.startsWith("text/") || mime.endsWith("javascript") || mime.endsWith("json")
                return WebResourceResponse(mime, if (text) "utf-8" else null, found.inputStream())
            }

            override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
                if (view === this@PageHost.view) renew()
                else view.destroy()
                return true   // handled: the app goes on
            }

            // A load (a new page, a reload, a link) starts the console afresh, as a browser's does:
            // what it shows is about the page as it is now
            override fun onPageStarted(view: WebView, url: String, favicon: Bitmap?) {
                val uri = Uri.parse(url)
                if (!allowed(uri)) return
                log.clear()
                log += Line(emptyList(), PythonRunner.Note.Started(if (uri.host == PAGE_HOST) uri.path.orEmpty().trimStart('/') else uri.path.orEmpty().ifEmpty { "/" }))
                lines = log.toList()
            }
        }
        webChromeClient = object : WebChromeClient() {
            override fun onConsoleMessage(message: ConsoleMessage): Boolean {
                val error = message.messageLevel() == ConsoleMessage.MessageLevel.ERROR
                // An error says where, as the project names the file: app.js:5 (none for a typed line)
                val source = Uri.parse(message.sourceId()).path.orEmpty().trimStart('/')
                write(if (error) Stream.Err else Stream.Out,
                    if (error && source.isNotEmpty()) "$source:${message.lineNumber()}: ${message.message()}" else message.message())
                return true
            }

            override fun onJsAlert(view: WebView, url: String, message: String, result: JsResult): Boolean {
                asking = JsAsk(message, input = null, cancellable = false, result)
                return true
            }

            override fun onJsConfirm(view: WebView, url: String, message: String, result: JsResult): Boolean {
                asking = JsAsk(message, input = null, cancellable = true, result)
                return true
            }

            override fun onJsPrompt(view: WebView, url: String, message: String, defaultValue: String?, result: JsPromptResult): Boolean {
                asking = JsAsk(message, input = defaultValue.orEmpty(), cancellable = true, result)
                return true
            }
        }
    }

    private val log = ArrayList<Line>()

    /** What the page tools name: the page's file, or the server's address. */
    val title: String get() = entry ?: server.orEmpty()

    /** Shows the project's [entry]: loads it, or loads it again when [revision] went up (its files changed). */
    fun show(entry: String, revision: Int) {
        if (entry == this.entry && revision == this.revision) return
        val same = entry == this.entry
        this.entry = entry
        this.revision = revision
        server = null
        if (same) view.reload() else view.loadUrl("https://$PAGE_HOST/$entry")
    }

    /** Shows the learner's server at [baseUrl] (its root), unless it is shown already (at any path). */
    fun showServer(baseUrl: String) {
        if (baseUrl == server) return
        server = baseUrl
        entry = null
        revision = -1
        view.loadUrl(baseUrl)
    }

    /** The server's [path] (`/docs`). */
    fun open(path: String) {
        server?.let { view.loadUrl(it.trimEnd('/') + path) }
    }

    fun reload() = view.reload()

    /** Nothing to show any more (a run without a page or a server): its scripts stop. */
    fun clear() {
        if (entry == null && server == null) return
        entry = null
        server = null
        revision = -1
        answer(null)
        view.loadUrl("about:blank")
    }

    fun clearConsole() {
        log.clear()
        lines = emptyList()
    }

    /**
     * Runs a line typed in the browser console in the page, as a browser's console does: the line
     * and then its value (`'Ali'`, `[1, 2]`, `<h1 class="title">`), or the error it threw.
     */
    fun evaluate(code: String) {
        if (code.isBlank()) return
        write(Stream.In, code)
        view.evaluateJavascript(consoleScript(code)) { json ->
            val answer = runCatching { JSONObject(json) }.getOrNull()
            when {
                answer == null -> write(Stream.Out, "undefined")
                answer.has("error") -> write(Stream.Err, answer.getString("error"))
                else -> write(Stream.Out, answer.optString("value"))
            }
        }
    }

    /** An answer to the dialog in [asking]: what was typed (prompt), or null for Cancel. */
    fun answer(text: String?) {
        val ask = asking ?: return
        asking = null
        when {
            text == null && ask.cancellable -> ask.result.cancel()
            text != null && ask.result is JsPromptResult -> ask.result.confirm(text)
            else -> ask.result.confirm()   // alert() has only OK: leaving its dialog is that OK
        }
    }

    /** The renderer is gone: a new browser, showing again what was shown. */
    private fun renew() {
        val old = view
        (old.parent as? ViewGroup)?.removeView(old)
        old.destroy()
        asking = null
        view = newView()
        entry?.let { view.loadUrl("https://$PAGE_HOST/$it") }
        server?.let { view.loadUrl(it) }
    }

    fun destroy() {
        asking?.result?.cancel()
        (view.parent as? ViewGroup)?.removeView(view)
        view.destroy()
    }

    /** One console message: a line each (a message may have several). */
    private fun write(stream: Stream, text: String) {
        for (piece in text.split('\n')) log += Line(listOf(Span(stream, piece.take(MAX_LINE_CHARS))))
        if (log.size > MAX_LINES) log.subList(0, log.size - MAX_LINES).clear()
        lines = log.toList()
    }

    /** Where the browser may go: the project's page, or the learner's server on this phone. */
    private fun allowed(uri: Uri) = uri.host == PAGE_HOST ||
        (uri.scheme == "http" && (uri.host == "127.0.0.1" || uri.host == "localhost"))

    private companion object {
        /** The address the project's web page is served at (only inside the app's browser). */
        const val PAGE_HOST = "void.page"
        const val MAX_LINES = 1000
        const val MAX_LINE_CHARS = 2000

        /** Types Android may not know by extension. */
        val TEXT_TYPES = mapOf("js" to "text/javascript", "mjs" to "text/javascript", "css" to "text/css", "json" to "application/json")

        /**
         * A console line, run in the page's global scope (indirect eval). `let` and `const` at its
         * start become `var`: in eval they would end with the line, and the learner's next line
         * (`x`) expects them still there, as a browser's console keeps them. The value is told
         * back as JSON: {"value": text} or {"error": text}.
         */
        fun consoleScript(code: String): String {
            val source = code.replace(Regex("""^(\s*)(?:let|const)(\s)"""), "$1var$2")
            return """
                (() => {
                  const show = (v, depth) => {
                    if (typeof v === 'string') return depth ? JSON.stringify(v) : "'" + v + "'";
                    if (typeof v === 'function') return 'ƒ ' + (v.name || '') + '()';
                    if (v instanceof Element) {
                      const tag = v.outerHTML.slice(0, v.outerHTML.indexOf('>') + 1);
                      return tag.length > 120 ? tag.slice(0, 120) + '…' : tag;
                    }
                    if (Array.isArray(v)) return depth > 2 ? '[…]' : '[' + v.map(x => show(x, depth + 1)).join(', ') + ']';
                    if (v && typeof v === 'object') {
                      if (depth > 2) return '{…}';
                      try {
                        const name = v.constructor && v.constructor !== Object ? v.constructor.name + ' ' : '';
                        return name + '{' + Object.keys(v).map(k => k + ': ' + show(v[k], depth + 1)).join(', ') + '}';
                      } catch (e) { return String(v); }
                    }
                    return String(v);
                  };
                  try {
                    return { value: show((0, eval)(${JSONObject.quote(source)}), 0) };
                  } catch (e) {
                    return { error: 'Uncaught ' + e };
                  }
                })()
            """.trimIndent()
        }
    }
}

/** A dialog a page's script waits on: [input] for prompt() (its default), [result] its answer. */
class JsAsk(val message: String, val input: String?, val cancellable: Boolean, val result: JsResult)

/**
 * The [host]'s browser in the Web window, with what it shows (the page's file, or the server's
 * address with its / and /docs) and Reload.
 */
@Composable
fun PagePanel(host: PageHost, modifier: Modifier = Modifier) {
    Box(modifier) {
        // The workspace's WebView: taken from where it was last shown (a new one only after its renderer went)
        key(host.view) {
            AndroidView(
                factory = { host.view.also { (it.parent as? ViewGroup)?.removeView(it) } },
                onRelease = { (it.parent as? ViewGroup)?.removeView(it) },
                modifier = Modifier.fillMaxSize().background(Color.White),
            )
        }
        PageTools(leading = { ToolText(host.title) }) {
            if (host.server != null) listOf("/", "/docs").forEach { path -> ToolChip(path) { host.open(path) } }
            ToolButton(Icons.Outlined.Refresh, R.string.action_reload, host::reload)
        }
    }
}

/** alert(), confirm() and prompt() of the [host]'s page, whichever window shows. */
@Composable
fun PageDialogs(host: PageHost) {
    val ask = host.asking ?: return
    PageDialog(
        title = host.title.substringAfterLast('/').ifEmpty { host.title },
        message = ask.message,
        input = ask.input,
        cancellable = ask.cancellable,
        onOk = { host.answer(it) },
        onCancel = { host.answer(null) },
    )
}
