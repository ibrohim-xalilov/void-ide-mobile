package uz.alien.voidide.workspace

import android.content.Context
import android.content.res.Configuration
import android.view.KeyEvent
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardTab
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import uz.alien.voidide.R
import uz.alien.voidide.editor.assist.CompletionContext
import uz.alien.voidide.editor.assist.CompletionRanker
import uz.alien.voidide.editor.assist.EditSession
import uz.alien.voidide.editor.assist.EditorAssist
import uz.alien.voidide.editor.assist.Suggestion
import uz.alien.voidide.editor.assist.TextDiff
import uz.alien.voidide.editor.assist.WebCompletions
import uz.alien.voidide.editor.assist.WebContext
import uz.alien.voidide.editor.core.Language
import uz.alien.voidide.editor.core.SmartScroll
import uz.alien.voidide.editor.theme.EditorTheme
import uz.alien.voidide.editor.view.CodeView
import uz.alien.voidide.editor.view.SuggestionRow
import uz.alien.voidide.pytools.TyClient
import uz.alien.voidide.ui.theme.Spacing
import uz.alien.voidide.ui.theme.VoidMono
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/**
 * The code editor area: our own [CodeView]. ty's suggestions open under the line being typed,
 * the call's signature and the errors in a card over it. The screen puts it in its card, with
 * the arrow pad over it and the [SymbolBar] under it; [onView] hands it the view those keys
 * type into (see [CodeKeys]).
 *
 * The text lives in [session] (it survives the view, e.g. a rotation); [CodeBridge] keeps the
 * two equal. [revision] changes when the session was changed from outside (formatting).
 */
@Composable
fun CodeEditor(
    session: EditSession,
    ty: TyClient,
    /** The file's language: its colours; ty's help and breakpoints are for Python only. */
    language: Language,
    revision: Int,
    theme: EditorTheme,
    textSizeSp: Float,
    /** Long lines wrap onto the next rows (continuing one indent deeper), or scroll sideways. */
    wrap: Boolean,
    onTextSizeChange: (Float) -> Unit,
    /** The text changed (typed, helped, picked): the screen's own reaction to it. */
    onTextChange: (String) -> Unit,
    onView: (CodeView?) -> Unit,
    modifier: Modifier = Modifier,
    /** Lines (from 0) with a breakpoint; a tap on a line number changes them (Python files only). */
    breakpoints: Set<Int> = emptySet(),
    onBreakpointsChange: ((Set<Int>) -> Unit)? = null,
    /** The line (from 0) a Debug run is stopped at in this file, or null. */
    executionLine: Int? = null,
    /** That stop's variables, shown after the lines (from 0) of [debugLines] that use them. */
    debugValues: Map<String, CodeView.DebugValue> = emptyMap(),
    debugLines: Set<Int> = emptySet(),
    /** What the last Debug step printed, after the line (from 0) it ran: see [CodeView.setDebugOutput]. */
    debugOutput: DebugOutput? = null,
    onOutputTap: () -> Unit = {},
) {
    var bridge by remember { mutableStateOf<CodeBridge?>(null) }
    val groups = CompletionRanker.Group.entries.associateWith { stringResource(it.title) }
    Box(modifier) {
        AndroidView(
            factory = { context ->
                CodeBridge(context, session, ty, groups, onTextSizeChange, onTextChange).also { bridge = it; onView(it.view) }.view
                    .also { it.language = language }
            },
            update = { view ->
                if (view.theme != theme) view.theme = theme
                view.textSizeSp = textSizeSp
                view.wrap = wrap
                view.language = language
                bridge?.takeSession(revision)
                view.breakpoints = breakpoints
                view.onBreakpointsChanged = onBreakpointsChange?.takeIf { language == Language.Python }
                view.executionLine = executionLine
                view.setDebugValues(debugValues, debugLines)
                view.setDebugOutput(debugOutput?.line, debugOutput?.text.orEmpty(), debugOutput?.more.orEmpty(), debugOutput?.error == true)
                view.onOutputTapped = onOutputTap
            },
            onRelease = { onView(null) },
            modifier = Modifier.fillMaxSize(),
        )
    }
    // ty's errors as marks in the code, as they come
    val current = bridge
    LaunchedEffect(ty, current, language) {
        if (current == null || language != Language.Python) return@LaunchedEffect
        ty.state.map { it.diagnostics }.distinctUntilChanged().collect { current.showDiagnostics(it) }
    }
}

/** What a Debug step printed: its last line [text] and [more] (how many before it, in words), after [line] (from 0). */
data class DebugOutput(val line: Int, val text: String, val more: String, val error: Boolean)

/** Landscape is for reading: the keyboard stays away there, so no keys for it either. */
@Composable
fun isPortrait(): Boolean = LocalConfiguration.current.orientation != Configuration.ORIENTATION_LANDSCAPE

/** What each completion group is called in the list. */
private val CompletionRanker.Group.title: Int
    get() = when (this) {
        CompletionRanker.Group.Param -> R.string.completion_group_param
        CompletionRanker.Group.Local -> R.string.completion_group_local
        CompletionRanker.Group.Keyword -> R.string.completion_group_keyword
        CompletionRanker.Group.Name -> R.string.completion_group_name
        CompletionRanker.Group.Module -> R.string.completion_group_module
        CompletionRanker.Group.AutoImport -> R.string.completion_group_auto_import
        CompletionRanker.Group.Tag -> R.string.completion_group_tag
        CompletionRanker.Group.Attribute -> R.string.completion_group_attribute
        CompletionRanker.Group.Property -> R.string.completion_group_property
        CompletionRanker.Group.Value -> R.string.completion_group_value
    }

/**
 * Keeps the code view and the [EditSession] in step. Every user edit goes to the session; when
 * its help (bracket pairs, indentation, templates) wants a different text, that is applied
 * back at once, as one small replacement, before the next frame. ty's suggestions, signature
 * and errors are asked for here and handed to the view.
 */
private class CodeBridge(
    context: Context,
    private val session: EditSession,
    private val ty: TyClient,
    private val groups: Map<CompletionRanker.Group, String>,
    onTextSizeChange: (Float) -> Unit,
    private val onTextChange: (String) -> Unit,
) : CodeView.Listener {

    val view = CodeView(context).also {
        it.listener = this
        it.onTextSizeChanged = onTextSizeChange
        val state = session.state
        it.setText(state.text, state.end)
        // The cursor shows from the start (focus only: the keyboard comes with a tap)
        it.post { if (!it.hasFocus()) it.requestFocus() }
    }

    /** True while our own change goes into the view: the session has it already. */
    private var applying = false

    /** The [CodeEditor] revision the view has taken. */
    private var revision = 0

    override fun onChanged(view: CodeView, textChanged: Boolean) {
        if (applying) return
        val before = session.state.text
        val input = EditSession.State(view.text, view.selectionStart, view.selectionEnd)
        // While the keyboard composes a word, its text is provisional: no help
        val shown = session.onChange(input, assist = !view.isComposing)
        if (shown != input) push(shown)
        if (shown.text != before) {
            if (view.python) ty.updateText(shown.text)   // errors; suggestions are asked below
            onTextChange(shown.text)
        }
        askTy(suggest = textChanged)
    }

    /** The session changed outside the editor ([revision] moved on): show its text. */
    fun takeSession(revision: Int) {
        if (revision == this.revision) return
        this.revision = revision
        view.hideSuggestions()
        view.hideSignature()
        push(session.state)
    }

    fun showDiagnostics(list: List<TyClient.Diagnostic>) {
        view.setMarks(marks(view, list))
    }

    /** The session's text and selection into the view, as one undoable change. */
    private fun push(state: EditSession.State) {
        applying = true
        try {
            val change = TextDiff.between(view.text, state.text)
            if (change != null) view.replace(change.start, change.end, change.text, state.end)
            if (view.selectionStart != state.start || view.selectionEnd != state.end) {
                view.setSelection(state.start, state.end, SmartScroll.Cause.Edit)
            }
        } finally {
            applying = false
        }
    }

    /**
     * Suggestions while a word is typed (a moved cursor closes them) and the signature of
     * the call. [force]: a list even without a word (right after "import ", a template).
     */
    private fun askTy(suggest: Boolean, force: Boolean = false) {
        if (view.language in WebContext.WEB && view.selectionStart == view.selectionEnd) return suggestWeb(suggest)
        if (!view.python || view.selectionStart != view.selectionEnd) {
            view.hideSuggestions()
            view.hideSignature()
            return
        }
        val t = view.text
        val c = view.selectionEnd
        fun stillHere() = view.text == t && view.selectionEnd == c
        // Right after "(" the signature says what goes there; a list would hide the code
        val typingWord = force || suggest && (CompletionContext.identifierBefore(t, c).isNotEmpty() || t.getOrNull(c - 1) == '.')
        if (typingWord) {
            ty.complete(t, c) { list ->
                // No answer (too slow): the list stays as it is rather than blink off and on
                if (!stillHere() || list == null) return@complete
                if (list.isEmpty()) view.hideSuggestions()
                else view.showSuggestions(list.take(MAX_ROWS).map(::row)) { i -> pick(list[i]) }
            }
        } else {
            view.hideSuggestions()
        }
        ty.signatureHelp(t, c) { sig ->
            if (!stillHere()) return@signatureHelp
            // `(...) -> Unknown` (an undefined function) says nothing: no card for it
            if (sig == null || (sig.parameters.isEmpty() && "Unknown" in sig.label)) return@signatureHelp view.hideSignature()
            // ty's label is "(a, b) -> T" (a generic class: "[T](a, b)"): put the called name
            // in front, "print(a, b) -> T", "FastAPI[AppType](…)"
            val name = if (sig.label.startsWith("(") || sig.label.startsWith("[")) calleeName(t, c) else ""
            view.showSignature(name + sig.label, sig.active?.let { sig.parameters[it].let { r -> (r.first + name.length)..(r.last + name.length) } })
        }
    }

    /**
     * HTML, CSS and JavaScript: our own word lists ([WebCompletions]), at once (no server to
     * wait for). While typing only; a moved cursor closes the list.
     */
    private fun suggestWeb(suggest: Boolean) {
        view.hideSignature()
        val list = if (suggest) WebCompletions.complete(view.language, view.text, view.selectionEnd) else emptyList()
        if (list.isEmpty()) view.hideSuggestions()
        else view.showSuggestions(list.take(MAX_ROWS).map(::row)) { i -> pick(list[i]) }
    }

    /** A suggestion was tapped. */
    private fun pick(s: Suggestion) {
        view.hideSuggestions()
        if (view.python) {
            ty.recordPick(s)
            ty.clearSuggestions()
        }
        val state = session.pick(s)
        push(state)
        if (view.python) ty.updateText(state.text)
        onTextChange(state.text)
        // "import ▮", "for ▮ in …": the next suggestions are useful right away
        askTy(suggest = true, force = s.insert.endsWith(" ") || s.cursorInInsert != null)
    }

    private fun row(s: Suggestion) =
        SuggestionRow(s.label, s.hint ?: groups[s.group], s.badge.letter, KIND_COLORS.getValue(s.badge))

    companion object {
        private const val MAX_ROWS = 40

        /** The name before the "(" of the call the cursor is in: "print" in `print(x, |`. */
        fun calleeName(text: String, cursor: Int): String {
            var depth = 0
            var i = cursor - 1
            while (i >= 0) {
                when (text[i]) {
                    ')', ']', '}' -> depth++
                    '[', '{' -> if (depth == 0) return "" else depth--
                    '(' -> if (depth == 0) break else depth--
                }
                i--
            }
            if (i < 0) return ""
            var start = i
            while (start > 0 && (text[start - 1].isLetterOrDigit() || text[start - 1] == '_' || text[start - 1] == '.')) start--
            return text.substring(start, i)
        }

        /** The badge letter's colour in the list: what kind of thing the name is. */
        private val KIND_COLORS = mapOf(
            CompletionRanker.Badge.Variable to 0xFF66BB6A.toInt(),
            CompletionRanker.Badge.Function to 0xFF42A5F5.toInt(),
            CompletionRanker.Badge.Class to 0xFFFFA726.toInt(),
            CompletionRanker.Badge.Module to 0xFF26C6DA.toInt(),
            CompletionRanker.Badge.Keyword to 0xFFAB47BC.toInt(),
            CompletionRanker.Badge.Param to 0xFFEC407A.toInt(),
            CompletionRanker.Badge.Tag to 0xFFFFA726.toInt(),
            CompletionRanker.Badge.Attribute to 0xFFAB47BC.toInt(),
            CompletionRanker.Badge.Property to 0xFF42A5F5.toInt(),
            CompletionRanker.Badge.Value to 0xFF66BB6A.toInt(),
        )

        /** ty's errors (line, UTF-16 character) as positions in the view's text. */
        fun marks(view: CodeView, list: List<TyClient.Diagnostic>): List<CodeView.Mark> {
            if (list.isEmpty()) return emptyList()
            val lines = view.text.split('\n')
            fun at(line: Int, ch: Int): Int? =
                if (line !in lines.indices) null else view.index(line, ch.coerceIn(0, lines[line].length))
            return list.mapNotNull { d ->
                val start = at(d.line, d.startChar) ?: return@mapNotNull null
                val end = at(d.endLine, d.endChar) ?: start
                // In full: the card shows the first line, the rest ("info:" lines) on a tap
                CodeView.Mark(start, maxOf(start, end), d.severity == 1, d.message)
            }
        }
    }
}

/**
 * Keys a phone keyboard hides behind extra taps, for whichever field the page has ([target]).
 * In the code a bracket or quote goes through the same help as typing it (pairs, typing over
 * a closer). Undo and redo are in the top bar.
 */
@Composable
fun SymbolBar(target: KeyTarget, modifier: Modifier = Modifier) {
    val indent = stringResource(R.string.editor_indent)
    Row(
        modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(vertical = Spacing.s),
        horizontalArrangement = Arrangement.spacedBy(Spacing.xs),
    ) {
        // An icon, not "⇥": the code font has no such glyph, and a fallback one came out smaller
        BarKey(indent, { target.type(EditorAssist.INDENT) }) { color ->
            Icon(Icons.AutoMirrored.Rounded.KeyboardTab, contentDescription = null, tint = color, modifier = Modifier.size(20.dp))
        }
        for (key in SYMBOLS) {
            BarKey(null, { target.type(key) }) { color -> Text(key, style = VoidMono.copy(fontSize = 16.sp), color = color) }
        }
    }
}

private val SYMBOLS = listOf("(", ")", ":", "\"", "'", "[", "]", "{", "}", "=", ".", ",", "_", "#")

/** One key: all the same size, whether a symbol or an icon is on it. */
@Composable
private fun BarKey(spoken: String?, onClick: () -> Unit, face: @Composable (Color) -> Unit) {
    Box(
        Modifier
            .size(width = KEY_WIDTH, height = KEY_HEIGHT)
            .clip(MaterialTheme.shapes.small)
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .clickable(onClick = onClick)
            .then(if (spoken != null) Modifier.semantics { contentDescription = spoken } else Modifier),
        contentAlignment = Alignment.Center,
    ) { face(MaterialTheme.colorScheme.onSurface) }
}

private val KEY_WIDTH = 40.dp
private val KEY_HEIGHT = 40.dp

/**
 * The arrow keys as a cross (up, left and right, down), in the page's corner where a floating
 * button would be; they move the cursor of [target] (the code, the console's input). Placed by arithmetic rather than rows: four round keys around a
 * centre, each [ARROW_SHIFT] from it, so neighbours nearly touch along the diagonal.
 * The side of the centre a finger lands on is its key (no gaps to miss into); held,
 * it repeats. The whole pad takes its touches: none falls through into the code.
 */
@Composable
fun ArrowPad(target: KeyTarget, theme: EditorTheme, modifier: Modifier = Modifier) {
    // In the editor's colours, not the app's: it sits on the code
    val text = Color(theme.text)
    val line = text.copy(alpha = 0.35f)
    val mark = text.copy(alpha = 0.75f)
    val back = Color(theme.background).copy(alpha = 0.12f)
    val pressedBack = Color(theme.cursor).copy(alpha = 0.30f)   // the cursor's colour while held
    var pressed by remember { mutableStateOf<Int?>(null) }
    val spoken = stringResource(R.string.editor_arrows)
    Canvas(
        modifier
            .size(ARROW_SHIFT * 2 + ARROW_KEY)
            .semantics { contentDescription = spoken }
            .pointerInput(target) {
                coroutineScope {
                    awaitEachGesture {
                        val down = awaitFirstDown()
                        down.consume()
                        val code = arrowAt(down.position.x - size.width / 2f, down.position.y - size.height / 2f)
                        pressed = code
                        // The cursor shows at once (it is drawn only in a focused field);
                        // the keyboard stays as it is.
                        target.focus()
                        val repeater = launch {
                            target.arrow(code)
                            delay(REPEAT_DELAY_MS)
                            while (true) {
                                target.arrow(code)
                                delay(REPEAT_EVERY_MS)
                            }
                        }
                        try {
                            waitForUpOrCancellation()
                        } finally {
                            repeater.cancel()
                            pressed = null
                        }
                    }
                }
            },
    ) {
        val shift = ARROW_SHIFT.toPx()
        val r = ARROW_KEY.toPx() / 2f
        val h = r * 0.34f   // half the triangle's height
        // Rounded corners: a soft triangle, not a sharp one
        val stroke = Stroke(width = 1.5.dp.toPx(), join = StrokeJoin.Round, pathEffect = PathEffect.cornerPathEffect(h * 0.45f))
        for ((code, degrees) in ARROW_KEYS) {
            val angle = Math.toRadians(degrees.toDouble())
            val c = Offset(center.x + shift * cos(angle).toFloat(), center.y + shift * sin(angle).toFloat())
            drawCircle(if (pressed == code) pressedBack else back, r, c)
            drawCircle(line, r - 0.5.dp.toPx(), c, style = Stroke(1.dp.toPx()))
            rotate(degrees, c) {
                drawPath(Path().apply {
                    moveTo(c.x + h, c.y)
                    lineTo(c.x - h, c.y - h * 1.15f)
                    lineTo(c.x - h, c.y + h * 1.15f)
                    close()
                }, mark, style = stroke)
            }
        }
    }
}

/** Each key's direction from the pad's centre, in degrees (0 = right, 90 = down). */
private val ARROW_KEYS = listOf(
    KeyEvent.KEYCODE_DPAD_RIGHT to 0f,
    KeyEvent.KEYCODE_DPAD_DOWN to 90f,
    KeyEvent.KEYCODE_DPAD_LEFT to 180f,
    KeyEvent.KEYCODE_DPAD_UP to 270f,
)

/** The key on the side of the centre the finger is: ([dx], [dy]) from it. */
private fun arrowAt(dx: Float, dy: Float): Int = when {
    abs(dx) >= abs(dy) -> if (dx >= 0) KeyEvent.KEYCODE_DPAD_RIGHT else KeyEvent.KEYCODE_DPAD_LEFT
    else -> if (dy >= 0) KeyEvent.KEYCODE_DPAD_DOWN else KeyEvent.KEYCODE_DPAD_UP
}

/**
 * A key's diameter, and its centre's distance from the pad's: neighbours' centres are
 * SHIFT·√2 apart, a hair more than a diameter, so they nearly touch.
 */
internal val ARROW_KEY = 32.dp
internal val ARROW_SHIFT = 24.dp

/** Like a laptop's key repeat: the first repeat after a pause, then about 20 a second. */
private const val REPEAT_DELAY_MS = 400L
private const val REPEAT_EVERY_MS = 50L
