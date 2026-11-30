package com.auriscut.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import com.auriscut.app.ui.theme.AURIScutTheme
import com.auriscut.app.navigation.AURISNavGraph

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            AURIScutTheme {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = AURIScutTheme.colors.background
                ) {
                    AURISNavGraph()
                }
            }
        }
    }
}
