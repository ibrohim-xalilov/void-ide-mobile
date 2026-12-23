package uz.alien.voidide.workspace

import android.content.Context
import android.os.Build
import android.view.ViewGroup
import android.view.WindowManager
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Fullscreen
import androidx.compose.material.icons.outlined.FullscreenExit
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import org.json.JSONObject
import uz.alien.voidide.R
import uz.alien.voidide.runner.NanogameView
import uz.alien.voidide.runner.GameHost
import uz.alien.voidide.runner.PythonRunner
import uz.alien.voidide.ui.theme.Spacing
import java.io.File

/*
 * nanogame's window in the workspace (the canvas tab): the game, the pult under it when the
 * program reads keys, and Full screen (remembered: the next game opens on the full screen too,
 * so its size does not change while it plays).
 */

private const val PREFS = "nanogame"
private const val KEY_FULLSCREEN = "fullscreen"

@Composable
internal fun GamePanel(runner: PythonRunner, size: PythonRunner.CanvasSize, onClose: () -> Unit, modifier: Modifier) {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences(PREFS, Context.MODE_PRIVATE) }
    var fullscreen by remember { mutableStateOf(prefs.getBoolean(KEY_FULLSCREEN, false)) }
    fun setFullscreen(on: Boolean) {
        fullscreen = on
        prefs.edit().putBoolean(KEY_FULLSCREEN, on).apply()
    }

    // Sounds, vibration and tilt for this run: they go on while the window changes
    val host = remember(size) {
        GameHost(context.applicationContext, size.dir?.let(::File), size.tilt, runner::sendGameInput)
    }
    DisposableEffect(host) {
        runner.attachGame(host)
        host.start()
        onDispose {
            runner.detachGame(host)
            host.release()
        }
    }

    Box(modifier) {
        if (fullscreen) {
            Column(Modifier.align(Alignment.Center), horizontalAlignment = Alignment.CenterHorizontally) {
                Icon(Icons.Outlined.Fullscreen, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(stringResource(R.string.game_fullscreen_note), color = MaterialTheme.colorScheme.onSurfaceVariant)
                TextButton(onClick = { setFullscreen(false) }) { Text(stringResource(R.string.action_exit_fullscreen)) }
            }
        } else {
            GameSurface(runner, size, Modifier.fillMaxSize())
        }
        PageTools {
            ToolButton(Icons.Outlined.Fullscreen, R.string.action_fullscreen, { setFullscreen(true) })
            ToolButton(Icons.Outlined.Close, R.string.action_close, onClose)
        }
    }
    if (fullscreen) FullscreenGame(runner, size, onExit = { setFullscreen(false) })
}

/** The game and, when the program reads keys, the pult under it. A new view for each run. */
@Composable
private fun GameSurface(runner: PythonRunner, size: PythonRunner.CanvasSize, modifier: Modifier) {
    Column(modifier) {
        key(size) {
            AndroidView(
                factory = { context -> NanogameView(context, size.dir?.let(::File), runner::sendGameInput).also(runner::attachCanvas) },
                onRelease = runner::detachCanvas,
                modifier = Modifier.weight(1f).fillMaxWidth().clipToBounds(),
            )
        }
        if (size.keys) Pult(send = runner::sendGameInput)
    }
}

/** The game alone on the screen, the system bars hidden (a swipe from an edge shows them). Back leaves it. */
@Composable
private fun FullscreenGame(runner: PythonRunner, size: PythonRunner.CanvasSize, onExit: () -> Unit) {
    Dialog(
        onDismissRequest = onExit,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        val window = (LocalView.current.parent as? DialogWindowProvider)?.window
        DisposableEffect(window) {
            window?.let { w ->
                w.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
                w.setDimAmount(0f)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    w.attributes = w.attributes.apply {
                        layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
                    }
                }
                WindowCompat.getInsetsController(w, w.decorView).apply {
                    hide(WindowInsetsCompat.Type.systemBars())
                    systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                }
            }
            onDispose {}
        }
        Box(Modifier.fillMaxSize().background(Color.Black)) {
            GameSurface(runner, size, Modifier.fillMaxSize())
            PageTools {
                ToolButton(Icons.Outlined.FullscreenExit, R.string.action_exit_fullscreen, onExit)
            }
        }
    }
}

// ------------------------------------------------------------------ the pult

private val PULT_HEIGHT = 150.dp
private val ARROW = 44.dp
private val BUTTON = 60.dp

/**
 * ◀ ▲ ▶ ▼ and A, B: keys.left … keys.b while held. Each key is its own pointer, so ◀ and A
 * can be held together (run and jump).
 */
@Composable
private fun Pult(send: (String) -> Unit) {
    Row(
        Modifier.fillMaxWidth().height(PULT_HEIGHT).padding(horizontal = Spacing.l),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(ARROW * 3)) {
            val arrow = RoundedCornerShape(10.dp)
            PultKey("up", R.string.game_key_up, send, ARROW, arrow, Modifier.align(Alignment.TopCenter), icon = Icons.Rounded.KeyboardArrowUp)
            PultKey("left", R.string.game_key_left, send, ARROW, arrow, Modifier.align(Alignment.CenterStart), icon = Icons.Rounded.KeyboardArrowLeft)
            PultKey("right", R.string.game_key_right, send, ARROW, arrow, Modifier.align(Alignment.CenterEnd), icon = Icons.Rounded.KeyboardArrowRight)
            PultKey("down", R.string.game_key_down, send, ARROW, arrow, Modifier.align(Alignment.BottomCenter), icon = Icons.Rounded.KeyboardArrowDown)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
            PultKey("b", R.string.game_key_b, send, BUTTON, CircleShape, Modifier.padding(top = 30.dp))
            PultKey("a", R.string.game_key_a, send, BUTTON, CircleShape, Modifier.padding(bottom = 30.dp))
        }
    }
}

@Composable
private fun PultKey(
    name: String,
    @StringRes label: Int,
    send: (String) -> Unit,
    size: Dp,
    shape: Shape,
    modifier: Modifier,
    icon: ImageVector? = null,
) {
    var down by remember { mutableStateOf(false) }
    fun press(on: Boolean) {
        down = on
        send(JSONObject().put("t", "key").put("k", name).put("v", on).toString())
    }
    // Leaving while held (the window closes): let the key go
    DisposableEffect(Unit) { onDispose { if (down) press(false) } }
    val description = stringResource(label)
    val colors = MaterialTheme.colorScheme
    Box(
        modifier
            .size(size)
            .clip(shape)
            .background(if (down) colors.primary else colors.surfaceContainerHighest)
            .semantics { contentDescription = description }
            .pointerInput(name) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    press(true)
                    waitForUpOrCancellation()
                    press(false)
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        val tint = if (down) colors.onPrimary else colors.onSurfaceVariant
        if (icon != null) Icon(icon, contentDescription = null, tint = tint)
        else Text(description, color = tint, fontWeight = FontWeight.Bold, fontSize = 18.sp)
    }
}
