package uz.alien.voidide.settings

import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withLink
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import uz.alien.voidide.R
import uz.alien.voidide.ui.components.VoidScaffold
import uz.alien.voidide.ui.theme.Spacing

/** A part of someone else's the app ships, and the texts of its license. */
data class OpenSourcePart(val name: String, val version: String, val license: String, val url: String, val texts: List<String>)

/**
 * The open source the app is made of and ships (its interpreter, the libraries a program can
 * import, the editor's tools, Android's libraries), each with its license texts, as their
 * licenses ask. The list is tools/collect_licenses.py's assets/licenses.json.
 */
@Composable
fun LicensesScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val parts by produceState<List<OpenSourcePart>?>(null) { value = withContext(Dispatchers.IO) { readLicenses(context) } }
    // Open ones by name: a long text stays open across a rotation
    var open by rememberSaveable { mutableStateOf(setOf<String>()) }
    VoidScaffold(title = stringResource(R.string.licenses_title), onBack = onBack) { padding ->
        LazyColumn(
            Modifier.padding(padding).fillMaxSize(),
            contentPadding = PaddingValues(Spacing.l),
            verticalArrangement = Arrangement.spacedBy(Spacing.s),
        ) {
            item(key = "intro") {
                Text(
                    stringResource(R.string.licenses_intro),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(bottom = Spacing.s),
                )
            }
            items(parts.orEmpty(), key = { it.name }) { part ->
                PartRow(part, open = part.name in open, onToggle = {
                    open = if (part.name in open) open - part.name else open + part.name
                })
            }
        }
    }
}

/** One part: its name, version and license; tapped, its license texts (and where it lives). */
@Composable
private fun PartRow(part: OpenSourcePart, open: Boolean, onToggle: () -> Unit) {
    // onClick on the Surface: the press shows in its rounded shape
    Surface(
        onClick = onToggle,
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(Spacing.l), verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
            Text(part.name, style = MaterialTheme.typography.titleSmall)
            Text(
                listOf(part.version, part.license).filter { it.isNotEmpty() }.joinToString(" · "),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (open) {
                if (part.url.isNotEmpty()) {
                    val link = MaterialTheme.colorScheme.primary
                    Text(
                        buildAnnotatedString {
                            withLink(LinkAnnotation.Url(part.url, TextLinkStyles(SpanStyle(color = link, textDecoration = TextDecoration.Underline)))) {
                                append(part.url)
                            }
                        },
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
                SelectionContainer {
                    Column(verticalArrangement = Arrangement.spacedBy(Spacing.m)) {
                        part.texts.forEach {
                            Text(reflow(it), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        }
    }
}

/**
 * License files are wrapped by hand at 70-80 characters; on a phone those lines would wrap
 * again, ragged. A long line runs on into the next one when that one goes on with the sentence;
 * short lines (titles, list items) and indented ones (code, tables) stay as they are.
 */
internal fun reflow(text: String): String {
    val lines = text.lines()
    val out = StringBuilder()
    for ((i, line) in lines.withIndex()) {
        out.append(line.trimEnd())
        val next = lines.getOrNull(i + 1) ?: break
        val runsOn = line.length >= WRAPPED_AT && next.isNotBlank() && !next[0].isWhitespace() &&
            !next.startsWith("- ") && !next.startsWith("* ")
        out.append(if (runsOn) ' ' else '\n')
    }
    return out.toString()
}

/** A hand-wrapped line is at least this long (shorter ones end where they mean to). */
private const val WRAPPED_AT = 55

private fun readLicenses(context: Context): List<OpenSourcePart> {
    val json = JSONObject(context.assets.open(LICENSES).bufferedReader().use { it.readText() })
    val texts = json.getJSONArray("texts").let { a -> List(a.length()) { a.getString(it) } }
    val components = json.getJSONArray("components")
    return List(components.length()) { i ->
        val c = components.getJSONObject(i)
        val ids = c.getJSONArray("texts")
        OpenSourcePart(
            name = c.getString("name"),
            version = c.getString("version"),
            license = c.getString("license"),
            url = c.getString("url"),
            texts = List(ids.length()) { texts[ids.getInt(it)] },
        )
    }
}

private const val LICENSES = "licenses.json"
