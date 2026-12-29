package com.vectronix89.lutcamera

import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import com.vectronix89.lutcamera.ui.screens.LutGradingScreen
import com.vectronix89.lutcamera.ui.theme.DarkroomColors
import com.vectronix89.lutcamera.ui.theme.DarkroomTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT)
        )
        setContent {
            DarkroomTheme {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = DarkroomColors.BgCanvas
                ) {
                    LutGradingScreen(modifier = Modifier.fillMaxSize())
                }
            }
        }
    }
}
