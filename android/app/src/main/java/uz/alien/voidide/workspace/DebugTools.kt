package uz.alien.voidide.workspace

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import uz.alien.voidide.editor.theme.EditorTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp
import uz.alien.voidide.R
import uz.alien.voidide.runner.PythonRunner.Step

/*
 * Debug: the program stops at the breakpoints (a tap on a line number sets one), and the code
 * shows the line it stopped at with the values of the variables after the lines that use them
 * (see CodeView.setDebugValues). The steps take the arrow keys' place while a Debug run is on.
 */

/**
 * The steps of a Debug run where the arrow keys are (the keyboard is down while debugging, so
 * they are free), each where its arrow points: down into a call, up out of it, left Continue,
 * right the next line. Usable while the program is stopped ([paused]).
 */
@Composable
fun DebugPad(paused: Boolean, theme: EditorTheme, onStep: (Step) -> Unit, modifier: Modifier = Modifier) {
    // In the editor's colours, as the arrow keys: it sits on the code
    val text = Color(theme.text)
    Box(modifier.size(ARROW_SHIFT * 2 + ARROW_KEY)) {
        for (key in PAD) {
            Box(
                Modifier
                    .align(Alignment.Center)
                    .offset(x = ARROW_SHIFT * key.dx, y = ARROW_SHIFT * key.dy)
                    .size(ARROW_KEY)
                    .clip(CircleShape)
                    .background(Color(theme.background).copy(alpha = 0.6f))
                    .border(1.dp, text.copy(alpha = 0.35f), CircleShape)
                    .clickable(enabled = paused) { onStep(key.step) },
                contentAlignment = Alignment.Center,
            ) {
                Icon(key.icon, contentDescription = stringResource(key.label),
                    tint = text.copy(alpha = if (paused) 0.9f else 0.3f), modifier = Modifier.size(18.dp))
            }
        }
    }
}

private class PadKey(val step: Step, val icon: ImageVector, val label: Int, val dx: Int, val dy: Int)

private val PAD = listOf(
    PadKey(Step.Over, DebugIcons.StepOver, R.string.debug_step_over, 1, 0),
    PadKey(Step.Into, DebugIcons.StepInto, R.string.debug_step_into, 0, 1),
    PadKey(Step.Continue, DebugIcons.Continue, R.string.debug_continue, -1, 0),
    PadKey(Step.Out, DebugIcons.StepOut, R.string.debug_step_out, 0, -1),
)

/** Our own icons for the steps (no matching ones in the Material set): a dot is "the line". */
object DebugIcons {
    private fun icon(name: String, block: ImageVector.Builder.() -> Unit) =
        ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f).apply(block).build()

    private fun ImageVector.Builder.line(d: androidx.compose.ui.graphics.vector.PathBuilder.() -> Unit) =
        path(stroke = SolidColor(Color.Black), strokeLineWidth = 2f, strokeLineCap = StrokeCap.Round,
            strokeLineJoin = StrokeJoin.Round, pathBuilder = d)

    /** The line a step ends on. */
    private fun ImageVector.Builder.dot() = path(fill = SolidColor(Color.Black)) {
        moveTo(12f, 16f)
        arcToRelative(2.5f, 2.5f, 0f, true, true, 0f, 5f)
        arcToRelative(2.5f, 2.5f, 0f, true, true, 0f, -5f)
        close()
    }

    /** A bar and a triangle: go on (to the next breakpoint). */
    val Continue = icon("Continue") {
        line { moveTo(6f, 5f); verticalLineTo(19f) }
        path(fill = SolidColor(Color.Black)) {
            moveTo(10f, 5.5f); lineTo(19f, 12f); lineTo(10f, 18.5f); close()
        }
    }

    /** An arc over the dot: the next line, calls run through. */
    val StepOver = icon("StepOver") {
        line { moveTo(4f, 12f); arcTo(8f, 8f, 0f, false, true, 20f, 12f) }
        line { moveTo(16.5f, 10f); lineTo(20f, 12.5f); lineTo(22f, 8.5f) }
        dot()
    }

    /** Down into the dot: into the function called. */
    val StepInto = icon("StepInto") {
        line { moveTo(12f, 3f); verticalLineTo(12f) }
        line { moveTo(8f, 8.5f); lineTo(12f, 12.5f); lineTo(16f, 8.5f) }
        dot()
    }

    /** Up from the dot: out of this function. */
    val StepOut = icon("StepOut") {
        line { moveTo(12f, 13f); verticalLineTo(3.5f) }
        line { moveTo(8f, 7f); lineTo(12f, 3f); lineTo(16f, 7f) }
        dot()
    }
}
