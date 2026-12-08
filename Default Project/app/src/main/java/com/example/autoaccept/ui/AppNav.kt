package com.example.autoaccept.ui

import androidx.compose.runtime.Composable
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.example.autoaccept.ui.home.HomeScreen
import com.example.autoaccept.ui.log.LogScreen
import com.example.autoaccept.ui.settings.SettingsScreen

/**
 * Simple navigation graph with three screens: Home, Settings, Log.
 */
object Routes {
    const val HOME = "home"
    const val SETTINGS = "settings"
    const val LOG = "log"
}

@Composable
fun AppNav(viewModel: MainViewModel) {
    val navController = rememberNavController()

    NavHost(navController = navController, startDestination = Routes.HOME) {
        composable(Routes.HOME) {
            HomeScreen(
                viewModel = viewModel,
                onOpenSettings = { navController.navigate(Routes.SETTINGS) },
                onOpenLog = { navController.navigate(Routes.LOG) }
            )
        }
        composable(Routes.SETTINGS) {
            SettingsScreen(
                viewModel = viewModel,
                onBack = { navController.popBackStack() }
            )
        }
        composable(Routes.LOG) {
            LogScreen(
                viewModel = viewModel,
                onBack = { navController.popBackStack() }
            )
        }
    }
}
