package uz.alien.voidide.settings

import android.app.Application
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.core.content.pm.PackageInfoCompat
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import uz.alien.voidide.R
import uz.alien.voidide.ui.theme.Spacing
import uz.alien.voidide.ui.theme.VoidTheme

/*
 * The pattern every screen follows:
 *  - UiState: everything the screen shows, immutable;
 *  - ViewModel: turns repositories into a StateFlow<UiState> and takes the user's actions;
 *  - Route: the composable navigation calls; gets the ViewModel, collects the state
 *    (here: ProfileRoute in profile/ProfileScreen.kt);
 *  - Screen: stateless (state in, callbacks out), so it can be previewed and tested alone.
 */

data class SettingsUiState(val themeMode: ThemeMode = ThemeMode.SYSTEM)

class SettingsViewModel(private val settings: SettingsRepository, private val app: Application) : ViewModel() {

    val state: StateFlow<SettingsUiState> = settings.themeMode
        .map { SettingsUiState(themeMode = it) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), SettingsUiState())

    fun setThemeMode(mode: ThemeMode) {
        viewModelScope.launch {
            settings.setThemeMode(mode)
            applyNightMode(app, mode)
        }
    }
}

/**
 * The settings, as sections of the Profile tab (no separate settings page): appearance and about.
 * State and actions come from [SettingsViewModel]; this part is stateless.
 */
@Composable
fun ColumnScope.SettingsSections(
    state: SettingsUiState,
    onThemeMode: (ThemeMode) -> Unit,
    onOpenDesign: () -> Unit,
    onOpenLicenses: () -> Unit,
) {
    SectionTitle(stringResource(R.string.settings_appearance))
    ThemeMode.entries.forEach { mode ->
        Row(
            Modifier
                .fillMaxWidth()
                .selectable(selected = mode == state.themeMode, role = Role.RadioButton) { onThemeMode(mode) }
                .padding(horizontal = Spacing.l, vertical = Spacing.m),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Spacing.l),
        ) {
            RadioButton(
                selected = mode == state.themeMode,
                onClick = null,
                colors = RadioButtonDefaults.colors(selectedColor = VoidTheme.colors.brand),
            )
            Text(stringResource(mode.label), style = MaterialTheme.typography.bodyLarge)
        }
    }

    HorizontalDivider(Modifier.padding(vertical = Spacing.s), color = MaterialTheme.colorScheme.outlineVariant)
    SectionTitle(stringResource(R.string.settings_about))
    InfoRow(stringResource(R.string.settings_version), appVersion())
    InfoRow(stringResource(R.string.settings_license), stringResource(R.string.settings_license_value))
    ClickRow(stringResource(R.string.licenses_title), onOpenLicenses)
    ClickRow(stringResource(R.string.settings_design), onOpenDesign)
}

private val ThemeMode.label: Int
    get() = when (this) {
        ThemeMode.SYSTEM -> R.string.theme_system
        ThemeMode.LIGHT -> R.string.theme_light
        ThemeMode.DARK -> R.string.theme_dark
    }

@Composable
internal fun SectionTitle(text: String) {
    Text(
        text.uppercase(),
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(start = Spacing.l, end = Spacing.l, top = Spacing.l, bottom = Spacing.xs),
    )
}

@Composable
private fun InfoRow(title: String, value: String) {
    Column(Modifier.fillMaxWidth().padding(horizontal = Spacing.l, vertical = Spacing.m)) {
        Text(title, style = MaterialTheme.typography.bodyLarge)
        Text(value, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun ClickRow(title: String, onClick: () -> Unit) {
    Text(
        title,
        style = MaterialTheme.typography.bodyLarge,
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = Spacing.l, vertical = Spacing.l),
    )
}

@Composable
private fun appVersion(): String {
    val context = LocalContext.current
    val info = context.packageManager.getPackageInfo(context.packageName, 0)
    return "${info.versionName} (${PackageInfoCompat.getLongVersionCode(info)})"
}
