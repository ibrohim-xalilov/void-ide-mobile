package uz.alien.voidide.tutorials

import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.MenuBook
import androidx.compose.material.icons.outlined.School
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import uz.alien.voidide.R
import uz.alien.voidide.ui.components.EmptyState
import uz.alien.voidide.ui.components.VoidScaffold

/** Learn tab. Placeholder: tutorials by platform and the Python basics cards come with content. */
@Composable
fun LearnScreen(@Suppress("UNUSED_PARAMETER") onOpenTutorial: (String) -> Unit) {
    VoidScaffold(title = stringResource(R.string.tab_learn)) { padding ->
        EmptyState(
            icon = Icons.Outlined.School,
            title = stringResource(R.string.learn_empty_title),
            message = stringResource(R.string.learn_empty_message),
            modifier = Modifier.padding(padding),
        )
    }
}

/** One tutorial, full screen. Placeholder until the content format is settled. */
@Composable
fun TutorialScreen(tutorialId: String, onBack: () -> Unit) {
    VoidScaffold(title = tutorialId, onBack = onBack) { padding ->
        EmptyState(
            icon = Icons.AutoMirrored.Outlined.MenuBook,
            title = tutorialId,
            message = stringResource(R.string.learn_empty_message),
            modifier = Modifier.padding(padding),
        )
    }
}
