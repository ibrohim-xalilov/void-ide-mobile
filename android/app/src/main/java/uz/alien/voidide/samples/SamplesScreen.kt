package uz.alien.voidide.samples

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.BasicText
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Lightbulb
import androidx.compose.material.icons.outlined.SportsEsports
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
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
import uz.alien.voidide.content.SampleCollection
import uz.alien.voidide.projects.ProjectStore
import uz.alien.voidide.ui.appViewModel
import uz.alien.voidide.ui.components.EmptyState
import uz.alien.voidide.ui.components.VoidScaffold
import uz.alien.voidide.ui.theme.Spacing

/**
 * The samples (the content's finished programs), in their collections. Opening one opens its
 * draft ([ProjectStore.openSample]): no copy is made until the learner changes it.
 */
class SamplesViewModel(private val store: ProjectStore, private val content: ContentRepository) : ViewModel() {

    private val _collections = MutableStateFlow<List<SampleCollection>?>(null)
    /** null until read. */
    val collections: StateFlow<List<SampleCollection>?> = _collections.asStateFlow()

    private var opening = false

    init {
        viewModelScope.launch { _collections.value = withContext(Dispatchers.IO) { content.sampleCollections() } }
    }

    /** [sample]'s draft, as the sample is; [opened] gets its id. A second tap meanwhile is ignored. */
    fun open(collection: SampleCollection, sample: ProjectTemplate, opened: (String) -> Unit) {
        if (opening) return
        opening = true
        viewModelScope.launch {
            try {
                val project = withContext(Dispatchers.IO) {
                    store.openSample(collection.key(sample), sample.defaultName, content.files(sample))
                }
                opened(project.id)
            } finally {
                opening = false
            }
        }
    }
}

/** Samples tab: each collection under its title, its samples as cards; one tapped opens in the workspace. */
@Composable
fun SamplesScreen(onOpenProject: (String) -> Unit) {
    val vm = appViewModel { SamplesViewModel(it.projects, it.content()) }
    val collections by vm.collections.collectAsStateWithLifecycle()
    VoidScaffold(title = stringResource(R.string.tab_samples)) { padding ->
        val list = collections
        Box(Modifier.padding(padding).fillMaxSize()) {
            when {
                list == null -> Unit
                list.isEmpty() -> EmptyState(
                    icon = Icons.Outlined.Lightbulb,
                    title = stringResource(R.string.samples_empty_title),
                    message = stringResource(R.string.samples_empty_message),
                )
                else -> LazyColumn(
                    Modifier.fillMaxSize(),
                    // Room at the bottom: the last sample is not under the tab bar's shadow
                    contentPadding = PaddingValues(start = Spacing.l, end = Spacing.l, top = Spacing.s, bottom = 88.dp),
                    verticalArrangement = Arrangement.spacedBy(Spacing.s),
                ) {
                    for (collection in list) {
                        item(key = "c:" + collection.id) { CollectionHeader(collection) }
                        items(collection.samples, key = { collection.key(it) }) { sample ->
                            SampleRow(sample, onOpen = { vm.open(collection, sample, onOpenProject) })
                        }
                    }
                }
            }
        }
    }
}

/** A collection's title and what it is, over its samples. */
@Composable
private fun CollectionHeader(collection: SampleCollection) {
    Column(Modifier.fillMaxWidth().padding(start = Spacing.xs, top = Spacing.m, bottom = Spacing.xs)) {
        Text(collection.title, style = MaterialTheme.typography.titleLarge)
        if (collection.about.isNotEmpty()) {
            Text(collection.about, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** One sample: its picture, title and what it is. */
@Composable
private fun SampleRow(sample: ProjectTemplate, onOpen: () -> Unit) {
    // onClick on the Surface itself: the press shows in its rounded shape, not a rectangle
    Surface(
        onClick = onOpen,
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(Modifier.padding(horizontal = Spacing.m, vertical = Spacing.m), verticalAlignment = Alignment.CenterVertically) {
            Surface(shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.surfaceContainerHighest, modifier = Modifier.size(52.dp)) {
                Box(contentAlignment = Alignment.Center) {
                    if (sample.emoji.isNotEmpty()) {
                        BasicText(sample.emoji, style = TextStyle(fontSize = 28.sp))
                    } else {
                        Icon(Icons.Outlined.SportsEsports, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(26.dp))
                    }
                }
            }
            Column(Modifier.weight(1f).padding(start = Spacing.m)) {
                Text(sample.title, style = MaterialTheme.typography.titleMedium, maxLines = 1)
                if (sample.about.isNotEmpty()) {
                    Text(sample.about, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}
