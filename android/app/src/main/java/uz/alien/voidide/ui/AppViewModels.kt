package uz.alien.voidide.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import uz.alien.voidide.VoidApp
import uz.alien.voidide.di.AppContainer

/** The process-wide container, from any composable. */
@Composable
fun appContainer(): AppContainer = (LocalContext.current.applicationContext as VoidApp).container

/**
 * A ViewModel built from the container, scoped to the current navigation entry:
 * `val vm = appViewModel { SettingsViewModel(it.settings) }`.
 */
@Composable
inline fun <reified VM : ViewModel> appViewModel(crossinline create: (AppContainer) -> VM): VM {
    val container = appContainer()
    return viewModel(factory = viewModelFactory { initializer { create(container) } })
}
