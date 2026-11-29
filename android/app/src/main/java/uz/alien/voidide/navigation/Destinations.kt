package uz.alien.voidide.navigation

import androidx.annotation.StringRes
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Lightbulb
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.School
import androidx.compose.ui.graphics.vector.ImageVector
import kotlinx.serialization.Serializable
import uz.alien.voidide.R

/*
 * Type-safe routes: each destination is a @Serializable type, its arguments are its fields.
 * A new full-screen page: a route here, a composable(...) entry in VoidNavHost.kt.
 * A new tab: an entry in TopLevel and a page in TabsScreen.kt.
 */

/** The four tabs, swiped between in one pager (TabsScreen.kt). */
@Serializable data object TabsRoute

// Full-screen destinations over the tabs (no tab bar, no swiping)
@Serializable data class WorkspaceRoute(val projectId: String)
@Serializable data class TutorialRoute(val tutorialId: String)
@Serializable data object DesignRoute
@Serializable data object LicensesRoute

/** The tabs, in pager order. */
enum class TopLevel(@StringRes val label: Int, val icon: ImageVector) {
    PROJECTS(R.string.tab_projects, Icons.Outlined.Folder),
    SAMPLES(R.string.tab_samples, Icons.Outlined.Lightbulb),
    LEARN(R.string.tab_learn, Icons.Outlined.School),
    PROFILE(R.string.tab_profile, Icons.Outlined.Person),
}
