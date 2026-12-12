package com.example.lutcamera.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import java.util.Locale

@Composable
fun LutGradingScreen(modifier: Modifier = Modifier) {
    var intensity by remember { mutableFloatStateOf(0.85f) }
    var activePreset by remember { mutableStateOf("Eterna Cinema") }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text("LUT Color Grading (minSdk 29)")
        Text("Preset: $activePreset | Intensity: ${String.format(Locale.US, "%.2f", intensity)}")
        Slider(
            value = intensity,
            onValueChange = { intensity = it },
            valueRange = 0f..1f
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = { activePreset = "Original" }) { Text("Original") }
            Button(onClick = { activePreset = "Eterna Cinema" }) { Text("Eterna Cinema") }
        }
    }
}
