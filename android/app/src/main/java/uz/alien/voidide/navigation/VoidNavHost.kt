package uz.alien.voidide.navigation

import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import uz.alien.voidide.R
import uz.alien.voidide.tutorials.TutorialScreen
import uz.alien.voidide.ui.components.VoidScaffold
import uz.alien.voidide.settings.LicensesScreen
import uz.alien.voidide.ui.theme.ThemeShowcase
import uz.alien.voidide.workspace.WorkspaceRouteScreen

/**
 * The app after the welcome screen: the tabs (one swipeable pager with the floating tab bar,
 * TabsScreen.kt) and full-screen destinations over them (workspace, tutorial, design system).
 */
@Composable
fun VoidAppShell(navController: NavHostController = rememberNavController()) {
    NavHost(navController = navController, startDestination = TabsRoute) {
        composable<TabsRoute> {
            TabsScreen(
                onOpenProject = { navController.navigate(WorkspaceRoute(it)) },
                onOpenTutorial = { navController.navigate(TutorialRoute(it)) },
                onOpenDesign = { navController.navigate(DesignRoute) },
                onOpenLicenses = { navController.navigate(LicensesRoute) },
            )
        }
        composable<WorkspaceRoute> { entry ->
            WorkspaceRouteScreen(projectId = entry.toRoute<WorkspaceRoute>().projectId, onBack = navController::popBackStack)
        }
        composable<TutorialRoute> { entry ->
            TutorialScreen(
                tutorialId = entry.toRoute<TutorialRoute>().tutorialId,
                onBack = navController::popBackStack,
                onOpenProject = { navController.navigate(WorkspaceRoute(it)) },
            )
        }
        composable<LicensesRoute> { LicensesScreen(onBack = navController::popBackStack) }
        composable<DesignRoute> {
            VoidScaffold(title = stringResource(R.string.settings_design), onBack = navController::popBackStack) { inner ->
                ThemeShowcase(Modifier.padding(inner))
            }
        }
    }
}
