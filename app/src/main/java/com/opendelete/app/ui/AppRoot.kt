package com.opendelete.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.opendelete.app.di.AppContainer
import com.opendelete.app.domain.model.AppSettings
import com.opendelete.app.ui.deck.DeckScreen
import com.opendelete.app.ui.onboarding.OnboardingScreen
import com.opendelete.app.ui.review.ReviewScreen
import com.opendelete.app.ui.settings.SettingsScreen

object Routes {
    const val ONBOARDING = "onboarding"
    const val DECK = "deck"
    const val REVIEW = "review"
    const val SETTINGS = "settings"
}

@Composable
fun AppRoot(container: AppContainer) {
    val settings by container.settingsStore.settings
        .collectAsStateWithLifecycle<AppSettings?>(initialValue = null)
    val loaded = settings
    if (loaded == null) {
        Box(Modifier.fillMaxSize().background(Color.Black))
        return
    }
    val context = LocalContext.current
    val start = remember {
        if (loaded.onboardingDone && MediaPermissions.access(context) == MediaAccess.FULL) {
            Routes.DECK
        } else {
            Routes.ONBOARDING
        }
    }
    val nav = rememberNavController()
    NavHost(
        navController = nav,
        startDestination = start,
        modifier = Modifier.fillMaxSize().background(Color.Black)
    ) {
        composable(Routes.ONBOARDING) {
            OnboardingScreen(
                container = container,
                onDone = {
                    nav.navigate(Routes.DECK) {
                        popUpTo(Routes.ONBOARDING) { inclusive = true }
                    }
                }
            )
        }
        composable(Routes.DECK) {
            DeckScreen(
                container = container,
                onOpenReview = { nav.navigate(Routes.REVIEW) },
                onOpenSettings = { nav.navigate(Routes.SETTINGS) },
                onNeedPermission = {
                    nav.navigate(Routes.ONBOARDING) {
                        popUpTo(Routes.DECK) { inclusive = true }
                    }
                }
            )
        }
        composable(Routes.REVIEW) {
            ReviewScreen(container = container, onBack = { nav.popBackStack() })
        }
        composable(Routes.SETTINGS) {
            SettingsScreen(container = container, onBack = { nav.popBackStack() })
        }
    }
}
