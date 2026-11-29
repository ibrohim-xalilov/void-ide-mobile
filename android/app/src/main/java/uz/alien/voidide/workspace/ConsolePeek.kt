package uz.alien.voidide.workspace

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import uz.alien.voidide.editor.core.PythonLexer
import uz.alien.voidide.editor.theme.EditorTheme
import uz.alien.voidide.runner.PythonRunner
import uz.alien.voidide.ui.theme.Spacing
import uz.alien.voidide.ui.theme.VoidMono

/**
 * A line of the console on the code while debugging, right by the line it came from: what a
 * step printed (for a moment, then it settles after that line), or input()'s prompt with the
 * answer's field ([input] given), so the learner answers without leaving the code. As small as
 * its words; the field grows with the answer. Enter sends it.
 */
@Composable
fun ConsolePeek(
    line: PythonRunner.Line?,
    theme: EditorTheme,
    modifier: Modifier = Modifier,
    /** After the line: how many more it printed, in words (empty: none). */
    suffix: String = "",
    input: TextFieldState? = null,
    inputFocus: FocusRequester? = null,
    onSend: () -> Unit = {},
) {
    Row(
        modifier
            .clip(CircleShape)
            .background(Color(theme.currentLine).copy(alpha = 0.95f))
            .padding(horizontal = Spacing.m, vertical = Spacing.s),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Spacing.s),
    ) {
        // The console's own mark: what follows is the program's
        Text("›", style = VoidMono, color = Color(theme.cursor))
        line?.let {
            val err = it.spans.lastOrNull()?.stream == PythonRunner.Stream.Err
            Text(it.text, style = VoidMono, color = Color(if (err) theme.error else theme.text), maxLines = 1,
                overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
        }
        if (input != null) {
            BasicTextField(
                state = input,
                lineLimits = TextFieldLineLimits.SingleLine,
                textStyle = VoidMono.copy(color = Color(theme.colorOf(PythonLexer.Kind.FunctionDef)), fontWeight = FontWeight.Bold),
                cursorBrush = SolidColor(Color(theme.cursor)),
                keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, imeAction = ImeAction.Send),
                onKeyboardAction = { onSend() },
                // As wide as the answer (a little room to start); the row grows with it, up to the width
                modifier = Modifier.weight(1f, fill = false).widthIn(min = 40.dp).width(IntrinsicSize.Min)
                    .then(if (inputFocus != null) Modifier.focusRequester(inputFocus) else Modifier),
            )
        }
        if (suffix.isNotEmpty()) Text(suffix, style = VoidMono, color = Color(theme.colorOf(PythonLexer.Kind.Comment)))
    }
}
