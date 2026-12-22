package uz.alien.voidide.tutorials

import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicText
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.MenuBook
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.School
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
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
import uz.alien.voidide.content.Lesson
import uz.alien.voidide.content.LessonText
import uz.alien.voidide.projects.ProjectStore
import uz.alien.voidide.ui.appViewModel
import uz.alien.voidide.ui.components.EmptyState
import uz.alien.voidide.ui.components.VoidScaffold
import uz.alien.voidide.ui.theme.Spacing

class LessonsViewModel(private val content: ContentRepository) : ViewModel() {
    private val _lessons = MutableStateFlow<List<Lesson>?>(null)
    /** null until read. */
    val lessons: StateFlow<List<Lesson>?> = _lessons.asStateFlow()

    init {
        viewModelScope.launch { _lessons.value = withContext(Dispatchers.IO) { content.lessons() } }
    }
}

/** Learn tab: the lessons in their order, each a card; one tapped opens to read. */
@Composable
fun LearnScreen(onOpenTutorial: (String) -> Unit) {
    val vm = appViewModel { LessonsViewModel(it.content()) }
    val lessons by vm.lessons.collectAsStateWithLifecycle()
    VoidScaffold(title = stringResource(R.string.tab_learn)) { padding ->
        val list = lessons
        Box(Modifier.padding(padding).fillMaxSize()) {
            when {
                list == null -> Unit
                list.isEmpty() -> EmptyState(
                    icon = Icons.Outlined.School,
                    title = stringResource(R.string.learn_empty_title),
                    message = stringResource(R.string.learn_empty_message),
                )
                else -> LazyColumn(
                    Modifier.fillMaxSize(),
                    // Room at the bottom: the last lesson is not under the tab bar's shadow
                    contentPadding = PaddingValues(start = Spacing.l, end = Spacing.l, top = Spacing.s, bottom = 88.dp),
                    verticalArrangement = Arrangement.spacedBy(Spacing.s),
                ) {
                    itemsIndexed(list, key = { _, it -> it.id }) { index, lesson ->
                        LessonRow(index + 1, lesson, onOpen = { onOpenTutorial(lesson.id) })
                    }
                }
            }
        }
    }
}

/** One lesson: its number and picture, title and what it teaches. */
@Composable
private fun LessonRow(number: Int, lesson: Lesson, onOpen: () -> Unit) {
    Surface(
        onClick = onOpen,
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(Modifier.padding(Spacing.m), verticalAlignment = Alignment.CenterVertically) {
            Surface(shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.surfaceContainerHighest, modifier = Modifier.size(52.dp)) {
                Box(contentAlignment = Alignment.Center) {
                    if (lesson.emoji.isNotEmpty()) BasicText(lesson.emoji, style = TextStyle(fontSize = 28.sp))
                    else Icon(Icons.AutoMirrored.Outlined.MenuBook, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                }
            }
            Column(Modifier.weight(1f).padding(start = Spacing.m)) {
                Text(
                    stringResource(R.string.learn_lesson_number, number),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                )
                Text(lesson.title, style = MaterialTheme.typography.titleMedium)
                if (lesson.about.isNotEmpty()) {
                    Text(lesson.about, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

/**
 * One lesson to read. A step's "run" button opens the program so far in the editor, as a
 * sample opens: a draft, the learner's own project once they change it.
 */
class LessonViewModel(
    private val store: ProjectStore,
    private val content: ContentRepository,
    private val lessonId: String,
) : ViewModel() {

    /** The lesson and its text, or null until read (or when there is no such lesson). */
    data class Shown(val lesson: Lesson, val blocks: List<LessonText.Block>)

    private val _shown = MutableStateFlow<Shown?>(null)
    val shown: StateFlow<Shown?> = _shown.asStateFlow()
    private var opening = false

    init {
        viewModelScope.launch {
            _shown.value = withContext(Dispatchers.IO) {
                content.lessons().firstOrNull { it.id == lessonId }?.let { lesson ->
                    Shown(lesson, LessonText.parse(content.lessonFile(lesson, ContentRepository.LESSON_TEXT)))
                }
            }
        }
    }

    /** Opens program [file] of the lesson as a draft named [name]; [opened] gets its id. */
    fun run(file: String, name: String, opened: (String) -> Unit) {
        val lesson = _shown.value?.lesson ?: return
        if (opening) return
        opening = true
        viewModelScope.launch {
            try {
                val project = withContext(Dispatchers.IO) {
                    store.openSample("learn/${lesson.id}/$file", name, mapOf(ProjectStore.MAIN to content.lessonFile(lesson, file)))
                }
                opened(project.id)
            } finally {
                opening = false
            }
        }
    }
}

/** One lesson, full screen: its text, code and run buttons. */
@Composable
fun TutorialScreen(tutorialId: String, onBack: () -> Unit, onOpenProject: (String) -> Unit) {
    val vm = appViewModel { LessonViewModel(it.projects, it.content(), tutorialId) }
    val shown by vm.shown.collectAsStateWithLifecycle()
    VoidScaffold(title = shown?.lesson?.title.orEmpty(), onBack = onBack) { padding ->
        val s = shown ?: return@VoidScaffold
        LazyColumn(
            Modifier.padding(padding).fillMaxSize(),
            contentPadding = PaddingValues(start = Spacing.l, end = Spacing.l, top = Spacing.s, bottom = 48.dp),
            verticalArrangement = Arrangement.spacedBy(Spacing.s),
        ) {
            items(s.blocks) { block ->
                when (block) {
                    is LessonText.Block.Heading -> Text(
                        rich(block.text),
                        style = if (block.level == 1) MaterialTheme.typography.headlineSmall else MaterialTheme.typography.titleLarge,
                        modifier = Modifier.padding(top = if (block.level == 1) 0.dp else Spacing.l),
                    )
                    is LessonText.Block.Paragraph -> Text(rich(block.text), style = MaterialTheme.typography.bodyLarge)
                    is LessonText.Block.Item -> Row {
                        Text(block.marker, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(start = Spacing.xs, end = Spacing.s))
                        Text(rich(block.text), style = MaterialTheme.typography.bodyLarge)
                    }
                    is LessonText.Block.Note -> Surface(
                        shape = MaterialTheme.shapes.medium,
                        color = MaterialTheme.colorScheme.secondaryContainer,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(rich(block.text), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(Spacing.m))
                    }
                    is LessonText.Block.Code -> Surface(
                        shape = MaterialTheme.shapes.medium,
                        color = MaterialTheme.colorScheme.surfaceContainerHighest,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            block.code,
                            style = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace, fontSize = 13.sp),
                            softWrap = false,
                            modifier = Modifier.horizontalScroll(rememberScrollState()).padding(Spacing.m),
                        )
                    }
                    is LessonText.Block.Run -> {
                        val name = stringResource(R.string.learn_program_name, s.lesson.title, block.file.removeSuffix(".py"))
                        FilledTonalButton(onClick = { vm.run(block.file, name, onOpenProject) }) {
                            Icon(Icons.Outlined.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                            Text(stringResource(R.string.learn_run), modifier = Modifier.padding(start = Spacing.s))
                        }
                    }
                }
            }
        }
    }
}

/** `code` in a monospace font on a tint, **bold** bold. */
@Composable
private fun rich(text: String): AnnotatedString {
    val codeBackground = MaterialTheme.colorScheme.surfaceContainerHighest
    val codeColor = MaterialTheme.colorScheme.primary
    return buildAnnotatedString {
        for (part in LessonText.inline(text)) {
            when {
                part.code -> withStyle(SpanStyle(fontFamily = FontFamily.Monospace, background = codeBackground, color = codeColor)) { append(part.text) }
                part.bold -> withStyle(SpanStyle(fontWeight = FontWeight.SemiBold)) { append(part.text) }
                else -> withStyle(SpanStyle(color = Color.Unspecified)) { append(part.text) }
            }
        }
    }
}
