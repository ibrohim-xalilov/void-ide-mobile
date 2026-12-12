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
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.background
import androidx.compose.ui.graphics.Brush
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import uz.alien.voidide.ui.theme.Spacing
import uz.alien.voidide.ui.theme.VoidMono
import uz.alien.voidide.ui.theme.VoidTheme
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
import java.io.File
import java.io.SequenceInputStream
import java.util.Collections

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

    /** What the address bar shows: the page's file (`about.html`), or the server's `127.0.0.1:8000/docs`. */
    var address by mutableStateOf("")
        private set
    var canGoBack by mutableStateOf(false)
        private set

    /** The page is scrolled down from its top: its content goes under the address bar. */
    var scrolled by mutableStateOf(false)
        private set

    /** The page's own background: the address bar floats on it, so it reads as part of the page. */
    var background by mutableStateOf(Color.White)
        private set
    var canGoForward by mutableStateOf(false)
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
        setOnScrollChangeListener { v, _, scrollY, _, _ -> if (v === view) scrolled = scrollY > 0 }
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
                    // Our own additions (Swagger UI's phone and night rules) come right after the file
                    val parts = listOfNotNull(asset.path, asset.then).map { context.assets.open(it) }
                    return WebResourceResponse(asset.mimeType, "utf-8", SequenceInputStream(Collections.enumeration(parts)))
                }
                val path = request.url.path.orEmpty()
                val found = file(path) ?: return notFound(path.trimStart('/'))
                val extension = found.extension.lowercase()
                val mime = MimeTypeMap.getSingleton().getMimeTypeFromExtension(extension) ?: TEXT_TYPES[extension] ?: "application/octet-stream"
                val text = mime.startsWith("text/") || mime.endsWith("javascript") || mime.endsWith("json")
                // No other site inside the page either (an iframe): this is the learner's page, not a browser
                return WebResourceResponse(mime, if (text) "utf-8" else null, 200, "OK", mapOf("Content-Security-Policy" to FRAME_POLICY), found.inputStream())
            }

            override fun onPageFinished(view: WebView, url: String) {
                if (view !== this@PageHost.view || !allowed(Uri.parse(url))) return
                view.evaluateJavascript(BACKGROUND_SCRIPT) { json ->
                    RGB.find(json)?.destructured?.let { (r, g, b) -> this@PageHost.background = Color(r.toInt(), g.toInt(), b.toInt()) }
                }
            }

            override fun doUpdateVisitedHistory(view: WebView, url: String, isReload: Boolean) {
                if (view !== this@PageHost.view) return
                val uri = Uri.parse(url)
                if (allowed(uri)) address = shown(uri)
                canGoBack = view.canGoBack()
                canGoForward = view.canGoForward()
            }

            override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
                if (view === this@PageHost.view) renew()
                else view.destroy()
                return true   // handled: the app goes on
            }

            // A load (a new page, a reload, a link) starts the console afresh, as a browser's does:
            // what it shows is about the page as it is now
            override fun onPageStarted(view: WebView, url: String, favicon: Bitmap?) {
                if (view === this@PageHost.view) scrolled = false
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

    /**
     * Goes where the address bar says: a path on what is shown (`about.html`, `/todos`), or a whole
     * address of the project's page or of the phone's server. Anything else is not followed.
     */
    fun go(input: String) {
        val text = input.trim()
        if (text.isEmpty()) return
        val target = when {
            "://" in text -> Uri.parse(text)
            text.startsWith("127.0.0.1") || text.startsWith("localhost") -> Uri.parse("http://$text")
            else -> {
                val origin = server?.let { Uri.parse(it) }?.let { "${it.scheme}://${it.authority}" } ?: "https://$PAGE_HOST"
                Uri.parse(origin + "/" + text.trimStart('/'))
            }
        }
        if (allowed(target)) view.loadUrl(target.toString())
    }

    fun back() { if (view.canGoBack()) view.goBack() }

    fun forward() { if (view.canGoForward()) view.goForward() }

    fun reload() = view.reload()

    /** Nothing to show any more (a run without a page or a server): its scripts stop. */
    fun clear() {
        if (entry == null && server == null) return
        entry = null
        server = null
        revision = -1
        address = ""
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

    /** A page saying the project has no [name] (the browser's own error page is the internet's). */
    private fun notFound(name: String): WebResourceResponse {
        val message = context.getString(R.string.page_not_found, name)
            .replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
        val html = "<!DOCTYPE html><meta charset=\"utf-8\"><meta name=\"viewport\" content=\"width=device-width\">" +
            "<p style=\"font: 16px system-ui, sans-serif; color: #555; padding: 24px\">$message</p>"
        return WebResourceResponse("text/html", "utf-8", 404, "Not Found", emptyMap(), html.byteInputStream())
    }

    /** [uri] as the address bar says it: a file of the project, or the server's address and path. */
    private fun shown(uri: Uri): String {
        val query = uri.encodedQuery?.let { "?$it" }.orEmpty()
        return if (uri.host == PAGE_HOST) uri.path.orEmpty().trimStart('/') + query
        else "${uri.authority}${uri.path.orEmpty()}$query"
    }

    /** Where the browser may go: the project's page, or the learner's server on this phone. */
    private fun allowed(uri: Uri) = uri.host == PAGE_HOST ||
        (uri.scheme == "http" && (uri.host == "127.0.0.1" || uri.host == "localhost"))

    private companion object {
        /** The address the project's web page is served at (only inside the app's browser). */
        const val PAGE_HOST = "void.page"
        const val MAX_LINES = 1000

        /**
         * The colour the page is drawn on: html's background, else body's (as CSS paints the
         * canvas), else the canvas itself: dark (Chrome's #121212) for a page that takes a dark
         * colour scheme (CSS `color-scheme`, or its `<meta name="color-scheme">`, which the computed
         * style does not show) while the phone is in night mode (a JSON response, say), else white.
         */
        const val BACKGROUND_SCRIPT = "(() => { const seen = c => c && c !== 'transparent' && !/rgba\\(.*, 0\\)$/.test(c);" +
            " const html = getComputedStyle(document.documentElement).backgroundColor;" +
            " const body = document.body ? getComputedStyle(document.body).backgroundColor : '';" +
            " if (seen(html)) return html; if (seen(body)) return body;" +
            " const dark = matchMedia('(prefers-color-scheme: dark)').matches &&" +
            " /dark/.test(getComputedStyle(document.documentElement).colorScheme + ' ' +" +
            " (document.querySelector('meta[name=color-scheme]')?.content || ''));" +
            " return dark ? 'rgb(18, 18, 18)' : 'rgb(255, 255, 255)'; })()"
        val RGB = Regex("""rgba?\((\d+), (\d+), (\d+)""")
        /** Frames of the page itself and of the phone's server only. */
        const val FRAME_POLICY = "frame-src 'self' http://127.0.0.1:* http://localhost:*"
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
 * The [host]'s browser in the Web window: its address bar on top (a floating pill the width of
 * the window, apart from the page, so it hides none of it) and the page under it.
 */
@Composable
fun PagePanel(host: PageHost, modifier: Modifier = Modifier) {
    // The bar's strip is in the page's own colour: the pill floats on the page, hiding none of it
    Column(modifier.background(host.background)) {
        AddressBar(host)
        Box(Modifier.weight(1f).fillMaxWidth()) {
            // The workspace's WebView: taken from where it was last shown (a new one only after its renderer went)
            key(host.view) {
                AndroidView(
                    factory = { host.view.also { (it.parent as? ViewGroup)?.removeView(it) } },
                    onRelease = { (it.parent as? ViewGroup)?.removeView(it) },
                    modifier = Modifier.fillMaxSize().background(Color.White),
                )
            }
            // Scrolled content fades out under the bar instead of being cut on a line. Only once it
            // is scrolled: at the top the page's first line shows as it is. Drawn over the page,
            // not in it: the learner's page stays as they wrote it
            val fade by animateFloatAsState(if (host.scrolled) 1f else 0f, label = "page fade")
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(PAGE_FADE_HEIGHT)
                    .graphicsLayer { alpha = fade }
                    .background(Brush.verticalGradient(listOf(host.background, host.background.copy(alpha = 0f)))),
            )
        }
    }
}

/**
 * ← → through the page's history, its address (the page's file, or the server's address and
 * path), and Reload. The address can be typed over: another file of the project (`about.html`),
 * another route of the server (`/todos`); nowhere else (see [PageHost.go]).
 */
@Composable
private fun AddressBar(host: PageHost) {
    val focus = LocalFocusManager.current
    // While typing: the text typed; else the address as it is
    var typed by remember { mutableStateOf<TextFieldValue?>(null) }
    // The tap that focuses the field also places the cursor: it must not undo the selection
    var selectOnFocus by remember { mutableStateOf(false) }
    val go = {
        typed?.let { host.go(it.text) }
        typed = null
        focus.clearFocus()
    }
    Row(
        Modifier
            .fillMaxWidth()
            .padding(Spacing.s)
            .height(ADDRESS_BAR_HEIGHT)
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.85f))
            .padding(horizontal = Spacing.xs),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ToolButton(Icons.AutoMirrored.Rounded.ArrowBack, R.string.action_back, host::back, enabled = host.canGoBack)
        ToolButton(Icons.AutoMirrored.Rounded.ArrowForward, R.string.action_forward, host::forward, enabled = host.canGoForward)
        val label = stringResource(R.string.page_address)
        BasicTextField(
            value = typed ?: TextFieldValue(host.address),
            onValueChange = { value ->
                val keepSelection = selectOnFocus && value.text == typed?.text
                selectOnFocus = false
                if (!keepSelection) typed = value
            },
            singleLine = true,
            textStyle = VoidMono.copy(color = MaterialTheme.colorScheme.onSurfaceVariant),
            cursorBrush = SolidColor(VoidTheme.colors.brand),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Go, autoCorrectEnabled = false),
            keyboardActions = KeyboardActions(onGo = { go() }),
            modifier = Modifier
                .weight(1f)
                .padding(horizontal = Spacing.s)
                .semantics { contentDescription = label }
                .onFocusChanged {
                    // A tap selects the whole address, to type another over it
                    if (it.isFocused && typed == null) {
                        typed = TextFieldValue(host.address, TextRange(0, host.address.length))
                        selectOnFocus = true
                    }
                    if (!it.isFocused) typed = null
                },
        )
        ToolButton(Icons.Outlined.Refresh, R.string.action_reload, host::reload)
    }
}

private val ADDRESS_BAR_HEIGHT = 36.dp
private val PAGE_FADE_HEIGHT = 16.dp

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
