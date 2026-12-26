package com.docframe.gallery.ui.navigation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.docframe.gallery.di.AppContainer
import com.docframe.gallery.ui.screens.GalleryScreen
import com.docframe.gallery.ui.screens.OnboardingScreen
import com.docframe.gallery.ui.screens.PhotoViewerScreen
import com.docframe.gallery.ui.screens.PrivacyPolicyScreen
import com.docframe.gallery.ui.screens.SettingsScreen
import com.docframe.gallery.ui.viewmodel.GalleryViewModel
import com.docframe.gallery.ui.viewmodel.OnboardingViewModel
import com.docframe.gallery.ui.viewmodel.SettingsViewModel

private object Routes {
    const val ONBOARDING = "onboarding"
    const val GALLERY = "gallery"
    const val VIEWER = "viewer/{index}"
    const val SETTINGS = "settings"
    const val PRIVACY = "privacy"

    fun viewer(index: Int) = "viewer/$index"
}

@Composable
fun DocFrameNavGraph(container: AppContainer) {
    val navController = rememberNavController()

    val startDestination by produceState<String?>(initialValue = null) {
        val prefs = container.preferencesRepository.getCurrent()
        value = if (prefs.onboardingCompleted) Routes.GALLERY else Routes.ONBOARDING
    }

    val resolvedStart = startDestination ?: return

    // Share GalleryViewModel across Gallery and PhotoViewer for instant updates and zero re-queries
    val galleryViewModel: GalleryViewModel = viewModel(
        factory = GalleryViewModel.Factory(
            photoRepository = container.photoRepository,
            preferencesRepository = container.preferencesRepository,
            syncWorkScheduler = container.syncWorkScheduler,
            notificationHelper = container.notificationHelper
        )
    )

    NavHost(
        navController = navController,
        startDestination = resolvedStart
    ) {
        composable(Routes.ONBOARDING) {
            val onboardingViewModel: OnboardingViewModel = viewModel(
                factory = OnboardingViewModel.Factory(
                    photoRepository = container.photoRepository,
                    preferencesRepository = container.preferencesRepository,
                    syncWorkScheduler = container.syncWorkScheduler
                )
            )
            OnboardingScreen(
                viewModel = onboardingViewModel,
                onFinish = {
                    navController.navigate(Routes.GALLERY) {
                        popUpTo(Routes.ONBOARDING) { inclusive = true }
                    }
                    galleryViewModel.refreshFolders(silentIfNoFolders = true)
                }
            )
        }

        composable(Routes.GALLERY) {
            GalleryScreen(
                viewModel = galleryViewModel,
                onOpenPhoto = { index -> navController.navigate(Routes.viewer(index)) },
                onOpenSettings = { navController.navigate(Routes.SETTINGS) }
            )
        }

        composable(
            route = Routes.VIEWER,
            arguments = listOf(navArgument("index") { type = NavType.IntType })
        ) { entry ->
            val index = entry.arguments?.getInt("index") ?: 0
            PhotoViewerScreen(
                viewModel = galleryViewModel,
                initialIndex = index,
                onBack = { navController.popBackStack() }
            )
        }

        composable(Routes.SETTINGS) {
            val settingsViewModel: SettingsViewModel = viewModel(
                factory = SettingsViewModel.Factory(
                    photoRepository = container.photoRepository,
                    preferencesRepository = container.preferencesRepository,
                    syncWorkScheduler = container.syncWorkScheduler,
                    notificationHelper = container.notificationHelper
                )
            )
            SettingsScreen(
                viewModel = settingsViewModel,
                onBack = { navController.popBackStack() },
                onOpenPrivacyPolicy = { navController.navigate(Routes.PRIVACY) }
            )
        }

        composable(Routes.PRIVACY) {
            PrivacyPolicyScreen(
                onBack = { navController.popBackStack() }
            )
        }
    }
}
