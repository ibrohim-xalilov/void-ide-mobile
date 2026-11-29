package uz.alien.voidide.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.PopupProperties

/*
 * The app's menus: small and rounded like the rest of it. Each item is a slim pill (its press
 * shows in that shape) and the menu wraps them at an even gap, its corners following theirs, so a
 * one-item menu is a pill itself. Material's own menu is roomy, square-cornered, and presses
 * show as full-width rectangles.
 */

/**
 * A menu dropping from its anchor (put both in one Box). [focusable] false: opening it does not
 * take the focus, so a keyboard that is up stays up (the workspace's menus).
 */
@Composable
fun VoidMenu(
    expanded: Boolean,
    onDismissRequest: () -> Unit,
    focusable: Boolean = true,
    offset: DpOffset = DpOffset(0.dp, 0.dp),
    content: @Composable ColumnScope.() -> Unit,
) {
    DropdownMenu(
        expanded = expanded,
        onDismissRequest = onDismissRequest,
        offset = offset,
        properties = PopupProperties(focusable = focusable),
        shape = MENU_SHAPE,
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
    ) {
        // Material pads its menus 8dp above and below; ours have the same small gap all round
        val trim = MATERIAL_PADDING - GAP
        Column(
            Modifier
                .layout { measurable, constraints ->
                    val placeable = measurable.measure(constraints)
                    val cut = trim.roundToPx()
                    layout(placeable.width, (placeable.height - 2 * cut).coerceAtLeast(0)) { placeable.place(0, -cut) }
                }
                .padding(horizontal = GAP)
                .width(IntrinsicSize.Max),
            content = content,
        )
    }
}

/** One item of a [VoidMenu]: its words and, if given, an icon before them. */
@Composable
fun VoidMenuItem(text: String, onClick: () -> Unit, icon: ImageVector? = null) {
    Row(
        Modifier
            // As wide as the widest item: every press is the same pill
            .fillMaxWidth()
            .widthIn(min = 96.dp)
            .height(ITEM_HEIGHT)
            .clip(CircleShape)
            .clickable(onClick = onClick)
            .padding(start = if (icon != null) 12.dp else 16.dp, end = 18.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        icon?.let { Icon(it, contentDescription = null, modifier = Modifier.size(18.dp)) }
        Text(text, style = MaterialTheme.typography.labelLarge, maxLines = 1)
    }
}

private val ITEM_HEIGHT = 36.dp
/** Between the items and the menu's edge. */
private val GAP = 4.dp
private val MATERIAL_PADDING = 8.dp
/** The items' rounding plus the gap: the corners run alongside theirs. */
private val MENU_SHAPE = RoundedCornerShape(ITEM_HEIGHT / 2 + GAP)
