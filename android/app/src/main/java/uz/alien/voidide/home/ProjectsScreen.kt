package uz.alien.voidide.home

import android.text.format.DateUtils
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import uz.alien.voidide.R
import uz.alien.voidide.content.ContentRepository
import uz.alien.voidide.content.ProjectTemplate
import uz.alien.voidide.projects.ProjectStore
import uz.alien.voidide.ui.appViewModel
import uz.alien.voidide.ui.components.ConfirmDialog
import uz.alien.voidide.ui.components.EmptyState
import uz.alien.voidide.ui.components.NameDialog
import uz.alien.voidide.ui.components.VoidScaffold
import uz.alien.voidide.ui.theme.Spacing

/**
 * The learner's projects, the last opened first, and the kinds of project to start from (the
 * content's templates). Files are read and written off the main thread.
 */
class ProjectsViewModel(private val store: ProjectStore, private val content: ContentRepository) : ViewModel() {

    private val _projects = MutableStateFlow<List<ProjectStore.Project>?>(null)
    /** null until the first read. */
    val projects: StateFlow<List<ProjectStore.Project>?> = _projects.asStateFlow()

    private val _templates = MutableStateFlow<List<ProjectTemplate>>(emptyList())
    val templates: StateFlow<List<ProjectTemplate>> = _templates.asStateFlow()

    init {
        viewModelScope.launch { _templates.value = withContext(Dispatchers.IO) { content.templates() } }
    }

    fun refresh() {
        viewModelScope.launch { _projects.value = withContext(Dispatchers.IO) { store.list() } }
    }

    /**
     * A new project named [name] with [template]'s files and the start dialog's [answers] in
     * them; [created] gets its id once it is on disk.
     */
    fun create(template: ProjectTemplate, name: String, answers: Map<String, String>, created: (String) -> Unit) {
        viewModelScope.launch {
            val project = withContext(Dispatchers.IO) {
                val files = ProjectTemplate.answered(content.files(template), template.asks, answers)
                store.create(name, files, fallbackName = template.defaultName)
            }
            created(project.id)
        }
    }

    fun rename(project: ProjectStore.Project, name: String) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) { store.rename(project, name) }
            refresh()
        }
    }

    fun delete(project: ProjectStore.Project) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) { store.delete(project) }
            refresh()
        }
    }
}

/**
 * Projects tab (start screen): the projects (each with Rename and Delete), and + opening into
 * the kinds of project; one picked asks its start questions, then the workspace opens.
 */
@Composable
fun ProjectsScreen(onOpenProject: (String) -> Unit) {
    val vm = appViewModel { ProjectsViewModel(it.projects, it.content()) }
    val projects by vm.projects.collectAsStateWithLifecycle()
    val templates by vm.templates.collectAsStateWithLifecycle()
    // Back from a workspace: its project was opened (and maybe renamed) just now
    LifecycleResumeEffect(vm) {
        vm.refresh()
        onPauseOrDispose {}
    }
    var menuOpen by remember { mutableStateOf(false) }
    var starting by remember { mutableStateOf<ProjectTemplate?>(null) }
    var renaming by remember { mutableStateOf<ProjectStore.Project?>(null) }
    var deleting by remember { mutableStateOf<ProjectStore.Project?>(null) }

    val list = projects
    VoidScaffold(
        title = stringResource(R.string.tab_projects),
        floatingActionButton = {
            NewProjectFab(
                open = menuOpen,
                templates = templates,
                onToggle = { menuOpen = !menuOpen },
                onPick = { template -> menuOpen = false; starting = template },
            )
        },
    ) { padding ->
        Box(Modifier.padding(padding).fillMaxSize()) {
            when {
                list == null -> Unit
                list.isEmpty() -> EmptyState(
                    icon = Icons.Outlined.FolderOpen,
                    title = stringResource(R.string.projects_empty_title),
                    message = stringResource(R.string.projects_empty_message),
                )
                else -> LazyColumn(
                    Modifier.fillMaxSize(),
                    // Room at the bottom: the last project is not under the + button
                    contentPadding = PaddingValues(start = Spacing.l, end = Spacing.l, top = Spacing.s, bottom = 88.dp),
                    verticalArrangement = Arrangement.spacedBy(Spacing.s),
                ) {
                    items(list, key = { it.id }) { project ->
                        ProjectRow(
                            project,
                            onOpen = { onOpenProject(project.id) },
                            onRename = { renaming = project },
                            onDelete = { deleting = project },
                        )
                    }
                }
            }
            NewProjectScrim(open = menuOpen, onClose = { menuOpen = false })
        }
    }

    starting?.let { template ->
        NewProjectDialog(
            template = template,
            onCreate = { name, answers -> starting = null; vm.create(template, name, answers, onOpenProject) },
            onDismiss = { starting = null },
        )
    }
    renaming?.let { project ->
        NameDialog(
            title = stringResource(R.string.action_rename),
            initial = project.name,
            confirm = stringResource(R.string.action_rename),
            onConfirm = { name -> renaming = null; vm.rename(project, name) },
            onDismiss = { renaming = null },
        )
    }
    deleting?.let { project ->
        ConfirmDialog(
            title = stringResource(R.string.project_delete_title, project.name),
            message = stringResource(R.string.project_delete_message),
            confirm = stringResource(R.string.action_delete),
            onConfirm = { deleting = null; vm.delete(project) },
            onDismiss = { deleting = null },
        )
    }
}

/** One project: its name and when it was last opened (in the phone's words); ⋮ Rename, Delete. */
@Composable
private fun ProjectRow(project: ProjectStore.Project, onOpen: () -> Unit, onRename: () -> Unit, onDelete: () -> Unit) {
    var menu by remember { mutableStateOf(false) }
    val now = System.currentTimeMillis()
    // Under a minute the phone's words would be "0 minutes ago"
    val opened = if (now - project.openedAt < DateUtils.MINUTE_IN_MILLIS) stringResource(R.string.projects_opened_now)
    else stringResource(R.string.projects_opened, DateUtils.getRelativeTimeSpanString(project.openedAt, now, DateUtils.MINUTE_IN_MILLIS))
    // onClick on the Surface itself: the press shows in its rounded shape, not a rectangle
    Surface(
        onClick = onOpen,
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(Modifier.padding(start = Spacing.l, top = Spacing.m, bottom = Spacing.m, end = Spacing.xs), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(project.name, style = MaterialTheme.typography.titleMedium, maxLines = 1)
                Text(opened, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Box {
                IconButton(onClick = { menu = true }) {
                    Icon(Icons.Rounded.MoreVert, contentDescription = stringResource(R.string.action_more))
                }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    DropdownMenuItem(text = { Text(stringResource(R.string.action_rename)) }, onClick = { menu = false; onRename() })
                    DropdownMenuItem(text = { Text(stringResource(R.string.action_delete)) }, onClick = { menu = false; onDelete() })
                }
            }
        }
    }
}
