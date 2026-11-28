package uz.alien.voidide.navigation

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import uz.alien.voidide.ui.theme.Spacing
import uz.alien.voidide.ui.theme.VoidTheme
import kotlin.math.abs

/**
 * The tab bar: a rounded panel floating above the bottom edge, the screen's width less a margin.
 * Every tab shows its icon with its name under it. One ink pill sits behind the current tab's
 * icon and follows the pages as they are swiped ([position]: page + fraction, so mid-swipe the
 * pill is between two tabs). Icons are drawn twice and cut by the pill's outline: grey outside
 * it, ink-on-pill inside, so a half-covered icon is exactly half each. Names differ only in colour.
 */
@Composable
fun FloatingNavBar(
    tabs: List<TopLevel>,
    selectedIndex: Int,
    position: () -> Float,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    Box(
        modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = Spacing.l, vertical = Spacing.m),
    ) {
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = CircleShape,
            color = if (VoidTheme.colors.isDark) scheme.surfaceContainerHigh else scheme.surfaceContainerLow,
            border = BorderStroke(1.dp, scheme.outlineVariant),
            shadowElevation = 8.dp,
        ) {
            BoxWithConstraints(
                Modifier
                    .fillMaxWidth()
                    .height(BAR_HEIGHT)
                    .padding(horizontal = Spacing.s),
            ) {
                val itemWidth = maxWidth / tabs.size
                // Pill's left edge; read in layout and draw only, so following the finger
                // moves and redraws without recomposing
                val pillX: () -> Dp = { itemWidth * position() + (itemWidth - INDICATOR_WIDTH) / 2 }

                Box(
                    Modifier
                        .offset { IntOffset(pillX().roundToPx(), ICON_TOP.roundToPx()) }
                        .size(width = INDICATOR_WIDTH, height = INDICATOR_HEIGHT)
                        .background(scheme.primary, CircleShape),
                )
                // Base layer: grey icons (cut out where the pill is) and the names; takes the taps
                Row(Modifier.fillMaxWidth().drawWithContent { drawClipped(pillX(), ClipOp.Difference) }) {
                    tabs.forEachIndexed { index, tab ->
                        // How much of the pill is under this tab: 1 on it, 0 a tab away or more
                        val cover = (1f - abs(position() - index)).coerceIn(0f, 1f)
                        NavItem(
                            tab = tab,
                            selected = index == selectedIndex,
                            iconTint = scheme.onSurfaceVariant,
                            labelColor = lerp(scheme.onSurfaceVariant, scheme.onSurface, cover),
                            modifier = Modifier.weight(1f),
                        ) { onSelect(index) }
                    }
                }
                // Pill layer: the same icons in the pill's ink, drawn only inside the pill
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clearAndSetSemantics {}
                        .drawWithContent { drawClipped(pillX(), ClipOp.Intersect) },
                ) {
                    tabs.forEach { tab -> TabIcon(tab, scheme.onPrimary, Modifier.weight(1f)) }
                }
            }
        }
    }
}

/** Draws the content clipped to (or around) the pill at [pillX]. */
private fun ContentDrawScope.drawClipped(pillX: Dp, op: ClipOp) {
    val left = pillX.toPx()
    val top = ICON_TOP.toPx()
    val pill = Path().apply {
        addRoundRect(
            RoundRect(
                left = left,
                top = top,
                right = left + INDICATOR_WIDTH.toPx(),
                bottom = top + INDICATOR_HEIGHT.toPx(),
                cornerRadius = CornerRadius(INDICATOR_HEIGHT.toPx() / 2),
            ),
        )
    }
    clipPath(pill, op) { this@drawClipped.drawContent() }
}

@Composable
private fun NavItem(
    tab: TopLevel,
    selected: Boolean,
    iconTint: Color,
    labelColor: Color,
    modifier: Modifier,
    onClick: () -> Unit,
) {
    Column(
        modifier
            .fillMaxHeight()
            .selectable(
                selected = selected,
                role = Role.Tab,
                interactionSource = remember { MutableInteractionSource() },
                // No ripple: the pill sliding to the tab is the feedback
                indication = null,
                onClick = onClick,
            ),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        TabIcon(tab, iconTint)
        Text(
            stringResource(tab.label),
            color = labelColor,
            style = MaterialTheme.typography.labelSmall,
            maxLines = 1,
            modifier = Modifier.padding(top = Spacing.xs),
        )
    }
}

/** The icon in its pill-sized slot; both layers use this, so the two copies line up exactly. */
@Composable
private fun TabIcon(tab: TopLevel, tint: Color, modifier: Modifier = Modifier) {
    Column(modifier.padding(top = ICON_TOP), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Top) {
        Box(Modifier.size(width = INDICATOR_WIDTH, height = INDICATOR_HEIGHT), contentAlignment = Alignment.Center) {
            Icon(tab.icon, contentDescription = null, tint = tint, modifier = Modifier.size(20.dp))
        }
    }
}

private val BAR_HEIGHT = 68.dp
private val INDICATOR_WIDTH = 52.dp
private val INDICATOR_HEIGHT = 30.dp
/** Pill and icon top inside the bar: pill 30 + gap 4 + label 16 = 50, centred in 68. */
private val ICON_TOP = 9.dp
