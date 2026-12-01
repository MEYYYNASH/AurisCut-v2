package com.auriscut.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import com.auriscut.app.data.repository.AppSettings
import com.auriscut.app.data.repository.SettingsRepository
import com.auriscut.app.navigation.AURISNavGraph
import com.auriscut.app.ui.components.AurisLaunchSplashOverlay
import com.auriscut.app.ui.theme.AURIScutTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val settingsRepo = remember { SettingsRepository(applicationContext) }
            val settings by settingsRepo.settings.collectAsState(initial = AppSettings())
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
                hapticsEnabled = settings.hapticFeedback
            ) {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = AURIScutTheme.colors.background
                ) {
                    Box(modifier = Modifier.fillMaxSize()) {
                        AURISNavGraph()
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
