package uz.alien.voidide.ui.theme

import android.content.res.Configuration
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp

/**
 * The design foundation on one screen: surfaces, text levels, the brand roles, buttons.
 * A working reference while the real screens are built; it goes away with them.
 */
@Composable
fun ThemeShowcase(modifier: Modifier = Modifier) {
    val scheme = MaterialTheme.colorScheme
    val void = VoidTheme.colors
    Column(
        modifier
            .fillMaxSize()
            .background(scheme.background)
            .verticalScroll(rememberScrollState())
            .padding(Spacing.l),
        verticalArrangement = Arrangement.spacedBy(Spacing.l),
    ) {
        Row {
            Text("Void IDE", style = MaterialTheme.typography.headlineMedium, color = scheme.onBackground)
            Text("_", style = MaterialTheme.typography.headlineMedium, color = void.brand, fontWeight = FontWeight.Bold)
        }
        Text("Design foundation · ${if (void.isDark) "night" else "day"}", color = scheme.onSurfaceVariant)

        Section("Surfaces") {
            Row(horizontalArrangement = Arrangement.spacedBy(Spacing.s)) {
                Swatch("bg", scheme.background)
                Swatch("low", scheme.surfaceContainerLow)
                Swatch("mid", scheme.surfaceContainer)
                Swatch("high", scheme.surfaceContainerHigh)
                Swatch("top", scheme.surfaceContainerHighest)
            }
        }

        Section("Text") {
            Text("Primary text — the ink", color = scheme.onSurface)
            Text("Secondary text — hints, metadata", color = scheme.onSurfaceVariant)
            Text("main.py  ·  bot/handlers.py", style = VoidMono, color = scheme.onSurface)
            Text("Brand text — a link, the current item", color = void.brandText)
            Text("Error — NameError: name 'x' is not defined", color = scheme.error)
        }

        Section("Buttons") {
            Row(horizontalArrangement = Arrangement.spacedBy(Spacing.s)) {
                Button(
                    onClick = {},
                    colors = ButtonDefaults.buttonColors(containerColor = void.brand, contentColor = void.onBrand),
                ) { Text("▶  Run") }
                Button(onClick = {}) { Text("Create") }
                OutlinedButton(onClick = {}) { Text("Cancel") }
            }
        }

        Card(
            colors = CardDefaults.cardColors(containerColor = scheme.surfaceContainerLow),
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, scheme.outlineVariant, MaterialTheme.shapes.medium),
        ) {
            Column(Modifier.padding(Spacing.l), verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
                Text("Telegram bot", style = MaterialTheme.typography.titleMedium, color = scheme.onSurface)
                Text("A card on the background, hairline border", color = scheme.onSurfaceVariant)
                Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                    Box(Modifier.size(8.dp).background(void.brand, MaterialTheme.shapes.extraLarge))
                    Text("  Running", color = scheme.onSurface, style = MaterialTheme.typography.labelLarge)
                }
            }
        }
    }
}

@Composable
private fun Section(title: String, content: @Composable () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(Spacing.s)) {
        Text(title.uppercase(), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        content()
    }
}

@Composable
private fun Swatch(label: String, color: Color) {
    Column {
        Box(
            Modifier
                .size(width = 56.dp, height = 40.dp)
                .background(color, MaterialTheme.shapes.small)
                .border(1.dp, MaterialTheme.colorScheme.outlineVariant, MaterialTheme.shapes.small),
        )
        Box(Modifier.height(Spacing.xs))
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Preview(name = "Day", showBackground = true)
@Preview(name = "Night", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun ThemeShowcasePreview() {
    VoidTheme { Surface { ThemeShowcase() } }
}
