package uz.alien.voidide.workspace

import android.content.Context
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoFixHigh
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import uz.alien.voidide.R
import uz.alien.voidide.editor.assist.EditSession
import uz.alien.voidide.editor.theme.EditorTheme
import uz.alien.voidide.pytools.ToolUnavailable
import uz.alien.voidide.pytools.TyClient
import uz.alien.voidide.ui.appViewModel
import uz.alien.voidide.ui.components.VoidScaffold
import uz.alien.voidide.ui.theme.VoidTheme

/** The workspace of one project, full screen (no tab bar), with its view model. */
@Composable
fun WorkspaceRouteScreen(projectId: String, onBack: () -> Unit) {
    val vm = appViewModel { WorkspaceViewModel(it.settings, it.tyClient(it.scratchDir), it.formatter) }
    val textSize by vm.textSize.collectAsStateWithLifecycle()
    val revision by vm.revision.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    val context = LocalContext.current
    LaunchedEffect(vm) {
        vm.messages.collect { snackbar.showSnackbar(context.messageText(it), withDismissAction = true) }
    }
    WorkspaceScreen(
        title = projectId,
        session = vm.session,
        ty = vm.ty,
        revision = revision,
        textSizeSp = textSize,
        onTextSizeChange = vm::changeTextSize,
        onFormat = vm::format,
        onBack = onBack,
        snackbar = snackbar,
    )
}

/** The editor under a top bar: Format (ruff), and Run, which waits for the runner module. */
@Composable
fun WorkspaceScreen(
    title: String,
    session: EditSession,
    ty: TyClient,
    revision: Int,
    textSizeSp: Float,
    onTextSizeChange: (Float) -> Unit,
    onFormat: () -> Unit,
    onBack: () -> Unit,
    snackbar: SnackbarHostState,
) {
    // The editor's own palette, its day or night variant with the app
    val dark = VoidTheme.colors.isDark
    val theme = remember(dark) { EditorTheme.resolve(EditorTheme.DEFAULT, systemDark = dark) }

    VoidScaffold(
        title = title,
        onBack = onBack,
        actions = {
            IconButton(onClick = onFormat) {
                Icon(Icons.Outlined.AutoFixHigh, contentDescription = stringResource(R.string.action_format))
            }
            IconButton(onClick = {}, enabled = false) {
                Icon(Icons.Rounded.PlayArrow, contentDescription = stringResource(R.string.action_run))
            }
        },
        // Over the keyboard when it is open, else it would hide behind it
        snackbarHost = { SnackbarHost(snackbar, Modifier.imePadding()) },
    ) { padding ->
        CodeEditor(
            session = session,
            ty = ty,
            revision = revision,
            theme = theme,
            textSizeSp = textSizeSp,
            onTextSizeChange = onTextSizeChange,
            modifier = Modifier
                .padding(padding)
                .consumeWindowInsets(padding)
                .imePadding()
                .fillMaxSize(),
        )
    }
}

/** The message in the user's language. */
private fun Context.messageText(message: WorkspaceMessage): String = when (message) {
    is WorkspaceMessage.FormatFailed ->
        if (message.line != null) getString(R.string.format_failed_line, message.line, message.message)
        else getString(R.string.format_failed, message.message)
    is WorkspaceMessage.FormatUnavailable -> getString(R.string.format_failed, getString(message.reason.text))
}

/** Why a tool cannot be used, in words (the same for ty and ruff). */
private val ToolUnavailable.text: Int
    get() = when (this) {
        ToolUnavailable.UnsupportedAbi -> R.string.tool_unsupported_device
        ToolUnavailable.NotInstalled -> R.string.tool_not_installed
        ToolUnavailable.NotStarted, ToolUnavailable.Stopped -> R.string.tool_not_started
        ToolUnavailable.TimedOut -> R.string.tool_timed_out
    }
