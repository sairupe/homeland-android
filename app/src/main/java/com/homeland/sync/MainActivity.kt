package com.homeland.sync

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.homeland.sync.ui.HomeLandApp
import com.homeland.sync.ui.theme.HomeLandTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val container = (application as HomeLandApplication).container
        setContent {
            HomeLandTheme {
                HomeLandApp(container = container)
            }
        }
    }
}
