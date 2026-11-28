package uz.alien.voidide.welcome

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.annotation.DrawableRes
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.pm.PackageInfoCompat
import androidx.core.content.edit
import androidx.core.net.toUri
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import uz.alien.voidide.R
import kotlin.random.Random

/**
 * Welcome screen, shown once per app version (fresh install and after every update) — the
 * same opening as in the author's other apps (4000 Words):
 *  - the cube's three faces turn in one after another, growing from 0.5 to full size, then it rises;
 *  - "Void IDE" and the tagline come up letter by letter;
 *  - the author line at the bottom opens with a "matrix decode" (tap: Telegram).
 * The background is the splash colour, so splash -> welcome is seamless; [play] turns true
 * when the splash has been removed.
 */
@Composable
fun WelcomeScreen(play: Boolean, onFinished: () -> Unit) {
    val context = LocalContext.current
    val brand = stringResource(R.string.welcome_brand)
    val tagline = stringResource(R.string.welcome_tagline)
    val footer = stringResource(R.string.welcome_footer)
    val state = remember(footer) { WelcomeAnimationState(footer) }
    val foreground = colorResource(R.color.welcome_foreground)

    val density = LocalDensity.current.density
    // The window's height (configuration-aware, unlike Resources.displayMetrics)
    val riseDistancePx = LocalWindowInfo.current.containerSize.height / 6f

    BackHandler(onBack = onFinished)
    // Starts only once the splash is gone, so the opening is not spent under it
    LaunchedEffect(state, play) {
        if (!play) return@LaunchedEffect
        state.play(riseDistancePx = riseDistancePx, textBasePx = TEXT_BASE_OFFSET_DP * density)
        onFinished()
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(colorResource(R.color.splash_background)),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .size(256.dp)
                .graphicsLayer { translationY = state.cubeY },
        ) {
            // Drawing order: top, left, right
            CubeFace(R.drawable.welcome_cube_top, state.top)
            CubeFace(R.drawable.welcome_cube_left, state.left)
            CubeFace(R.drawable.welcome_cube_right, state.right)
        }

        Column(
            modifier = Modifier.graphicsLayer { translationY = state.textsY },
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            CascadeRow(brand, state.brandProgress, foreground, fontSize = 28.sp, bold = true, slidePx = 24f, alpha = 1f)
            CascadeRow(
                tagline, state.taglineProgress, foreground, fontSize = 14.sp, bold = false, slidePx = 14f, alpha = 0.7f,
                modifier = Modifier.padding(top = 8.dp),
            )
        }

        Text(
            text = state.footerText,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(bottom = 48.dp)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                ) { openTelegram(context) }
                .padding(8.dp)
                .graphicsLayer { alpha = 0.6f },
            style = TextStyle(
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.Bold,
                fontSize = 16.sp,
                color = foreground,
            ),
        )
    }
}

@Composable
private fun CubeFace(@DrawableRes icon: Int, face: FaceState) {
    Image(
        painter = painterResource(icon),
        contentDescription = null,
        modifier = Modifier
            .fillMaxSize()
            .graphicsLayer {
                alpha = face.progress
                val scale = 0.5f + 0.5f * face.progress
                scaleX = scale
                scaleY = scale
                rotationZ = face.startRotation * (1f - face.progress)
            },
        contentScale = ContentScale.Fit,
    )
}

/** Every letter on its own, in turn 0 -> 1. */
@Composable
private fun CascadeRow(
    text: String,
    progress: () -> Float,
    color: Color,
    fontSize: TextUnit,
    bold: Boolean,
    slidePx: Float,
    alpha: Float,
    modifier: Modifier = Modifier,
) {
    val style = TextStyle(
        fontSize = fontSize,
        fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal,
        color = color,
    )
    Row(modifier.graphicsLayer { this.alpha = alpha }) {
        text.forEachIndexed { index, char ->
            Text(
                text = char.toString(),
                style = style,
                modifier = Modifier.graphicsLayer {
                    val local = (progress() * text.length - index).coerceIn(0f, 1f)
                    this.alpha = local
                    translationY = (1f - local) * slidePx
                },
            )
        }
    }
}

@Stable
private class FaceState(val startRotation: Float) {
    var progress by mutableFloatStateOf(0f)
}

@Stable
private class WelcomeAnimationState(private val footer: String) {
    val left = FaceState(startRotation = -20f)
    val top = FaceState(startRotation = 12f)
    val right = FaceState(startRotation = 20f)

    var cubeY by mutableFloatStateOf(0f)
    var textsY by mutableFloatStateOf(0f)

    private var brand by mutableFloatStateOf(0f)
    private var tagline by mutableFloatStateOf(0f)
    val brandProgress: () -> Float = { brand }
    val taglineProgress: () -> Float = { tagline }

    // Space reserved up front (monospace): the text does not jump while decoding
    var footerText by mutableStateOf(" ".repeat(footer.length))

    suspend fun play(riseDistancePx: Float, textBasePx: Float) {
        setOffset(0f, textBasePx)
        delay(500)
        coroutineScope {
            launch { materialize(left) }
            launch { delay(70); materialize(top) }
            launch { delay(140); materialize(right) }
        }
        delay(300)
        animate(450, FastOutSlowInEasing) { setOffset(-riseDistancePx * it, textBasePx) }
        delay(900)
        animate(600, LinearEasing) { brand = it }
        delay(400)
        animate(900, FastOutSlowInEasing) { tagline = it }
        delay(2200)
        scrambleFooter()
        delay(2700)
    }

    private fun setOffset(cube: Float, textBase: Float) {
        cubeY = cube
        textsY = cube + textBase
    }

    private suspend fun materialize(face: FaceState) = animate(400, FastOutSlowInEasing) { face.progress = it }

    private suspend fun scrambleFooter() {
        val frames = 14
        repeat(frames) { frame ->
            val reveal = footer.length * (frame + 1) / frames
            footerText = footer.mapIndexed { i, c ->
                when {
                    c == ' ' -> ' '
                    i < reveal -> c
                    else -> SCRAMBLE_CHARS[Random.nextInt(SCRAMBLE_CHARS.length)]
                }
            }.joinToString("")
            delay(45)
        }
        footerText = footer
    }

    private suspend fun animate(durationMs: Int, easing: Easing, onUpdate: (Float) -> Unit) {
        animate(0f, 1f, animationSpec = tween(durationMs, easing = easing)) { value, _ -> onUpdate(value) }
    }
}

/** Welcome once per app version: true the first time this version asks, then false. */
fun consumeWelcome(context: Context): Boolean {
    val version = PackageInfoCompat.getLongVersionCode(
        context.packageManager.getPackageInfo(context.packageName, 0),
    )
    val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    if (prefs.getLong(KEY_WELCOME_VERSION, -1L) == version) return false
    prefs.edit { putLong(KEY_WELCOME_VERSION, version) }
    return true
}

private fun openTelegram(context: Context) {
    try {
        context.startActivity(Intent(Intent.ACTION_VIEW, "https://t.me/$TELEGRAM_AUTHOR".toUri()))
    } catch (_: ActivityNotFoundException) {
    }
}

/** The texts sit 40dp under the cube's bottom edge (where it stops). */
private const val TEXT_BASE_OFFSET_DP = 108 + 40
private const val TELEGRAM_AUTHOR = "ibrohim_xalilov"
private const val SCRAMBLE_CHARS = "ABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789!@#$%&*<>/\\"
private const val PREFS = "app"
private const val KEY_WELCOME_VERSION = "welcome_version"
