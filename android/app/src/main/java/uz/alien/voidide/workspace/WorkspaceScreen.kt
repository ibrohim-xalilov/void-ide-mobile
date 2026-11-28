package uz.alien.voidide.workspace

import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import uz.alien.voidide.R
import uz.alien.voidide.editor.assist.EditSession
import uz.alien.voidide.editor.theme.EditorTheme
import uz.alien.voidide.ui.appViewModel
import uz.alien.voidide.ui.components.VoidScaffold
import uz.alien.voidide.ui.theme.VoidTheme

/** The workspace of one project, full screen (no tab bar), with its view model. */
@Composable
fun WorkspaceRouteScreen(projectId: String, onBack: () -> Unit) {
    val vm = appViewModel { WorkspaceViewModel(it.settings) }
    val textSize by vm.textSize.collectAsStateWithLifecycle()
    WorkspaceScreen(
        title = projectId,
        session = vm.session,
        textSizeSp = textSize,
        onTextSizeChange = vm::changeTextSize,
        onBack = onBack,
    )
}

/** The editor under a top bar; Run is shown but waits for the runner module. */
@Composable
fun WorkspaceScreen(
    title: String,
    session: EditSession,
    textSizeSp: Float,
    onTextSizeChange: (Float) -> Unit,
    onBack: () -> Unit,
) {
    // The editor's own palette, its day or night variant with the app
    val dark = VoidTheme.colors.isDark
    val theme = remember(dark) { EditorTheme.resolve(EditorTheme.DEFAULT, systemDark = dark) }

    VoidScaffold(
        title = title,
        onBack = onBack,
        actions = {
            IconButton(onClick = {}, enabled = false) {
                Icon(Icons.Rounded.PlayArrow, contentDescription = stringResource(R.string.action_run))
            }
        },
    ) { padding ->
        CodeEditor(
            session = session,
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
