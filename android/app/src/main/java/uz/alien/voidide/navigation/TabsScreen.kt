package uz.alien.voidide.navigation

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import kotlinx.coroutines.launch
import uz.alien.voidide.home.ProjectsScreen
import uz.alien.voidide.profile.ProfileRoute
import uz.alien.voidide.samples.SamplesScreen
import uz.alien.voidide.tutorials.LearnScreen

/**
 * The four tabs as pages side by side: swipe to the next one, or tap it in the bar. The bar's
 * pill follows the swipe. Back from any tab but the first goes to the first, then out.
 */
@Composable
fun TabsScreen(
    onOpenProject: (String) -> Unit,
    onOpenTutorial: (String) -> Unit,
    onOpenDesign: () -> Unit,
    onOpenLicenses: () -> Unit,
) {
    val tabs = TopLevel.entries
    val pager = rememberPagerState { tabs.size }
    val scope = rememberCoroutineScope()

    BackHandler(enabled = pager.currentPage != 0) {
        scope.launch { pager.animateScrollToPage(0) }
    }

    Scaffold(
        // Each page takes the status bar itself (its own top bar); here only the tab bar
        contentWindowInsets = WindowInsets(0),
        containerColor = MaterialTheme.colorScheme.background,
        bottomBar = {
            FloatingNavBar(
                tabs = tabs,
                selectedIndex = pager.currentPage,
                position = { pager.currentPage + pager.currentPageOffsetFraction },
                onSelect = { scope.launch { pager.animateScrollToPage(it) } },
            )
        },
    ) { padding ->
        HorizontalPager(
            state = pager,
            modifier = Modifier
                .padding(padding)
                .consumeWindowInsets(padding),
            key = { tabs[it].name },
        ) { page ->
            when (tabs[page]) {
                TopLevel.PROJECTS -> ProjectsScreen(onOpenProject = onOpenProject)
                TopLevel.SAMPLES -> SamplesScreen(onOpenProject = onOpenProject)
                TopLevel.LEARN -> LearnScreen(onOpenTutorial = onOpenTutorial)
                TopLevel.PROFILE -> ProfileRoute(onOpenDesign = onOpenDesign, onOpenLicenses = onOpenLicenses)
            }
        }
    }
}
