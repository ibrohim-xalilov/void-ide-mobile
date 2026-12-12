package uz.alien.voidide.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import uz.alien.voidide.R

/**
 * Asks for a name (a project's, a file's): [initial] filled in and selected up to its extension,
 * so typing replaces the name and keeps ".py" ([selectName] false: the cursor at its end, e.g.
 * after a folder's "app/"). [confirm] is the button's word.
 */
@Composable
fun NameDialog(
    title: String,
    initial: String,
    confirm: String,
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit,
    hint: String? = null,
    selectName: Boolean = true,
) {
    val nameEnd = initial.lastIndexOf('.').takeIf { it > 0 } ?: initial.length
    val selection = if (selectName) TextRange(0, nameEnd) else TextRange(initial.length)
    var value by remember { mutableStateOf(TextFieldValue(initial, selection)) }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    val done = { onConfirm(value.text.trim()) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            OutlinedTextField(
                value = value,
                onValueChange = { value = it },
                label = { Text(stringResource(R.string.field_name)) },
                placeholder = hint?.let { { Text(it) } },
                singleLine = true,
                keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { done() }),
                modifier = Modifier.focusRequester(focus),
            )
        },
        confirmButton = { TextButton(onClick = done) { Text(confirm) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) } },
    )
}

/** Asks before something that cannot be undone; [confirm] is the button's word (e.g. Delete). */
@Composable
fun ConfirmDialog(title: String, message: String, confirm: String, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { Text(message) },
        confirmButton = { TextButton(onClick = onConfirm) { Text(confirm) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) } },
    )
}

/**
 * A learner's program speaks: JavaScript's alert(), confirm() and prompt(), in the app's own
 * dialog (the system's says "The page at https://... says", in English). [title] is where it
 * comes from (the page's file). [input] is prompt()'s text to start from, or null when nothing
 * is asked; [cancellable] false for alert(), which has only OK. [onOk] gets what was typed.
 */
@Composable
fun PageDialog(
    title: String,
    message: String,
    input: String?,
    cancellable: Boolean,
    onOk: (String) -> Unit,
    onCancel: () -> Unit,
) {
    var value by remember { mutableStateOf(TextFieldValue(input.orEmpty(), TextRange(0, input.orEmpty().length))) }
    val focus = remember { FocusRequester() }
    if (input != null) LaunchedEffect(Unit) { focus.requestFocus() }
    val ok = { onOk(value.text) }
    AlertDialog(
        onDismissRequest = onCancel,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (message.isNotEmpty()) Text(message)
                if (input != null) OutlinedTextField(
                    value = value,
                    onValueChange = { value = it },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { ok() }),
                    modifier = Modifier.fillMaxWidth().focusRequester(focus),
                )
            }
        },
        confirmButton = { TextButton(onClick = ok) { Text(stringResource(R.string.action_ok)) } },
        dismissButton = if (cancellable) {
            { TextButton(onClick = onCancel) { Text(stringResource(R.string.action_cancel)) } }
        } else null,
    )
}
