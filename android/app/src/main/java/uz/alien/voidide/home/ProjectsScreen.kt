package uz.alien.voidide.home

import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import uz.alien.voidide.R
import uz.alien.voidide.ui.components.EmptyState
import uz.alien.voidide.ui.components.VoidScaffold

/**
 * Projects tab (start screen). Placeholder: the project list, templates and ZIP import come with
 * the project store. "New project" opens a scratch workspace to exercise the navigation.
 */
@Composable
fun ProjectsScreen(onOpenProject: (String) -> Unit) {
    VoidScaffold(title = stringResource(R.string.tab_projects)) { padding ->
        EmptyState(
            icon = Icons.Outlined.FolderOpen,
            title = stringResource(R.string.projects_empty_title),
            message = stringResource(R.string.projects_empty_message),
            modifier = Modifier.padding(padding),
            action = {
                Button(onClick = { onOpenProject(SCRATCH_PROJECT) }) {
                    Icon(Icons.Outlined.Add, contentDescription = null)
                    Text(stringResource(R.string.projects_new))
                }
            },
        )
    }
}

private const val SCRATCH_PROJECT = "scratch"
