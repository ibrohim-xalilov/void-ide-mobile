package uz.alien.voidide.profile

import android.app.Application
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.TaskAlt
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import uz.alien.voidide.R
import uz.alien.voidide.settings.SectionTitle
import uz.alien.voidide.settings.SettingsSections
import uz.alien.voidide.settings.SettingsUiState
import uz.alien.voidide.settings.SettingsViewModel
import uz.alien.voidide.settings.ThemeMode
import uz.alien.voidide.ui.appViewModel
import uz.alien.voidide.ui.components.VoidScaffold
import uz.alien.voidide.ui.theme.Spacing

/** Profile tab: who, progress, and all settings (there is no separate settings page). */
@Composable
fun ProfileRoute(onOpenDesign: () -> Unit, onOpenLicenses: () -> Unit) {
    val app = LocalContext.current.applicationContext as Application
    val settings = appViewModel { SettingsViewModel(it.settings, app) }
    val state by settings.state.collectAsStateWithLifecycle()
    ProfileScreen(settings = state, onThemeMode = settings::setThemeMode, onOpenDesign = onOpenDesign, onOpenLicenses = onOpenLicenses)
}

/**
 * No account: the app works offline and nothing leaves the phone, so progress lives on the
 * device. Placeholder progress until tutorials arrive.
 */
@Composable
fun ProfileScreen(
    settings: SettingsUiState,
    onThemeMode: (ThemeMode) -> Unit,
    onOpenDesign: () -> Unit,
    onOpenLicenses: () -> Unit,
) {
    VoidScaffold(title = stringResource(R.string.tab_profile)) { padding ->
        Column(
            Modifier
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(bottom = Spacing.l),
        ) {
            Row(
                Modifier.padding(horizontal = Spacing.l, vertical = Spacing.m),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Spacing.l),
            ) {
                Box(
                    Modifier
                        .size(56.dp)
                        .background(MaterialTheme.colorScheme.surfaceContainerHigh, CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(Icons.Outlined.Person, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Column {
                    Text(stringResource(R.string.profile_name), style = MaterialTheme.typography.titleMedium)
                    Text(
                        stringResource(R.string.profile_offline),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            SectionTitle(stringResource(R.string.profile_progress))
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = Spacing.l, vertical = Spacing.m),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Spacing.l),
            ) {
                Icon(Icons.Outlined.TaskAlt, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(
                    stringResource(R.string.profile_progress_empty),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            HorizontalDivider(Modifier.padding(vertical = Spacing.s), color = MaterialTheme.colorScheme.outlineVariant)
            SettingsSections(state = settings, onThemeMode = onThemeMode, onOpenDesign = onOpenDesign, onOpenLicenses = onOpenLicenses)
        }
    }
}
