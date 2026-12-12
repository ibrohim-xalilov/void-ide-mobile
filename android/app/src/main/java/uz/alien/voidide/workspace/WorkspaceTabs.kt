package uz.alien.voidide.workspace

import androidx.annotation.StringRes
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Brush
import androidx.compose.material.icons.outlined.ClearAll
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.DataObject
import androidx.compose.material.icons.outlined.Public
import androidx.compose.material.icons.outlined.SmartToy
import androidx.compose.material.icons.outlined.TableChart
import androidx.compose.material.icons.outlined.Terminal
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PlainTooltip
import androidx.compose.material3.Text
import androidx.compose.material3.TooltipAnchorPosition
import androidx.compose.material3.TooltipBox
import androidx.compose.material3.TooltipDefaults
import androidx.compose.material3.rememberTooltipState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.toSize
import kotlinx.coroutines.launch
import uz.alien.voidide.R
import uz.alien.voidide.ui.components.VoidMenu
import uz.alien.voidide.ui.components.VoidMenuItem
import uz.alien.voidide.ui.theme.Spacing
import uz.alien.voidide.ui.theme.VoidMono
import uz.alien.voidide.ui.theme.VoidTheme

/**
 * A window a run can show its result in. The console is always there; the rest come and go
 * with what the program opens. Database and Bot have no real source yet (only the previews).
 */
enum class ResultKind(val icon: ImageVector, @StringRes val label: Int) {
    Console(Icons.Outlined.Terminal, R.string.result_console),
    Canvas(Icons.Outlined.Brush, R.string.result_canvas),
    Web(Icons.Outlined.Public, R.string.result_web),
    /** The browser's own console (a page's JavaScript), apart from the program's. */
    BrowserConsole(Icons.Outlined.DataObject, R.string.result_browser_console),
    Database(Icons.Outlined.TableChart, R.string.result_database),
    Bot(Icons.Outlined.SmartToy, R.string.result_bot),
}

/**
 * The workspace's one tab row, on a tone of its own so it reads apart from the page under it:
 * the open files on the left (by name, scrolling when there are many), the result windows on
 * the right (by icon, at most [VISIBLE_RESULTS] in view, the rest scroll). A file shows the
 * code page, an icon the results page. While the program runs, the console's icon has a dot.
 *
 * As in the app's bottom bar, the selected tab's pill slides to the tapped one (no ripple). Each
 * group has its own pill: from a file to a result it does not slide across the divider, one pill
 * fades out and the other in.
 */
@Composable
fun WorkspaceTabs(
    files: List<String>,
    /** The file shown, or null while a result is. */
    selectedFile: Int?,
    results: List<ResultKind>,
    /** The result shown, or null while a file is. */
    selectedResult: ResultKind?,
    running: Boolean,
    onFile: (Int) -> Unit,
    /** A file tab's menu (long press): close it, close the others. */
    onCloseFile: (Int) -> Unit,
    onCloseOthers: (Int) -> Unit,
    onResult: (ResultKind) -> Unit,
    /** The row's own tone (a step off the page's background). */
    tone: Color,
    /**
     * The selected tab: in the page's own colours, so it reads as joined to the sheet under it
     * (an ink pill was too bright over code).
     */
    selectedBackground: Color,
    selectedContent: Color,
    modifier: Modifier = Modifier,
) {
    val colors = TabColors(selectedBackground, selectedContent, MaterialTheme.colorScheme.onSurfaceVariant)
    Row(
        modifier.background(tone).height(TAB_HEIGHT).padding(horizontal = Spacing.s),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        SlidingGroup(
            count = files.size,
            selected = selectedFile,
            pill = colors.pill,
            modifier = Modifier.weight(1f).horizontalScroll(rememberScrollState()),
        ) { i, place ->
            var menu by remember { mutableStateOf(false) }
            Tab(selected = i == selectedFile, colors = colors, onClick = { onFile(i) }, onLongClick = { menu = true }, modifier = place) { color ->
                Text(files[i], style = VoidMono, color = color, maxLines = 1, modifier = Modifier.padding(horizontal = Spacing.m))
                // Not focusable: opening it must not take the keyboard away
                VoidMenu(expanded = menu, onDismissRequest = { menu = false }, focusable = false) {
                    VoidMenuItem(stringResource(R.string.action_close_file), onClick = { menu = false; onCloseFile(i) }, icon = Icons.Outlined.Close)
                    if (files.size > 1) {
                        VoidMenuItem(stringResource(R.string.action_close_others), onClick = { menu = false; onCloseOthers(i) }, icon = Icons.Outlined.ClearAll)
                    }
                }
            }
        }
        // Between the two groups: files scroll, results stay
        Box(
            Modifier
                .padding(horizontal = Spacing.s)
                .width(1.dp)
                .height(TAB_HEIGHT / 2)
                .background(MaterialTheme.colorScheme.outlineVariant),
        )
        SlidingGroup(
            count = results.size,
            selected = results.indexOf(selectedResult).takeIf { it >= 0 },
            pill = colors.pill,
            modifier = Modifier
                .widthIn(max = RESULT_TAB * VISIBLE_RESULTS + Spacing.xs * (VISIBLE_RESULTS - 1))
                .horizontalScroll(rememberScrollState()),
        ) { i, place ->
            val kind = results[i]
            ResultTab(kind, selected = kind == selectedResult, colors = colors,
                live = running && kind == ResultKind.Console, modifier = place) { onResult(kind) }
        }
    }
}

private class TabColors(val pill: Color, val selected: Color, val other: Color)

/**
 * A row of tabs with one pill behind the [selected] one, sliding when the selection moves
 * within the row and fading when the row has none selected. [item] gets the modifier that tells
 * the row where that tab is.
 */
@Composable
private fun SlidingGroup(
    count: Int,
    selected: Int?,
    pill: Color,
    modifier: Modifier,
    item: @Composable (index: Int, place: Modifier) -> Unit,
) {
    // Where each tab sits in the row: the pill goes where the selected one is
    val bounds = remember { mutableStateMapOf<Int, Rect>() }
    val target = selected?.let { bounds[it] }
    val left = remember { Animatable(0f) }
    val width = remember { Animatable(0f) }
    val shown by animateFloatAsState(if (target != null) 1f else 0f, label = "pill")
    var placed by remember { mutableStateOf(false) }
    LaunchedEffect(target) {
        if (target == null) {
            placed = false   // hidden: the next selection shows it in place, without sliding
            return@LaunchedEffect
        }
        if (!placed) {
            left.snapTo(target.left)
            width.snapTo(target.width)
            placed = true
        } else {
            launch { left.animateTo(target.left, SLIDE) }
            width.animateTo(target.width, SLIDE)
        }
    }
    Row(
        modifier
            .fillMaxHeight()
            .padding(vertical = Spacing.xs)
            .drawBehind {
                if (shown > 0f) {
                    drawRoundRect(
                        pill.copy(alpha = pill.alpha * shown),
                        topLeft = Offset(left.value, 0f),
                        size = Size(width.value, size.height),
                        cornerRadius = CornerRadius(size.height / 2),
                    )
                }
            },
        horizontalArrangement = Arrangement.spacedBy(Spacing.xs),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        for (i in 0 until count) {
            item(i, Modifier.onPlaced { bounds[i] = Rect(it.positionInParent(), it.size.toSize()) })
        }
    }
}

private val SLIDE = spring<Float>(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMediumLow)

/** An icon tab: its name is spoken, and shown on a long press. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ResultTab(kind: ResultKind, selected: Boolean, colors: TabColors, live: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val label = stringResource(kind.label)
    // The row measures this Box: TooltipBox puts a modifier on a node of its own, inside it
    Box(modifier.fillMaxHeight()) {
    TooltipBox(
        positionProvider = TooltipDefaults.rememberTooltipPositionProvider(TooltipAnchorPosition.Below),
        tooltip = { PlainTooltip { Text(label) } },
        state = rememberTooltipState(),
    ) {
        Tab(selected = selected, colors = colors, onClick = onClick, label = label) { color ->
            Box(Modifier.width(RESULT_TAB), contentAlignment = Alignment.Center) {
                Icon(kind.icon, contentDescription = null, tint = color, modifier = Modifier.size(20.dp))
                // The program is alive: the brand's colour
                if (live) {
                    Box(
                        Modifier
                            .align(Alignment.TopEnd)
                            .padding(top = 6.dp, end = 8.dp)
                            .size(7.dp)
                            .background(VoidTheme.colors.brand, CircleShape),
                    )
                }
            }
        }
    }
    }
}

/** One tab, without a ripple: the sliding pill is the feedback. */
@Composable
private fun Tab(
    selected: Boolean,
    colors: TabColors,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    label: String? = null,
    onLongClick: (() -> Unit)? = null,
    content: @Composable (Color) -> Unit,
) {
    val color by animateColorAsState(if (selected) colors.selected else colors.other, label = "tab content")
    Box(
        modifier
            .fillMaxHeight()
            .clip(CircleShape)
            .semantics { this.selected = selected }
            .combinedClickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                role = Role.Tab,
                onClick = onClick,
                onLongClick = onLongClick,
            )
            .then(if (label != null) Modifier.semantics { contentDescription = label } else Modifier),
        contentAlignment = Alignment.Center,
    ) { content(color) }
}

private val TAB_HEIGHT = 44.dp
private val RESULT_TAB = 40.dp
private const val VISIBLE_RESULTS = 3
