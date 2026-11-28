package uz.alien.voidide.workspace

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.CreateNewFolder
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.InsertDriveFile
import androidx.compose.material.icons.outlined.NoteAdd
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import uz.alien.voidide.R
import uz.alien.voidide.projects.ProjectStore
import uz.alien.voidide.ui.components.ConfirmDialog
import uz.alien.voidide.ui.components.NameDialog
import uz.alien.voidide.ui.theme.Spacing
import uz.alien.voidide.ui.theme.VoidMono

/**
 * The workspace's drawer (☰): the project's name with the way back to all projects, New file
 * and New folder, and the whole file tree. A tap opens a file as a tab; a long press offers
 * Rename and Delete (and, on a folder, a new file in it). Files that are not text (a database)
 * show but do not open.
 */
@Composable
fun FilesDrawer(
    projectName: String,
    tree: List<ProjectStore.Node>,
    current: String?,
    onOpen: (String) -> Unit,
    onNewFile: (String) -> Unit,
    onNewFolder: (String) -> Unit,
    onRename: (String, String) -> Unit,
    onDelete: (String) -> Unit,
    onAllProjects: () -> Unit,
) {
    var creatingFileIn by remember { mutableStateOf<String?>(null) }   // "" = the project's root
    var creatingFolder by remember { mutableStateOf(false) }
    var renaming by remember { mutableStateOf<ProjectStore.Node?>(null) }
    var deleting by remember { mutableStateOf<ProjectStore.Node?>(null) }

    Column(Modifier.fillMaxWidth()) {
        TextButton(onClick = onAllProjects, modifier = Modifier.padding(start = Spacing.s, top = Spacing.s)) {
            Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = null, modifier = Modifier.size(18.dp))
            Text(stringResource(R.string.files_all_projects), modifier = Modifier.padding(start = Spacing.s))
        }
        Row(Modifier.padding(start = Spacing.l, end = Spacing.s), verticalAlignment = Alignment.CenterVertically) {
            Text(projectName, style = MaterialTheme.typography.titleLarge, maxLines = 1, modifier = Modifier.weight(1f))
            IconButton(onClick = { creatingFileIn = "" }) {
                Icon(Icons.Outlined.NoteAdd, contentDescription = stringResource(R.string.files_new_file))
            }
            IconButton(onClick = { creatingFolder = true }) {
                Icon(Icons.Outlined.CreateNewFolder, contentDescription = stringResource(R.string.files_new_folder))
            }
        }
        HorizontalDivider(Modifier.padding(vertical = Spacing.s))
        LazyColumn(contentPadding = PaddingValues(horizontal = Spacing.s, vertical = Spacing.xs)) {
            items(tree, key = { it.path }) { node ->
                TreeRow(
                    node = node,
                    selected = node.path == current,
                    onOpen = { onOpen(node.path) },
                    onNewFileHere = { creatingFileIn = node.path + "/" },
                    onRename = { renaming = node },
                    onDelete = { deleting = node },
                )
            }
        }
    }

    creatingFileIn?.let { folder ->
        NameDialog(
            title = stringResource(R.string.files_new_file),
            initial = folder,
            confirm = stringResource(R.string.action_create),
            hint = stringResource(R.string.files_path_hint),
            selectName = false,
            // A name without an extension is a Python file: "helpers" -> "helpers.py"
            onConfirm = { path ->
                creatingFileIn = null
                if (path.isNotBlank()) onNewFile(if ('.' in path.substringAfterLast('/')) path else "$path.py")
            },
            onDismiss = { creatingFileIn = null },
        )
    }
    if (creatingFolder) {
        NameDialog(
            title = stringResource(R.string.files_new_folder),
            initial = "",
            confirm = stringResource(R.string.action_create),
            onConfirm = { path -> creatingFolder = false; if (path.isNotBlank()) onNewFolder(path) },
            onDismiss = { creatingFolder = false },
        )
    }
    renaming?.let { node ->
        NameDialog(
            title = stringResource(R.string.action_rename),
            initial = node.name,
            confirm = stringResource(R.string.action_rename),
            onConfirm = { name -> renaming = null; if (name.isNotBlank() && name != node.name) onRename(node.path, name) },
            onDismiss = { renaming = null },
        )
    }
    deleting?.let { node ->
        ConfirmDialog(
            title = stringResource(R.string.file_delete_title, node.name),
            message = stringResource(if (node.isDir) R.string.folder_delete_message else R.string.file_delete_message),
            confirm = stringResource(R.string.action_delete),
            onConfirm = { deleting = null; onDelete(node.path) },
            onDismiss = { deleting = null },
        )
    }
}

/** One row of the tree, indented by its depth; the open file on a soft pill. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun TreeRow(
    node: ProjectStore.Node,
    selected: Boolean,
    onOpen: () -> Unit,
    onNewFileHere: () -> Unit,
    onRename: () -> Unit,
    onDelete: () -> Unit,
) {
    var menu by remember { mutableStateOf(false) }
    val scheme = MaterialTheme.colorScheme
    val opens = !node.isDir && node.isText
    Box {
        Row(
            Modifier
                .fillMaxWidth()
                .clip(MaterialTheme.shapes.medium)
                .background(if (selected) scheme.surfaceContainerHighest else Color.Transparent)
                .combinedClickable(onClick = { if (opens) onOpen() else if (node.isDir) Unit }, onLongClick = { menu = true })
                .padding(start = Spacing.m + INDENT * node.depth, end = Spacing.m, top = Spacing.s, bottom = Spacing.s),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Spacing.m),
        ) {
            val icon = when {
                node.isDir -> Icons.Outlined.Folder
                node.isText -> Icons.Outlined.Description
                else -> Icons.Outlined.InsertDriveFile
            }
            val tint = if (opens || node.isDir) scheme.onSurface else scheme.onSurfaceVariant
            Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(20.dp))
            Text(node.name, style = VoidMono, color = tint, maxLines = 1)
        }
        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
            if (node.isDir) {
                DropdownMenuItem(text = { Text(stringResource(R.string.files_new_file)) }, onClick = { menu = false; onNewFileHere() })
            }
            DropdownMenuItem(text = { Text(stringResource(R.string.action_rename)) }, onClick = { menu = false; onRename() })
            DropdownMenuItem(text = { Text(stringResource(R.string.action_delete)) }, onClick = { menu = false; onDelete() })
        }
    }
}

private val INDENT = 16.dp
