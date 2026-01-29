package com.tachibanayu24.monkzone.ui.navigation

import android.Manifest
import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.core.content.PermissionChecker
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.tachibanayu24.monkzone.util.AccessibilityUtil
import com.tachibanayu24.monkzone.ui.screens.HomeScreen
import com.tachibanayu24.monkzone.ui.screens.OnboardingScreen
import com.tachibanayu24.monkzone.ui.screens.SettingsScreen

sealed class Screen(val route: String) {
    object Onboarding : Screen("onboarding")
    object Home : Screen("home")
    object Settings : Screen("settings")
}

@Composable
fun AppNavigation() {
    val navController = rememberNavController()
    val context = LocalContext.current

    // Determine start destination based on permissions
    val startDestination = remember {
        if (hasAllPermissions(context)) {
            Screen.Home.route
        } else {
            Screen.Onboarding.route
        }
    }

    NavHost(
        navController = navController,
        startDestination = startDestination
    ) {
        composable(Screen.Onboarding.route) {
            OnboardingScreen(
                onSetupComplete = {
                    navController.navigate(Screen.Home.route) {
                        popUpTo(Screen.Onboarding.route) { inclusive = true }
                    }
                }
            )
        }
        composable(Screen.Home.route) {
            HomeScreen(
                onNavigateToSettings = {
                    navController.navigate(Screen.Settings.route)
                }
            )
        }
        composable(Screen.Settings.route) {
            SettingsScreen(
                onNavigateBack = {
                    navController.popBackStack()
                }
            )
        }
    }
}

private fun hasAllPermissions(context: Context): Boolean {
    val hasMicPermission = ContextCompat.checkSelfPermission(
        context,
        Manifest.permission.RECORD_AUDIO
    ) == PermissionChecker.PERMISSION_GRANTED

    val hasAccessibilityPermission = AccessibilityUtil.isAccessibilityServiceEnabled(context)

    return hasMicPermission && hasAccessibilityPermission
}
