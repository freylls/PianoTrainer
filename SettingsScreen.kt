package com.example.pianotrainer.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.pianotrainer.audio.AudioSettings
import com.example.pianotrainer.audio.PitchListener
import kotlin.math.roundToInt

@Composable
fun SettingsScreen(
    hasMicPermission: Boolean,
    onRequestPermission: () -> Unit,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val pitchListener = remember { PitchListener() }
    val currentLevel by pitchListener.currentLevel.collectAsState()
    val threshold by AudioSettings.noiseThreshold.collectAsState()
    val isAboveThreshold = currentLevel >= threshold
    val stabilityFrames by AudioSettings.stabilityFrames.collectAsState()

    // Automatically listen while on Settings; stops & releases mic when leaving
    LaunchedEffect(hasMicPermission) {
        if (hasMicPermission) {
            pitchListener.startListening { /* Level updates via pitchListener.currentLevel */ }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp)
    ) {
        Text(
            text = "Settings",
            style = MaterialTheme.typography.headlineMedium,
            fontWeight = FontWeight.Bold
        )

        // 1. Background Noise Calibration Card
        Card(
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = "Calibrate Background Noise",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold
                )

                Text(
                    text = "Stay quiet and drag the slider just past the ambient room noise bar. Play a piano key to verify it crosses the red threshold line.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                if (!hasMicPermission) {
                    Button(
                        onClick = onRequestPermission,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Enable Microphone to Calibrate")
                    }
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Status:",
                            style = MaterialTheme.typography.labelLarge
                        )
                        Text(
                            text = if (isAboveThreshold) "COUNTS AS NOTE" else "IGNORED (BACKGROUND)",
                            color = if (isAboveThreshold) Color(0xFF2E7D32) else MaterialTheme.colorScheme.onSurfaceVariant,
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold
                        )
                    }

                    // Live noise level bar + threshold indicator
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(32.dp)
                            .clip(RoundedCornerShape(8.dp))
                    ) {
                        Canvas(modifier = Modifier.fillMaxSize()) {
                            // Track background
                            drawRect(color = Color.Gray.copy(alpha = 0.25f))

                            // Live audio level bar
                            drawRect(
                                color = if (isAboveThreshold) Color(0xFF4CAF50) else Color(0xFF2196F3),
                                size = size.copy(width = size.width * currentLevel)
                            )

                            // Red threshold marker line
                            val markerX = size.width * threshold
                            drawLine(
                                color = Color(0xFFD32F2F),
                                start = Offset(markerX, 0f),
                                end = Offset(markerX, size.height),
                                strokeWidth = 4.dp.toPx()
                            )
                        }
                    }

                    // Threshold slider
                    Slider(
                        value = threshold,
                        onValueChange = { AudioSettings.setNoiseThreshold(context, it) },
                        valueRange = 0f..1f
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Threshold: ${(threshold * 100).toInt()}%",
                            style = MaterialTheme.typography.labelMedium
                        )
                        TextButton(
                            onClick = { AudioSettings.setNoiseThreshold(context, 0.45f) },
                            contentPadding = PaddingValues(0.dp)
                        ) {
                            Text("Reset Default")
                        }
                    }
                }
            }
        }

        // 2. Pitch Stability Card
        Card(
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Pitch Stability",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = when (stabilityFrames) {
                            2 -> "Fast (~185 ms)"
                            3 -> "Balanced (~280 ms)"
                            4 -> "Strict (~370 ms)"
                            else -> "Max (~465 ms)"
                        },
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.Bold
                    )
                }

                Text(
                    text = "Higher stability requires a note to ring steadily for longer, ignoring brief background spikes and hammer thuds.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Slider(
                    value = stabilityFrames.toFloat(),
                    onValueChange = { AudioSettings.setStabilityFrames(context, it.roundToInt()) },
                    valueRange = 2f..5f,
                    steps = 2
                )
            }
        }

        Spacer(modifier = Modifier.weight(1f))

        Button(
            onClick = onBack,
            modifier = Modifier
                .fillMaxWidth()
                .height(52.dp)
        ) {
            Text("Done")
        }
    }
}
