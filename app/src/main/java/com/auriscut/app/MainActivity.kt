package com.auriscut.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import com.auriscut.app.data.repository.AppSettings
import com.auriscut.app.data.repository.SettingsRepository
import com.auriscut.app.navigation.AURISNavGraph
import com.auriscut.app.ui.components.AurisLaunchSplashOverlay
import com.auriscut.app.ui.screens.onboarding.AurisOnboardingOverlay
import com.auriscut.app.ui.theme.AURIScutTheme
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        com.auriscut.app.engine.GeminiAiEngine.attachTokenBudgetStore(applicationContext)
        enableEdgeToEdge()
        setContent {
            val settingsRepo = remember { SettingsRepository(applicationContext) }
            val settings by settingsRepo.settings.collectAsState(
                initial = AppSettings(hasSeenOnboarding = true)
            )
            val scope = rememberCoroutineScope()
            var showLaunchAnimation by rememberSaveable { mutableStateOf(true) }

            LaunchedEffect(settings.appTheme) {
                val isLight = settings.appTheme.isLight
                enableEdgeToEdge(
                    statusBarStyle = if (isLight) {
                        SystemBarStyle.light(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT)
                    } else {
                        SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
                    },
                    navigationBarStyle = if (isLight) {
                        SystemBarStyle.light(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT)
                    } else {
                        SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
                    }
                )
            }

            AURIScutTheme(
                appTheme = settings.appTheme,
                reducedMotionPref = settings.reducedMotion,
                hapticsEnabled = settings.hapticFeedback,
                glassBlurRadius = settings.glassBlurRadius,
                liquidRefractionEnabled = settings.liquidRefractionEnabled
            ) {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = AURIScutTheme.colors.background
                ) {
                    Box(modifier = Modifier.fillMaxSize()) {
                        AURISNavGraph()

                        AnimatedVisibility(
                            visible = !showLaunchAnimation && !settings.hasSeenOnboarding,
                            enter = fadeIn(tween(280)),
                            exit = fadeOut(tween(240))
                        ) {
                            AurisOnboardingOverlay(
                                currentTheme = settings.appTheme,
                                currentAspectRatio = settings.defaultAspectRatio,
                                onSelectTheme = { theme ->
                                    scope.launch { settingsRepo.setAppTheme(theme) }
                                },
                                onSelectAspectRatio = { ratio ->
                                    scope.launch { settingsRepo.setDefaultAspectRatio(ratio) }
                                },
                                onFinishOnboarding = {
                                    scope.launch { settingsRepo.setOnboardingCompleted(true) }
                                }
                            )
                        }

                        if (showLaunchAnimation) {
                            AurisLaunchSplashOverlay(
                                onFinished = { showLaunchAnimation = false }
                            )
                        }
                    }
                }
            }
        }
    }
}
