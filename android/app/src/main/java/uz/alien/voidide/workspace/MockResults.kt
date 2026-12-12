package uz.alien.voidide.workspace

import android.content.Context
import android.content.pm.ApplicationInfo
import android.webkit.WebView
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import uz.alien.voidide.R
import uz.alien.voidide.ui.theme.Spacing
import uz.alien.voidide.ui.theme.VoidMono

/*
 * Debug builds only: made-up result windows, to look at the workspace's layout (several result
 * tabs, more than fit, each with its toolbar) without writing a real program for each. The
 * text here is a developer's tool, not the app's: it is not translated.
 */

/** A debuggable build (Android Studio, -Pvoid.testRelease off): the previews are offered. */
fun Context.isDebuggable(): Boolean = (applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE) != 0

/** The kinds a preview adds besides the console. */
val PREVIEW_RESULTS = listOf(ResultKind.Canvas, ResultKind.Web, ResultKind.Database, ResultKind.Bot)

@Composable
fun MockPanel(kind: ResultKind, modifier: Modifier = Modifier) {
    Box(modifier) {
        when (kind) {
            ResultKind.Canvas -> {
                Canvas(Modifier.fillMaxSize().background(Color.Black)) {
                    drawRect(Color(0xFF141428), size = size)
                    drawCircle(Color(0xFFFFC800), radius = size.minDimension / 8, center = Offset(size.width / 2, size.height / 3))
                    drawRect(Color(0xFF2FBAA3), topLeft = Offset(size.width * 0.2f, size.height * 0.6f), size = Size(size.width * 0.6f, 24f))
                    drawCircle(Color.White, radius = size.minDimension / 5, center = Offset(size.width / 2, size.height / 3), style = Stroke(3f))
                }
                PageTools(leading = { ToolText("400 × 700") }) { ToolButton(Icons.Outlined.Close, R.string.action_close, {}) }
            }
            ResultKind.Web -> {
                AndroidView(
                    factory = { context -> WebView(context).apply { loadDataWithBaseURL(null, MOCK_PAGE, "text/html", "utf-8", null) } },
                    onRelease = { it.destroy() },
                    modifier = Modifier.fillMaxSize().background(Color.White),
                )
                PageTools(leading = { ToolText("http://127.0.0.1:8000") }) {
                    listOf("/", "/docs").forEach { p -> ToolChip(p) {} }
                    ToolButton(Icons.Outlined.Refresh, R.string.action_reload, {})
                }
            }
            ResultKind.Database -> {
                Column(Modifier.fillMaxSize().padding(start = Spacing.m, end = Spacing.m, top = 56.dp)) {
                    TableRow(listOf("id", "title", "done"), header = true)
                    listOf(listOf("1", "Bread", "true"), listOf("2", "Milk", "false"), listOf("3", "Learn Python", "false"))
                        .forEach { TableRow(it) }
                }
                PageTools(leading = { ToolText("todo.db · todos") }) { ToolButton(Icons.Outlined.Refresh, R.string.action_reload, {}) }
            }
            ResultKind.Bot -> {
                Column(
                    Modifier.fillMaxSize().padding(start = Spacing.m, end = Spacing.m, top = 56.dp),
                    verticalArrangement = Arrangement.spacedBy(Spacing.s),
                ) {
                    Bubble("/start", mine = true)
                    Bubble("Hello! Send me any text and I will say it back.", mine = false)
                    Bubble("hi there", mine = true)
                    Bubble("hi there", mine = false)
                }
                PageTools(leading = { ToolText("@demo_bot · polling") }) { ToolButton(Icons.Rounded.Stop, R.string.action_stop, {}) }
            }
            ResultKind.Console, ResultKind.BrowserConsole -> Unit
        }
    }
}

@Composable
private fun TableRow(cells: List<String>, header: Boolean = false) {
    Row(Modifier.fillMaxWidth().padding(vertical = Spacing.xs)) {
        cells.forEachIndexed { i, cell ->
            Text(
                cell,
                style = VoidMono,
                fontWeight = if (header) FontWeight.Bold else FontWeight.Normal,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(if (i == 1) 3f else 1f),
            )
        }
    }
}

@Composable
private fun Bubble(text: String, mine: Boolean) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = if (mine) Arrangement.End else Arrangement.Start) {
        Text(
            text,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier
                .widthIn(max = 260.dp)
                .clip(MaterialTheme.shapes.medium)
                .background(if (mine) MaterialTheme.colorScheme.surfaceContainerHighest else MaterialTheme.colorScheme.surfaceContainerHigh)
                .padding(horizontal = Spacing.m, vertical = Spacing.s),
        )
    }
}

private const val MOCK_PAGE = """
<html><body style="font-family: sans-serif; padding: 16px">
<h2>Todo API</h2>
<p>A page served by the learner's own program (a preview).</p>
<pre>{"hello": "FastAPI on a phone", "docs": "/docs"}</pre>
</body></html>
"""
