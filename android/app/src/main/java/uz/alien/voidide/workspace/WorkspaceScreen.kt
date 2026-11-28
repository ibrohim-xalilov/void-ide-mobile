package uz.alien.voidide.workspace

import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import uz.alien.voidide.R
import uz.alien.voidide.ui.components.BrandButton
import uz.alien.voidide.ui.components.EmptyState
import uz.alien.voidide.ui.components.VoidScaffold

/**
 * The workspace of one project, full screen (no bottom bar). Placeholder: the editor, console
 * and run panels come with the editor and runner modules.
 */
@Composable
fun WorkspaceScreen(projectId: String, onBack: () -> Unit) {
    VoidScaffold(title = projectId, onBack = onBack) { padding ->
        EmptyState(
            icon = Icons.Outlined.Code,
            title = stringResource(R.string.workspace_placeholder_title),
            message = stringResource(R.string.workspace_placeholder_message),
            modifier = Modifier.padding(padding),
            action = { BrandButton(stringResource(R.string.action_run), onClick = {}, icon = Icons.Rounded.PlayArrow, enabled = false) },
        )
    }
}
