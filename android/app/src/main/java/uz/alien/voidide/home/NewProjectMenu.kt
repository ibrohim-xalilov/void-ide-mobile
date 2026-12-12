package uz.alien.voidide.home

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Brush
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.Html
import androidx.compose.material.icons.outlined.Javascript
import androidx.compose.material.icons.outlined.Public
import androidx.compose.material.icons.outlined.SmartToy
import androidx.compose.material.icons.outlined.Terminal
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import uz.alien.voidide.R
import uz.alien.voidide.content.ProjectTemplate
import uz.alien.voidide.ui.theme.Spacing

/*
 * New project, from the + button: it opens into the kinds of project (the content's templates)
 * rising above it; one picked opens its start dialog (what it is, its name, what it needs).
 */

/** The scrim behind the open menu: dims the list; a tap anywhere closes the menu. */
@Composable
fun NewProjectScrim(open: Boolean, onClose: () -> Unit) {
    val alpha by animateFloatAsState(if (open) 0.6f else 0f, tween(200), label = "scrim")
    if (alpha > 0f) {
        Box(
            Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background.copy(alpha = alpha))
                .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onClose),
        )
    }
}

/**
 * The round + button with the kinds of project above it while [open]: each one pill with its
 * name and icon, rising one after another. The + turns into ×.
 */
@Composable
fun NewProjectFab(
    open: Boolean,
    templates: List<ProjectTemplate>,
    onToggle: () -> Unit,
    onPick: (ProjectTemplate) -> Unit,
) {
    BackHandler(enabled = open, onBack = onToggle)
    val turn by animateFloatAsState(if (open) 45f else 0f, tween(200), label = "plus")
    Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(Spacing.m)) {
        // From the top, so the nearest to the + comes first
        templates.forEachIndexed { i, template ->
            val delay = (templates.size - 1 - i) * 40
            AnimatedVisibility(
                visible = open,
                enter = fadeIn(tween(160, delayMillis = delay)) +
                    slideInVertically(tween(200, delayMillis = delay)) { it / 2 } +
                    scaleIn(tween(200, delayMillis = delay), initialScale = 0.8f),
                exit = fadeOut(tween(120)) + slideOutVertically(tween(150)) { it / 3 } + scaleOut(tween(150), targetScale = 0.9f),
            ) {
                // One pill: the name, then the icon (in line with the + below)
                Surface(
                    onClick = { onPick(template) },
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    contentColor = MaterialTheme.colorScheme.onSurface,
                    shadowElevation = 2.dp,
                ) {
                    Row(
                        Modifier.height(48.dp).padding(start = Spacing.l, end = Spacing.m),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(Spacing.m),
                    ) {
                        Text(template.title, style = MaterialTheme.typography.labelLarge)
                        Icon(templateIcon(template.icon), contentDescription = null, modifier = Modifier.size(22.dp))
                    }
                }
            }
        }
        FloatingActionButton(
            onClick = onToggle,
            shape = CircleShape,
            containerColor = MaterialTheme.colorScheme.primary,
            contentColor = MaterialTheme.colorScheme.onPrimary,
        ) {
            Icon(Icons.Outlined.Add, contentDescription = stringResource(R.string.projects_new), modifier = Modifier.rotate(turn))
        }
    }
}

/**
 * The start dialog of [template]: its words on what it is, the project's name (the kind's own
 * name, selected, to keep or type over) and what else it asks (e.g. a bot's token).
 * [onCreate] gets the name and the answers (key -> value).
 */
@Composable
fun NewProjectDialog(template: ProjectTemplate, onCreate: (String, Map<String, String>) -> Unit, onDismiss: () -> Unit) {
    var name by remember { mutableStateOf(TextFieldValue(template.defaultName, TextRange(0, template.defaultName.length))) }
    val answers = remember { mutableStateMapOf<String, String>() }
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(templateIcon(template.icon), contentDescription = null) },
        title = { Text(template.title) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(Spacing.m)) {
                Text(template.intro, style = MaterialTheme.typography.bodyMedium)
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text(stringResource(R.string.field_name)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                for (ask in template.asks) {
                    OutlinedTextField(
                        value = answers[ask.key].orEmpty(),
                        onValueChange = { answers[ask.key] = it },
                        label = { Text(ask.label) },
                        placeholder = { Text(ask.hint) },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(autoCorrectEnabled = false),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        },
        confirmButton = { TextButton(onClick = { onCreate(name.text.trim(), answers.toMap()) }) { Text(stringResource(R.string.action_create)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) } },
    )
}

/** The app's icon for a template's "icon" (the content names it, the app draws it). */
fun templateIcon(icon: String): ImageVector = when (icon) {
    "console" -> Icons.Outlined.Terminal
    "canvas" -> Icons.Outlined.Brush
    "bot" -> Icons.Outlined.SmartToy
    "web" -> Icons.Outlined.Public
    "javascript" -> Icons.Outlined.Javascript
    "page" -> Icons.Outlined.Html
    else -> Icons.Outlined.Code
}
