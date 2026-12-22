package uz.alien.voidide.workspace

import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.clearText
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.WrapText
import androidx.compose.material.icons.automirrored.rounded.Redo
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.outlined.AutoFixHigh
import androidx.compose.material.icons.outlined.BugReport
import androidx.compose.material.icons.outlined.CleaningServices
import androidx.compose.material.icons.outlined.Gamepad
import androidx.compose.material.icons.rounded.Menu
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import uz.alien.voidide.R
import uz.alien.voidide.editor.core.Language
import uz.alien.voidide.editor.theme.EditorTheme
import uz.alien.voidide.editor.view.CodeView
import uz.alien.voidide.projects.ProjectException
import uz.alien.voidide.pytools.ToolUnavailable
import uz.alien.voidide.runner.PythonRunner
import uz.alien.voidide.runner.PythonRunner.Phase
import uz.alien.voidide.ui.appViewModel
import uz.alien.voidide.ui.components.PageDialog
import uz.alien.voidide.ui.components.VoidMenu
import uz.alien.voidide.ui.components.VoidMenuItem
import uz.alien.voidide.ui.components.VoidScaffold
import uz.alien.voidide.ui.theme.Spacing
import uz.alien.voidide.ui.theme.VoidTheme

/**
 * The workspace of one project, full screen (no tab bar of the app).
 *
 * - The top bar has the workspace's tools: undo and redo (for the page's field), Run or Stop.
 *   A long press on Run: Debug.
 * - One rounded card: the tab row on its tone, and under it a sheet in the editor's colours,
 *   its top corners rounded too, with one of two pages side by side, reached by the tabs only
 *   (a swipe would fight scrolling the code sideways): the open file's code (projects will open
 *   several, each its own tab), or a result window (the console always; a canvas or the
 *   program's web page when it opens one). Each page has its own tools, floating in its corner.
 * - The arrow pad over the page and the symbol keys under the card type into the page's field:
 *   the code, or the console's input line ([KeyTarget]).
 *
 * Run shows the console and, if the keyboard is up, moves the focus to the console's cursor, so
 * the keyboard stays up. input() and a new canvas bring their window up; a traceback's line goes
 * back to the code. Back from the results goes to the code first. The sides are narrow (the top
 * bar keeps Android's own): the code needs the width.
 *
 * Debug is for reading, not typing: the keyboard goes when it starts and at every stop, and
 * comes only for input() (sending the answer puts it away again). Each stop shows its line in
 * the code with the variables' values, unless the step was taken on another page (the steps
 * replace the arrow keys, on every page): then that page stays. On the code, a step that printed
 * keeps the highlight on the line that ran, its last line of output under it, until a step key
 * says it was seen (that press does not step); then the highlight moves on and the output stays
 * after that line. input() is answered right under the line that asks ([ConsolePeek]). When the
 * run ends (its last output seen the same way), the console shows all it printed.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun WorkspaceRouteScreen(projectId: String, onBack: () -> Unit) {
    val vm = appViewModel {
        WorkspaceViewModel(it.settings, it.projects, projectId, it::tyClient, it.formatter, it.runner)
    }
    val shownProject by vm.projectState.collectAsStateWithLifecycle()
    val project = shownProject
    if (project == null) {
        // Deleted meanwhile: nothing to show
        LaunchedEffect(Unit) { onBack() }
        return
    }
    val tree by vm.tree.collectAsStateWithLifecycle()
    val openFiles by vm.openFiles.collectAsStateWithLifecycle()
    val currentFile by vm.current.collectAsStateWithLifecycle()
    val drawer = rememberDrawerState(DrawerValue.Closed)
    val textSize by vm.textSize.collectAsStateWithLifecycle()
    val wrap by vm.wrap.collectAsStateWithLifecycle()
    val arrowKeys by vm.arrowKeys.collectAsStateWithLifecycle()
    val revision by vm.revision.collectAsStateWithLifecycle()
    val status by vm.runner.status.collectAsStateWithLifecycle()
    val lines by vm.runner.console.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val keyboard = LocalSoftwareKeyboardController.current
    // Leaving the workspace (← or the system's back): its keyboard goes with it. Anywhere else
    // the keyboard stays as the user left it.
    DisposableEffect(Unit) { onDispose { keyboard?.hide() } }
    LaunchedEffect(vm) {
        vm.messages.collect { snackbar.showSnackbar(context.messageText(it), withDismissAction = true) }
    }

    // A JavaScript program (▶ on a .js file): run in a browser of its own, unseen, into the console
    val scriptHost = remember { ScriptHost(context, vm::pageFile, vm.runner) }
    DisposableEffect(scriptHost) { onDispose { scriptHost.destroy() } }

    // The editor's own palette, its day or night variant with the app
    val dark = VoidTheme.colors.isDark
    val theme = remember(dark) { EditorTheme.resolve(EditorTheme.DEFAULT, systemDark = dark) }
    val busy = status.busy || scriptHost.running != null
    val waiting = status.phase == Phase.WaitingInput || scriptHost.waiting != null
    val debugging = status.debugging
    val pause = status.pause
    val pausedFile = pause?.let(vm::pausedFile)
    // The stop's variables (a function's own over the module's of the same name), and the lines
    // they show after: the stopped code's own (not its functions' bodies), up to the stopped line
    val debugValues = remember(pause) {
        pause?.let { p ->
            (p.globals.orEmpty() + p.locals).associate { it.name to CodeView.DebugValue(it.name, it.type, it.value) }
        }.orEmpty()
    }
    val debugLines = remember(pause) { pause?.lines?.mapTo(mutableSetOf()) { it - 1 }.orEmpty() }
    val breakpoints by vm.breakpoints.collectAsStateWithLifecycle()
    val canvas = status.canvas
    val serverUrl = status.serverUrl
    // The project's own web page (▶ without a main.py): in the same Web window as a server
    val webPage by vm.page.collectAsStateWithLifecycle()
    val pageRevision by vm.pageRevision.collectAsStateWithLifecycle()
    val web = serverUrl != null || webPage != null
    // The page lives as long as the workspace: it keeps up with its files (and tells its errors)
    // while the code is shown, and the console's line runs in it
    val pageHost = remember { PageHost(context, vm::pageFile) }
    DisposableEffect(pageHost) { onDispose { pageHost.destroy() } }
    LaunchedEffect(serverUrl, webPage, pageRevision) {
        val entry = webPage
        when {
            serverUrl != null -> pageHost.showServer(serverUrl)
            entry != null -> pageHost.show(entry, pageRevision)
            else -> pageHost.clear()
        }
    }
    PageDialogs(pageHost)
    scriptHost.asking?.let { ask ->
        PageDialog(
            title = scriptHost.running.orEmpty(),
            message = ask.message,
            input = null,
            cancellable = true,
            onOk = { scriptHost.answer(true) },
            onCancel = { scriptHost.answer(false) },
        )
    }
    val results = buildList {
        add(ResultKind.Console)
        if (canvas != null) add(ResultKind.Canvas)
        if (web) {
            add(ResultKind.Web)
            add(ResultKind.BrowserConsole)
        }
    }

    val pager = rememberPagerState { PAGES }
    var result by rememberSaveable { mutableStateOf(ResultKind.Console) }
    // A window that went away (the program ended its server, the canvas was closed): the console
    val shown = result.takeIf { it in results } ?: ResultKind.Console
    val onCode = pager.onPage(CODE)

    // The fields the workspace's own keys type into: the shown file's code, the console's input line
    val codeViews = remember { mutableStateMapOf<String, CodeView>() }
    val codeView = currentFile?.let { codeViews[it] }
    val input = remember { TextFieldState() }
    val inputFocus = remember { FocusRequester() }
    val codeKeys = codeView?.let { remember(it) { CodeKeys(it) } }
    val inputKeys = remember { FieldKeys(input, inputFocus) }
    // The browser console's own line (JavaScript, run in the page)
    val pageInput = remember { TextFieldState() }
    val pageInputFocus = remember { FocusRequester() }
    val pageInputKeys = remember { FieldKeys(pageInput, pageInputFocus) }
    // Debug asks for input() on the code itself (see ConsolePeek): its field, the same text
    val peekFocus = remember { FocusRequester() }
    val peekKeys = remember { FieldKeys(input, peekFocus) }
    val askingOnCode = debugging && waiting && onCode
    /** The file and line (from 1) that waits in input() during a Debug run, as the runner tells it. */
    val askingAt = status.asking?.takeIf { debugging && waiting }?.let { vm.projectFile(it.file) to it.line }
    val target: KeyTarget? = when {
        askingOnCode -> peekKeys
        onCode -> codeKeys
        shown == ResultKind.Console -> inputKeys
        shown == ResultKind.BrowserConsole -> pageInputKeys
        else -> null
    }

    fun showResult(kind: ResultKind) {
        result = kind
        scope.launch { pager.animateScrollToPage(RESULTS) }
    }
    fun showCode() = scope.launch { pager.animateScrollToPage(CODE) }
    /** The last Debug step was taken off the code (in the console, on the canvas): its stops stay there. */
    var stepsOffCode by remember { mutableStateOf(false) }
    /**
     * A step printed: the highlight stays on the line that ran (where the step was taken), with
     * what it printed under it, until the learner says they have seen it (the next step key:
     * that press only moves the highlight on to where the program stopped).
     */
    var stepHoldDone by remember { mutableStateOf<PythonRunner.Pause?>(null) }
    /** A Debug run is on, or has just ended and its last step's output still shows on the code. */
    var wasDebugging by remember { mutableStateOf(false) }
    // The console as it was when the current Debug step began: what came after is what it printed
    var stepFrom by remember { mutableIntStateOf(0) }
    var stepFromLast by remember { mutableStateOf<PythonRunner.Line?>(null) }
    /**
     * The file and line (from 1) the current step runs: where it was stopped when it was taken.
     * Null for Continue: many lines run, so what it printed is not one line's doing.
     */
    var stepLine by remember { mutableStateOf<Pair<String, Int>?>(null) }
    fun markStep(step: PythonRunner.Step? = null) {
        stepFrom = lines.size
        stepFromLast = lines.lastOrNull()
        stepLine = pause?.takeIf { step != PythonRunner.Step.Continue }?.let { p -> pausedFile?.let { it to p.line } }
    }
    /** The program's lines since the step began (a line it was still writing counts again). */
    val printed = remember(lines, stepFrom, stepFromLast) {
        val from = if (stepFrom > 0 && lines.getOrNull(stepFrom - 1) != stepFromLast) stepFrom - 1 else stepFrom
        lines.drop(from.coerceIn(0, lines.size)).filter { it.note == null }
    }
    // Decided in the frame the stop (or the end) arrives, not a frame later in an effect: else
    // the highlight would jump to the next line and back. A step taken off the code is not held:
    // its output is in view already
    val stepHold = pause != null && stepHoldDone !== pause && printed.isNotEmpty() && stepLine != null && !stepsOffCode
    val endHold = wasDebugging && !debugging && printed.isNotEmpty() && stepLine != null && !stepsOffCode
    val holding = stepHold || endHold
    /** A step key: while a step's output is held, only "seen"; else the next step. */
    fun step(step: PythonRunner.Step) {
        when {
            stepHold -> stepHoldDone = pause
            endHold -> {
                wasDebugging = false
                showResult(ResultKind.Console)
            }
            else -> {
                stepHoldDone = pause
                stepsOffCode = !onCode
                markStep(step)
                vm.resume(step)
            }
        }
    }
    fun send() {
        val line = input.text.toString()
        input.clearText()
        if (scriptHost.running != null) scriptHost.send(line) else vm.sendInput(line)
        // Debug: the keyboard was up only for this answer; the program goes on to its next stop
        if (debugging) keyboard?.hide()
    }

    // Run with the keyboard up: the console's cursor takes the focus once it is there (running)
    var focusConsole by remember { mutableStateOf(false) }
    LaunchedEffect(busy, focusConsole) {
        if (busy && focusConsole) {
            focusConsole = false
            inputFocus.requestFocus()
        }
    }
    // The program asks for input: the console, where the answer is typed
    LaunchedEffect(waiting) {
        if (!waiting) return@LaunchedEffect
        // Debug keeps the keyboard down, except for an answer, typed on the code right under the
        // line that asks (ConsolePeek), never in the console
        if (debugging) {
            askingAt?.let { vm.showPaused(it.first) }   // its file's tab (another file may ask)
            showCode()
            delay(100)   // the field comes with the code page
            peekFocus.requestFocus()
            keyboard?.show()
        } else {
            showResult(ResultKind.Console)
            inputFocus.requestFocus()
        }
    }
    // A Debug run ended: what its last step printed shows under its line first, as at every
    // step (until a step key says it was seen), then the console with all it printed
    LaunchedEffect(debugging) {
        if (debugging) {
            wasDebugging = true
            return@LaunchedEffect
        }
        if (!wasDebugging || endHold) return@LaunchedEffect
        wasDebugging = false
        showResult(ResultKind.Console)
    }
    // Debug stopped at a line: its file's tab, and the code with the line and the values in it in
    // view; a step taken in the console stays there (what is printed is what is watched).
    // Debugging is reading, not typing: the keyboard stays down (it comes only for input())
    LaunchedEffect(pause) {
        if (pause != null && pausedFile != null) {
            keyboard?.hide()
            vm.showPaused(pausedFile)
            if (!stepsOffCode) showCode()
        }
    }
    // A canvas just opened: that is what the program wants to be seen
    LaunchedEffect(canvas != null) { if (canvas != null) showResult(ResultKind.Canvas) }
    BackHandler(enabled = pager.currentPage == RESULTS) { showCode() }
    BackHandler(enabled = drawer.isOpen) { scope.launch { drawer.close() } }
    val leave = { keyboard?.hide(); onBack() }
    val keyboardUp = WindowInsets.isImeVisible

    ModalNavigationDrawer(
        drawerState = drawer,
        // Closed, it opens from ☰ only: a swipe from the edge would fight scrolling the code
        gesturesEnabled = drawer.isOpen,
        drawerContent = {
            ModalDrawerSheet {
                FilesDrawer(
                    projectName = project.name,
                    tree = tree,
                    current = currentFile,
                    onOpen = { path -> vm.open(path); showCode(); scope.launch { drawer.close() } },
                    onNewFile = { path -> vm.createFile(path); showCode(); scope.launch { drawer.close() } },
                    onNewFolder = vm::createFolder,
                    onRename = vm::rename,
                    onDelete = vm::delete,
                    onAllProjects = leave,
                )
            }
        },
    ) {
    VoidScaffold(
        title = project.name,
        navigationIcon = {
            IconButton(onClick = { scope.launch { drawer.open() } }) {
                Icon(Icons.Rounded.Menu, contentDescription = stringResource(R.string.action_files))
            }
        },
        actions = {
            IconButton(onClick = { target?.undo() }, enabled = target != null) {
                Icon(Icons.AutoMirrored.Rounded.Undo, contentDescription = stringResource(R.string.editor_undo))
            }
            IconButton(onClick = { target?.redo() }, enabled = target != null) {
                Icon(Icons.AutoMirrored.Rounded.Redo, contentDescription = stringResource(R.string.editor_redo))
            }
            if (busy) {
                IconButton(onClick = { if (scriptHost.running != null) scriptHost.stop() else vm.stop() }) {
                    Icon(Icons.Rounded.Stop, contentDescription = stringResource(R.string.action_stop))
                }
            } else {
                // Long press: the shown file, when ▶ runs another (main.py while helpers.js shows)
                val entry = remember(currentFile, tree) { vm.entry() }
                RunButton(
                    thisFile = currentFile?.takeIf { it != entry && vm.canRun(it) },
                    canDebug = entry != null && vm.isPython(entry),
                ) { debug, file ->
                    // A web page has no run to follow: it shows, and that is all
                    when (val started = vm.run(debug, file)) {
                        WorkspaceViewModel.Started.Page -> {
                            showResult(ResultKind.Web)
                            return@RunButton
                        }
                        is WorkspaceViewModel.Started.Script -> scriptHost.run(started.entry)
                        else -> {}
                    }
                    markStep()
                    // Debug is followed on the code (its input() too); a run, in the console
                    if (debug) showCode() else showResult(ResultKind.Console)
                    // The keyboard stays: it now types into the console instead of hiding. Debug is
                    // for reading: the keyboard goes (it comes back for input())
                    if (debug) keyboard?.hide() else if (keyboardUp) focusConsole = true
                    stepsOffCode = false
                }
            }
            // The file's and the window's tools, out of the way of the code: Format, Clear, the
            // arrow keys, word wrap. Each only where it applies
            val formatLabel = stringResource(R.string.action_format)
            val clearLabel = stringResource(R.string.action_clear_console)
            val arrowsLabel = stringResource(if (arrowKeys) R.string.menu_hide_arrow_keys else R.string.menu_show_arrow_keys)
            val wrapLabel = stringResource(if (wrap) R.string.menu_wrap_off else R.string.menu_wrap_on)
            val portrait = isPortrait()
            WorkspaceMenu(buildList {
                if (onCode && !debugging && currentFile?.let(vm::isPython) == true) {
                    add(MenuAction(formatLabel, Icons.Outlined.AutoFixHigh, vm::format))
                }
                if (!onCode && shown == ResultKind.Console) add(MenuAction(clearLabel, Icons.Outlined.CleaningServices, vm::clearConsole))
                if (!onCode && shown == ResultKind.BrowserConsole) add(MenuAction(clearLabel, Icons.Outlined.CleaningServices, pageHost::clearConsole))
                // The arrow keys float where there is something to type into; portrait only (landscape is for reading)
                if (portrait && target != null) add(MenuAction(arrowsLabel, Icons.Outlined.Gamepad, vm::toggleArrowKeys))
                if (onCode) add(MenuAction(wrapLabel, Icons.AutoMirrored.Outlined.WrapText, vm::toggleWrap))
            })
        },
        // Over the keyboard when it is open, else it would hide behind it
        snackbarHost = { SnackbarHost(snackbar, Modifier.imePadding()) },
    ) { padding ->
        Column(
            Modifier
                .padding(padding)
                .consumeWindowInsets(padding)
                .imePadding()
                .fillMaxSize()
                .padding(horizontal = Spacing.xs),
        ) {
            Column(
                Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .clip(MaterialTheme.shapes.large)
                    .background(Color(theme.currentLine)),
            ) {
                WorkspaceTabs(
                    files = openFiles.map { it.substringAfterLast('/') },
                    selectedFile = if (onCode) openFiles.indexOf(currentFile).takeIf { it >= 0 } else null,
                    results = results,
                    selectedResult = if (onCode) null else shown,
                    running = busy,
                    onFile = { i -> vm.open(openFiles[i]); showCode() },
                    onCloseFile = { i -> vm.close(openFiles[i]) },
                    onCloseOthers = { i -> vm.closeOthers(openFiles[i]) },
                    onResult = ::showResult,
                    tone = Color.Transparent,
                    selectedBackground = Color(theme.background),
                    selectedContent = Color(theme.text),
                    modifier = Modifier.fillMaxWidth(),
                )
                // The page's sheet: rounded at the top too, and a hairline of the card's tone on
                // its sides and bottom, so its edges read apart from the tabs and the screen
                Box(
                    Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .padding(start = SHEET_EDGE, end = SHEET_EDGE, bottom = SHEET_EDGE)
                        .clip(SHEET)
                        .background(Color(theme.background)),
                ) {
                    HorizontalPager(
                        state = pager,
                        // Tabs only: a swipe would fight scrolling the code and the canvas
                        userScrollEnabled = false,
                        // Both pages stay alive: the editor keeps its undo and scroll, the canvas its view
                        beyondViewportPageCount = 1,
                        // The page off screen still draws: never over the tabs. A hairline of the sheet's
                        // own colour inside it: the current line's tone (the card's) never meets the edge
                        modifier = Modifier.fillMaxSize().padding(SHEET_EDGE).clip(PAGE),
                    ) { page ->
                        if (page == CODE) {
                            if (openFiles.isEmpty()) {
                                Text(
                                    stringResource(R.string.files_none_open),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(Spacing.l),
                                )
                            } else {
                                // One editor per open file, all alive (each keeps its undo and
                                // scroll); the shown one by its tab, never by a swipe
                                val files = rememberPagerState { openFiles.size }
                                LaunchedEffect(currentFile, openFiles) {
                                    openFiles.indexOf(currentFile).takeIf { it >= 0 }?.let { files.scrollToPage(it) }
                                }
                                HorizontalPager(
                                    state = files,
                                    userScrollEnabled = false,
                                    beyondViewportPageCount = openFiles.size,
                                    key = { openFiles[it] },
                                    modifier = Modifier.fillMaxSize(),
                                ) { i ->
                                    val path = openFiles[i]
                                    Box(Modifier.fillMaxSize()) {
                                        CodeEditor(
                                            breakpoints = breakpoints[path].orEmpty(),
                                            onBreakpointsChange = { vm.setBreakpoints(path, it) },
                                            executionLine = (if (holding) stepLine else askingAt ?: pausedFile?.let { f -> pause?.let { f to it.line } })
                                                ?.takeIf { it.first == path }?.second?.minus(1),
                                            debugValues = if (pausedFile == path) debugValues else emptyMap(),
                                            debugLines = if (pausedFile == path) debugLines else emptySet(),
                                            debugOutput = stepLine?.takeIf { it.first == path && pause != null && !holding }?.let { (_, line) ->
                                                printed.lastOrNull()?.let { last ->
                                                    val more = printed.size - 1
                                                    DebugOutput(line - 1, last.text,
                                                        if (more > 0) stringResource(R.string.debug_output_more, more) else "",
                                                        last.spans.lastOrNull()?.stream == PythonRunner.Stream.Err)
                                                }
                                            },
                                            onOutputTap = { showResult(ResultKind.Console) },
                                            session = vm.session(path),
                                            ty = vm.ty,
                                            language = Language.of(path),
                                            revision = revision,
                                            theme = theme,
                                            textSizeSp = textSize,
                                            wrap = wrap,
                                            onTextSizeChange = vm::changeTextSize,
                                            onTextChange = { vm.onTextChange(path, it) },
                                            onView = { view -> if (view != null) codeViews[path] = view else codeViews.remove(path) },
                                            modifier = Modifier.fillMaxSize(),
                                        )
                                        // The file's tools: Format (Python), and × to close its tab
                                        // (the tab row has no room for one). Not while debugging: the
                                        // code is read then, its top lines with their values in full view
                                    }
                                }
                            }
                        } else {
                            ResultPage(
                                kind = shown,
                                real = when (shown) {
                                    ResultKind.Console -> true
                                    ResultKind.Canvas -> canvas != null
                                    ResultKind.Web, ResultKind.BrowserConsole -> web
                                    else -> false
                                },
                                console = {
                                    ConsolePanel(
                                        lines = lines,
                                        theme = theme,
                                        input = input,
                                        inputFocus = inputFocus,
                                        waiting = waiting,
                                        onSend = ::send,
                                        onGoToLine = { file, line -> vm.goToLine(line, vm.projectFile(file)); showCode() },
                                        modifier = Modifier.fillMaxSize(),
                                    )
                                },
                                canvas = { if (canvas != null) CanvasPanel(vm.runner, canvas, vm::closeCanvas, Modifier.fillMaxSize()) },
                                web = { PagePanel(pageHost, Modifier.fillMaxSize()) },
                                browserConsole = {
                                    ConsolePanel(
                                        lines = pageHost.lines,
                                        theme = theme,
                                        input = pageInput,
                                        inputFocus = pageInputFocus,
                                        waiting = false,
                                        onSend = {
                                            pageHost.evaluate(pageInput.text.toString())
                                            pageInput.clearText()
                                        },
                                        onGoToLine = { file, line -> vm.goToLine(line, file); showCode() },
                                        modifier = Modifier.fillMaxSize(),
                                    )
                                },
                            )
                        }
                    }
                    // The arrow keys where a floating button would sit (landscape is for reading)
                    // Debugging: the steps take their place, on every page (landscape too: they are
                    // the only way to step). A step taken off the code keeps that page in view
                    if (debugging || endHold) {
                        DebugPad(
                            // Held output: a key says it was seen, so the keys work then too
                            paused = pause != null || holding,
                            theme = theme,
                            onStep = ::step,
                            modifier = Modifier.align(Alignment.BottomEnd).padding(Spacing.s),
                        )
                    } else if (target != null && arrowKeys && isPortrait()) {
                        ArrowPad(target, theme, Modifier.align(Alignment.BottomEnd).padding(Spacing.s))
                    }
                    // On the code, right under the line it came from: input()'s prompt and the answer's
                    // field, or for a moment what a step printed
                    if (askingOnCode) {
                        val at = askingAt ?: stepLine
                        PeekUnder(at?.let { codeViews[it.first] } ?: codeView, at?.second) { place ->
                            ConsolePeek(
                                line = lines.lastOrNull()?.takeIf { it.note == null },
                                theme = theme,
                                input = input,
                                inputFocus = peekFocus,
                                onSend = ::send,
                                modifier = place,
                            )
                        }
                    } else if (holding && onCode) {
                        PeekUnder(stepLine?.let { codeViews[it.first] }, stepLine?.second) { place ->
                            val more = printed.size - 1
                            ConsolePeek(
                                line = printed.lastOrNull(),
                                theme = theme,
                                suffix = if (more > 0) stringResource(R.string.debug_output_more, more) else "",
                                modifier = place,
                            )
                        }
                    }
                }
            }
            if (target != null && isPortrait()) SymbolBar(target)
            else Box(Modifier.padding(bottom = Spacing.xs))
        }
    }
    }
}

/** The shown result window: the real one, or (debug previews) a made-up one. */
@Composable
private fun ResultPage(
    kind: ResultKind,
    real: Boolean,
    console: @Composable () -> Unit,
    canvas: @Composable () -> Unit,
    web: @Composable () -> Unit,
    browserConsole: @Composable () -> Unit,
) {
    when {
        kind == ResultKind.Console -> console()
        !real -> MockPanel(kind, Modifier.fillMaxSize())
        kind == ResultKind.Canvas -> canvas()
        kind == ResultKind.Web -> web()
        kind == ResultKind.BrowserConsole -> browserConsole()
    }
}

/**
 * Run, the one orange control (the brand's signature on the main action). A long press opens
 * the other ways to run (Debug), so the top bar stays as small as it is.
 */
@Composable
private fun RunButton(
    /** The shown file, offered to run on its own (its name), or null. */
    thisFile: String?,
    /** What ▶ runs is Python: Debug is offered. */
    canDebug: Boolean,
    onRun: (debug: Boolean, file: String?) -> Unit,
) {
    var menu by remember { mutableStateOf(false) }
    Box {
        Box(
            Modifier
                .minimumInteractiveComponentSize()
                .size(40.dp)
                .clip(CircleShape)
                .combinedClickable(
                    onClickLabel = stringResource(R.string.action_run),
                    onLongClickLabel = stringResource(R.string.run_more),
                    onLongClick = { menu = true },
                    onClick = { onRun(false, null) },
                ),
            contentAlignment = Alignment.Center,
        ) {
            Icon(Icons.Rounded.PlayArrow, contentDescription = stringResource(R.string.action_run), tint = VoidTheme.colors.brand)
        }
        // Not focusable: opening it must not take the keyboard away
        VoidMenu(expanded = menu, onDismissRequest = { menu = false }, focusable = false) {
            if (thisFile != null) {
                VoidMenuItem(stringResource(R.string.run_file, thisFile.substringAfterLast('/')), onClick = { menu = false; onRun(false, thisFile) },
                    icon = Icons.Rounded.PlayArrow)
            }
            if (canDebug) {
                VoidMenuItem(stringResource(R.string.action_debug), onClick = { menu = false; onRun(true, null) }, icon = Icons.Outlined.BugReport)
            }
        }
    }
}

/**
 * [content] right under [line] (from 1) of [view], or over it when there is no room under it;
 * [content] gets the modifier that places it. No line yet: at the bottom.
 */
@Composable
private fun BoxScope.PeekUnder(view: CodeView?, line: Int?, content: @Composable (Modifier) -> Unit) {
    val density = LocalDensity.current
    var height by remember { mutableIntStateOf(0) }
    var y by remember { mutableStateOf<Int?>(null) }
    // Every frame while shown: the code scrolls, and the keyboard coming up makes it shorter;
    // the peek follows its line and always stays inside the code
    LaunchedEffect(view, line, height) {
        if (view == null || line == null) return@LaunchedEffect
        val gap = with(density) { Spacing.xs.toPx() }
        while (true) {
            val under = view.lineBottom(line - 1) + gap
            val at = if (under + height <= view.height) under else view.lineTop(line - 1) - gap - height
            y = at.coerceIn(0f, (view.height - height).coerceAtLeast(0).toFloat()).toInt()
            withFrameNanos { }
        }
    }
    content(
        Modifier
            .then(if (y != null) Modifier.offset { IntOffset(0, y ?: 0) } else Modifier.align(Alignment.BottomStart))
            .onSizeChanged { height = it.height }
            .padding(horizontal = Spacing.s),
    )
}

/** Debug builds: ⋮ with "Preview result windows" (made-up ones, to look at the layout). */
/** One entry of [WorkspaceMenu]. */
private class MenuAction(val label: String, val icon: ImageVector, val onClick: () -> Unit)

/** ⋮: the workspace's tools that apply where the learner is (the screen decides which). */
@Composable
private fun WorkspaceMenu(actions: List<MenuAction>) {
    var open by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { open = true }, enabled = actions.isNotEmpty()) {
            Icon(Icons.Rounded.MoreVert, contentDescription = stringResource(R.string.action_more))
        }
        // Not focusable: opening it must not take the keyboard away
        VoidMenu(expanded = open, onDismissRequest = { open = false }, focusable = false) {
            actions.forEach { action ->
                VoidMenuItem(action.label, onClick = { open = false; action.onClick() }, icon = action.icon)
            }
        }
    }
}

/** The page's sheet under the tabs: the card's rounding at the top, inside its edge at the bottom. */
private val SHEET_EDGE = 1.dp
private val SHEET = RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp, bottomStart = 15.dp, bottomEnd = 15.dp)

/** The page inside the sheet, [SHEET_EDGE] in: its corners one step smaller, so the gap stays even. */
private val PAGE = RoundedCornerShape(topStart = 15.dp, topEnd = 15.dp, bottomStart = 14.dp, bottomEnd = 14.dp)

private const val PAGES = 2
private const val CODE = 0
private const val RESULTS = 1

/** On [page], or headed there (the tab lights up as soon as it is tapped). */
private fun PagerState.onPage(page: Int) = targetPage == page

/** The message in the user's language. */
private fun Context.messageText(message: WorkspaceMessage): String = when (message) {
    is WorkspaceMessage.FormatFailed ->
        if (message.line != null) getString(R.string.format_failed_line, message.line, message.message)
        else getString(R.string.format_failed, message.message)
    is WorkspaceMessage.FormatUnavailable -> getString(R.string.format_failed, getString(message.reason.text))
    is WorkspaceMessage.Kept -> getString(R.string.sample_kept, message.name)
    is WorkspaceMessage.FileRefused -> getString(
        when (message.reason) {
            ProjectException.Reason.AlreadyExists -> R.string.file_error_exists
            ProjectException.Reason.InvalidName -> R.string.file_error_name
            ProjectException.Reason.OutsideProject -> R.string.file_error_outside
            ProjectException.Reason.RenameFailed -> R.string.file_error_rename
            ProjectException.Reason.ProjectFolder -> R.string.file_error_project
        },
        message.path,
    )
}

/** Why a tool cannot be used, in words (the same for ty and ruff). */
private val ToolUnavailable.text: Int
    get() = when (this) {
        ToolUnavailable.UnsupportedAbi -> R.string.tool_unsupported_device
        ToolUnavailable.NotInstalled -> R.string.tool_not_installed
        ToolUnavailable.NotStarted, ToolUnavailable.Stopped -> R.string.tool_not_started
        ToolUnavailable.TimedOut -> R.string.tool_timed_out
    }
