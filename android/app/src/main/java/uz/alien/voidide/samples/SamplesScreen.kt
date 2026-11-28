package uz.alien.voidide.samples

import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Lightbulb
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import uz.alien.voidide.R
import uz.alien.voidide.ui.components.EmptyState
import uz.alien.voidide.ui.components.VoidScaffold

/** Samples tab. Placeholder: the gallery by platform comes with the content module. */
@Composable
fun SamplesScreen() {
    VoidScaffold(title = stringResource(R.string.tab_samples)) { padding ->
        EmptyState(
            icon = Icons.Outlined.Lightbulb,
            title = stringResource(R.string.samples_empty_title),
            message = stringResource(R.string.samples_empty_message),
            modifier = Modifier.padding(padding),
        )
    }
}
