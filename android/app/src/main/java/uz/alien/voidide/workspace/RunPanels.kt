package uz.alien.voidide.workspace

import android.annotation.SuppressLint
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.selection.DisableSelection
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CleaningServices
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withLink
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import uz.alien.voidide.R
import uz.alien.voidide.editor.core.PythonLexer
import uz.alien.voidide.editor.theme.EditorTheme
import uz.alien.voidide.runner.CanvasView
import uz.alien.voidide.runner.OfflineAssets
import uz.alien.voidide.runner.PythonRunner
import uz.alien.voidide.runner.PythonRunner.Note
import uz.alien.voidide.runner.PythonRunner.Stream
import uz.alien.voidide.ui.theme.Spacing
import uz.alien.voidide.ui.theme.VoidMono

/*
 * What a running program shows besides the code: the console, the canvas, and the program's
 * own web server in an in-app browser. Each page has its tools in a small floating pill.
 */

/**
 * A page's own tools, floating in its top right corner on a see-through pill (the top bar has
 * the workspace's tools): [leading] first (what the page shows, e.g. an address), then the rest.
 */
@Composable
fun BoxScope.PageTools(
    leading: @Composable RowScope.() -> Unit = {},
    content: @Composable RowScope.() -> Unit,
) {
    Row(
        Modifier
            .align(Alignment.TopEnd)
            .padding(Spacing.s)
            .height(TOOLS_HEIGHT)
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.85f))
            .padding(horizontal = Spacing.xs),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Spacing.xs),
    ) {
        leading()
        content()
    }
}

/** An icon in [PageTools]. */
@Composable
fun ToolButton(icon: ImageVector, @StringRes label: Int, onClick: () -> Unit, enabled: Boolean = true) {
    IconButton(onClick = onClick, enabled = enabled, modifier = Modifier.size(TOOLS_HEIGHT)) {
        Icon(icon, contentDescription = stringResource(label), modifier = Modifier.size(18.dp))
    }
}

/** What a page shows, first in its tools (an address, a size). */
@Composable
fun ToolText(text: String) {
    Text(
        text,
        style = VoidMono,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = 1,
        modifier = Modifier.padding(horizontal = Spacing.s),
    )
}

/** A path chip in [PageTools] (the web page's "/", "/docs"). */
@Composable
fun ToolChip(text: String, onClick: () -> Unit) {
    TextButton(onClick = onClick, modifier = Modifier.height(TOOLS_HEIGHT), contentPadding = PaddingValues(horizontal = Spacing.s)) {
        Text(text, style = VoidMono)
    }
}

private val TOOLS_HEIGHT = 36.dp

/**
 * The console, like a terminal, in the editor's colours (its day or night variant): output in
 * the text colour, errors and warnings as the editor marks them, what the user typed like a
 * function name, the runner's own notes like comments. A traceback's `File "main.py", line 8`
 * is a link: [onGoToLine] takes the learner to that line of the code.
 *
 * The cursor sits at the end of the output, as in a terminal: right after input()'s prompt when
 * the program asks ([waiting]), else on a line of its own (typed ahead, a line waits for the
 * next input(), of this run or the next). It is always there, so the focus and the keyboard stay
 * when a program ends. Enter sends the line. Run moves the focus here, so a keyboard that is up
 * stays up.
 */
@Composable
fun ConsolePanel(
    lines: List<PythonRunner.Line>,
    theme: EditorTheme,
    input: TextFieldState,
    inputFocus: FocusRequester,
    waiting: Boolean,
    onSend: () -> Unit,
    onClear: () -> Unit,
    onGoToLine: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val styles = remember(theme) { ConsoleStyles(theme) }
    val notes = noteTexts()
    val listState = rememberLazyListState()
    // The prompt ("Your name: ") and the answer share a line, as in a terminal
    val prompt = lines.lastOrNull()?.takeIf { waiting && it.note == null }
    val shown = if (prompt != null) lines.dropLast(1) else lines
    LaunchedEffect(shown.size, lines) {
        listState.scrollToItem(shown.size)   // the cursor's line
    }
    Box(modifier) {
        SelectionContainer(Modifier.fillMaxSize()) {
            LazyColumn(state = listState, contentPadding = PaddingValues(Spacing.m)) {
                if (lines.isEmpty()) item(key = "hint") {
                    Text(stringResource(R.string.console_empty), style = VoidMono, color = styles.dim)
                }
                items(shown) { line -> Text(styles.annotate(line, notes, onGoToLine), style = VoidMono) }
                item(key = "input") {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            prompt?.let { Text(styles.annotate(it, notes, onGoToLine), style = VoidMono) }
                            DisableSelection {
                                BasicTextField(
                                    state = input,
                                    lineLimits = TextFieldLineLimits.SingleLine,
                                    textStyle = VoidMono.copy(color = styles.typed, fontWeight = FontWeight.Bold),
                                    cursorBrush = SolidColor(styles.cursor),
                                    keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, imeAction = ImeAction.Send),
                                    onKeyboardAction = { onSend() },
                                    modifier = Modifier.weight(1f).focusRequester(inputFocus),
                                )
                            }
                        }
                }
            }
        }
        PageTools {
            ToolButton(Icons.Outlined.CleaningServices, R.string.action_clear_console, onClear, enabled = lines.isNotEmpty())
        }
    }
}

/** The runner's notes in the user's language. */
private class NoteTexts(
    val started: String, val debugStarted: String, val cancelled: String, val stopped: String, val finished: String,
    val crashed: String, val failed: String, val ms: String, val s: String,
) {
    fun of(note: Note): String = when (note) {
        is Note.Started -> (if (note.debug) debugStarted else started).format(note.file)
        Note.Cancelled -> cancelled
        Note.Stopped -> stopped
        is Note.Finished -> finished.format(note.exitCode, if (note.ms < 1000) ms.format(note.ms) else s.format(note.ms / 1000.0))
        Note.Crashed -> crashed
        is Note.Failed -> if (note.detail.isNullOrBlank()) failed else "$failed: ${note.detail}"
    }
}

@Composable
private fun noteTexts() = NoteTexts(
    started = stringResource(R.string.console_started),
    debugStarted = stringResource(R.string.console_debug_started),
    cancelled = stringResource(R.string.console_cancelled),
    stopped = stringResource(R.string.console_stopped),
    finished = stringResource(R.string.console_finished),
    crashed = stringResource(R.string.console_crashed),
    failed = stringResource(R.string.console_failed),
    ms = stringResource(R.string.duration_ms),
    s = stringResource(R.string.duration_s),
)

private class ConsoleStyles(theme: EditorTheme) {
    val cursor = Color(theme.cursor)
    val dim = Color(theme.colorOf(PythonLexer.Kind.Comment))
    /** What the user types: as it shows once sent ([Stream.In]). */
    val typed = Color(theme.colorOf(PythonLexer.Kind.FunctionDef))
    private val err = SpanStyle(color = Color(theme.error))
    private val streams = mapOf(
        Stream.Out to SpanStyle(color = Color(theme.text)),
        Stream.Err to err,
        Stream.In to SpanStyle(color = typed, fontWeight = FontWeight.Bold),
        Stream.System to SpanStyle(color = dim, fontStyle = FontStyle.Italic),
    )
    private val note = SpanStyle(color = dim, fontStyle = FontStyle.Italic)
    private val stderr = mapOf(
        PythonRunner.ErrKind.Info to SpanStyle(color = Color(theme.currentLineNumber)),
        PythonRunner.ErrKind.Warning to SpanStyle(color = Color(theme.warning)),
        PythonRunner.ErrKind.Error to err,
    )

    fun annotate(line: PythonRunner.Line, notes: NoteTexts, onGoToLine: (Int) -> Unit): AnnotatedString = buildAnnotatedString {
        line.note?.let { n ->
            pushStyle(note)
            append(notes.of(n))
            pop()
            return@buildAnnotatedString
        }
        // A whole stderr line from a logger (uvicorn's "INFO: ...") is not an error
        val errStyle = if (line.spans.all { it.stream == Stream.Err }) stderr.getValue(PythonRunner.stderrKind(line.text)) else err
        for (span in line.spans) {
            pushStyle(if (span.stream == Stream.Err) errStyle else streams.getValue(span.stream))
            if (span.stream == Stream.Err) appendWithLineLinks(span.text, onGoToLine) else append(span.text)
            pop()
        }
    }

    /** [text], with every `File "main.py", line N` as a link to that line. */
    private fun AnnotatedString.Builder.appendWithLineLinks(text: String, onGoToLine: (Int) -> Unit) {
        var at = 0
        for (match in TRACEBACK_LINE.findAll(text)) {
            append(text.substring(at, match.range.first))
            val line = match.groupValues[1].toInt()
            withLink(LinkAnnotation.Clickable("line-$line", link) { onGoToLine(line) }) { append(match.value) }
            at = match.range.last + 1
        }
        append(text.substring(at))
    }

    private val link = TextLinkStyles(SpanStyle(textDecoration = TextDecoration.Underline))

    private companion object {
        val TRACEBACK_LINE = Regex("""File "${PythonRunner.FILENAME}", line (\d+)""")
    }
}

/**
 * The program's canvas (canvas.open()). ✕ closes it (its tab goes too); a program still
 * running goes on without drawing.
 */
@Composable
fun CanvasPanel(runner: PythonRunner, size: PythonRunner.CanvasSize, onClose: () -> Unit, modifier: Modifier = Modifier) {
    Box(modifier) {
        AndroidView(
            // Its frame rate in the corner in debug builds only: a developer's measure
            factory = { context -> CanvasView(context).also { it.showStats = context.isDebuggable(); runner.attachCanvas(it) } },
            update = { it.setLogicalSize(size.width, size.height) },
            onRelease = runner::detachCanvas,
            modifier = Modifier.fillMaxSize().clipToBounds(),
        )
        PageTools(leading = { ToolText("${size.width} × ${size.height}") }) {
            ToolButton(Icons.Outlined.Close, R.string.action_close, onClose)
        }
    }
}

/**
 * The learner's own server in an in-app browser. Only the phone's loopback address is
 * allowed: no file access, no bridge from page JavaScript to the app, links elsewhere are
 * blocked. FastAPI's /docs gets Swagger UI from the APK, so it works offline.
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun WebPanel(baseUrl: String, modifier: Modifier = Modifier) {
    var path by remember(baseUrl) { mutableStateOf("/") }
    var reloads by remember { mutableIntStateOf(0) }
    val target = baseUrl.trimEnd('/') + path
    Box(modifier) {
        AndroidView(
            factory = { context ->
                WebView(context).apply {
                    settings.javaScriptEnabled = true   // Swagger UI (/docs) needs it
                    settings.allowFileAccess = false
                    settings.allowContentAccess = false
                    webViewClient = object : WebViewClient() {
                        override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                            val host = request.url.host
                            return !(request.url.scheme == "http" && (host == "127.0.0.1" || host == "localhost"))
                        }

                        override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? {
                            val asset = OfflineAssets.forUrl(request.url.toString()) ?: return null
                            return WebResourceResponse(asset.mimeType, "utf-8", context.assets.open(asset.path))
                        }
                    }
                }
            },
            update = { web ->
                // reloads is read so that Reload and the path chips load the page again
                if (web.tag != "$target#$reloads") {
                    web.tag = "$target#$reloads"
                    web.loadUrl(target)
                }
            },
            onRelease = { it.destroy() },
            modifier = Modifier.fillMaxSize().background(Color.White),
        )
        // The address the program serves on: the learner sees where the page comes from
        PageTools(leading = { ToolText(baseUrl) }) {
            listOf("/", "/docs").forEach { p -> ToolChip(p) { path = p; reloads++ } }
            ToolButton(Icons.Outlined.Refresh, R.string.action_reload, { reloads++ })
        }
    }
}
