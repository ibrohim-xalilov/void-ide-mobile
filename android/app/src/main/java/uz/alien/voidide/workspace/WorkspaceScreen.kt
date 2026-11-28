package uz.alien.voidide.workspace

import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.clearText
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Redo
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.outlined.AutoFixHigh
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import uz.alien.voidide.projects.ProjectException
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.material3.rememberDrawerState
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.DrawerValue
import androidx.compose.material.icons.rounded.Menu
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.window.PopupProperties
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.launch
import uz.alien.voidide.R
import uz.alien.voidide.editor.theme.EditorTheme
import uz.alien.voidide.editor.view.CodeView
import uz.alien.voidide.pytools.ToolUnavailable
import uz.alien.voidide.runner.PythonRunner.Phase
import uz.alien.voidide.ui.appViewModel
import uz.alien.voidide.ui.components.VoidScaffold
import uz.alien.voidide.ui.theme.Spacing
import uz.alien.voidide.ui.theme.VoidTheme

/**
 * The workspace of one project, full screen (no tab bar of the app).
 *
 * - The top bar has the workspace's tools: undo and redo (for the page's field), Run or Stop.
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
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun WorkspaceRouteScreen(projectId: String, onBack: () -> Unit) {
    val vm = appViewModel {
        WorkspaceViewModel(it.settings, it.projects, projectId, it::tyClient, it.formatter, it.runner)
    }
    val project = vm.project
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

    // The editor's own palette, its day or night variant with the app
    val dark = VoidTheme.colors.isDark
    val theme = remember(dark) { EditorTheme.resolve(EditorTheme.DEFAULT, systemDark = dark) }
    val busy = status.phase == Phase.Running || status.phase == Phase.WaitingInput
    val waiting = status.phase == Phase.WaitingInput
    val canvas = status.canvas
    val serverUrl = status.serverUrl
    var preview by rememberSaveable { mutableStateOf(false) }
    val results = buildList {
        add(ResultKind.Console)
        if (canvas != null) add(ResultKind.Canvas)
        if (serverUrl != null) add(ResultKind.Web)
        if (preview) PREVIEW_RESULTS.forEach { if (it !in this) add(it) }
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
    val target: KeyTarget? = when {
        onCode -> codeKeys
        shown == ResultKind.Console -> inputKeys
        else -> null
    }

    fun showResult(kind: ResultKind) {
        result = kind
        scope.launch { pager.animateScrollToPage(RESULTS) }
    }
    fun showCode() = scope.launch { pager.animateScrollToPage(CODE) }
    fun send() {
        vm.sendInput(input.text.toString())
        input.clearText()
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
        if (waiting) {
            showResult(ResultKind.Console)
            inputFocus.requestFocus()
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
                IconButton(onClick = vm::stop) {
                    Icon(Icons.Rounded.Stop, contentDescription = stringResource(R.string.action_stop))
                }
            } else {
                // Run is the one orange control: the brand's signature on the main action
                IconButton(onClick = {
                    vm.run()
                    showResult(ResultKind.Console)
                    // The keyboard stays: it now types into the console instead of hiding
                    if (keyboardUp) focusConsole = true
                }) {
                    Icon(Icons.Rounded.PlayArrow, contentDescription = stringResource(R.string.action_run),
                        tint = VoidTheme.colors.brand)
                }
            }
            if (remember { context.isDebuggable() }) PreviewMenu(preview, onToggle = { preview = !preview })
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
                                            session = vm.session(path),
                                            ty = vm.ty,
                                            python = vm.isPython(path),
                                            revision = revision,
                                            theme = theme,
                                            textSizeSp = textSize,
                                            onTextSizeChange = vm::changeTextSize,
                                            onTextChange = { vm.onTextChange(path, it) },
                                            onView = { view -> if (view != null) codeViews[path] = view else codeViews.remove(path) },
                                            modifier = Modifier.fillMaxSize(),
                                        )
                                        // The file's tools: Format (Python), and × to close its tab
                                        // (the tab row has no room for one)
                                        PageTools {
                                            if (vm.isPython(path)) {
                                                ToolButton(Icons.Outlined.AutoFixHigh, R.string.action_format, vm::format)
                                            }
                                            ToolButton(Icons.Outlined.Close, R.string.action_close_file, { vm.close(path) })
                                        }
                                    }
                                }
                            }
                        } else {
                            ResultPage(
                                kind = shown,
                                real = when (shown) {
                                    ResultKind.Console -> true
                                    ResultKind.Canvas -> canvas != null
                                    ResultKind.Web -> serverUrl != null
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
                                        onClear = vm::clearConsole,
                                        onGoToLine = { line -> vm.goToLine(line); showCode() },
                                        modifier = Modifier.fillMaxSize(),
                                    )
                                },
                                canvas = { if (canvas != null) CanvasPanel(vm.runner, canvas, vm::closeCanvas, Modifier.fillMaxSize()) },
                                web = { if (serverUrl != null) WebPanel(serverUrl, Modifier.fillMaxSize()) },
                            )
                        }
                    }
                    // The arrow keys where a floating button would sit (landscape is for reading)
                    if (target != null && isPortrait()) {
                        ArrowPad(target, theme, Modifier.align(Alignment.BottomEnd).padding(Spacing.s))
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
) {
    when {
        kind == ResultKind.Console -> console()
        !real -> MockPanel(kind, Modifier.fillMaxSize())
        kind == ResultKind.Canvas -> canvas()
        kind == ResultKind.Web -> web()
    }
}

/** Debug builds: ⋮ with "Preview result windows" (made-up ones, to look at the layout). */
@Composable
private fun PreviewMenu(on: Boolean, onToggle: () -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { open = true }) {
            Icon(Icons.Rounded.MoreVert, contentDescription = stringResource(R.string.action_more))
        }
        // Not focusable: opening it must not take the keyboard away
        DropdownMenu(expanded = open, onDismissRequest = { open = false }, properties = PopupProperties(focusable = false)) {
            DropdownMenuItem(
                // A developer's tool: not translated
                text = { Text(if (on) "Hide previews" else "Preview result windows") },
                onClick = { open = false; onToggle() },
            )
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
