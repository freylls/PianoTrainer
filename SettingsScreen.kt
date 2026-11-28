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
import com.example.pianotrainer.model.MusicalNote
import com.example.pianotrainer.model.NoteLibrary
import java.util.Locale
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
    val stabilityFrames by AudioSettings.stabilityFrames.collectAsState()
    val liveReadoutEnabled by AudioSettings.liveReadoutEnabled.collectAsState()
    val customRubric by AudioSettings.customRubric.collectAsState()

    val isAboveThreshold = currentLevel >= threshold

    // Live readout state
    var lastDetectedNote by remember { mutableStateOf<MusicalNote?>(null) }
    var lastDetectedFreq by remember { mutableStateOf<Double?>(null) }

    // Library remap wizard state
    var remapKeyCount by remember { mutableIntStateOf(4) } // 4 anchor keys or 8 octave keys
    var isRemapping by remember { mutableStateOf(false) }
    var remapStepIndex by remember { mutableIntStateOf(0) }
    var recordedRubric by remember { mutableStateOf<Map<Int, Double>>(emptyMap()) }
    var remapStatusMessage by remember { mutableStateOf<String?>(null) }

    // Restore defaults confirmation dialog
    var showResetDialog by remember { mutableStateOf(false) }

    // Build target key list for remapping from NoteLibrary
    val targetRemapNotes = remember(remapKeyCount) {
        val targetMidis = if (remapKeyCount == 4) {
            listOf(48, 60, 67, 72) // C3, C4, G4, C5
        } else {
            listOf(60, 62, 64, 65, 67, 69, 71, 72) // C4, D4, E4, F4, G4, A4, B4, C5
        }
        targetMidis.mapNotNull { midi -> NoteLibrary.allNotes.find { it.midiNumber == midi } }
    }

    // Listen to microphone while SettingsScreen is active
    LaunchedEffect(hasMicPermission) {
        if (hasMicPermission) {
            pitchListener.startListeningDetailed { note, rawFreqHz ->
                lastDetectedNote = note
                lastDetectedFreq = rawFreqHz

                if (isRemapping && remapStepIndex < targetRemapNotes.size) {
                    val currentTarget = targetRemapNotes[remapStepIndex]
                    val updated = recordedRubric + (currentTarget.midiNumber to rawFreqHz)
                    recordedRubric = updated

                    if (remapStepIndex + 1 >= targetRemapNotes.size) {
                        AudioSettings.saveCustomRubric(context, updated)
                        isRemapping = false
                        remapStepIndex = 0
                        remapStatusMessage = "Library remapped with ${updated.size} keys!"
                    } else {
                        remapStepIndex++
                    }
                }
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Text(
            text = "Settings",
            style = MaterialTheme.typography.headlineMedium,
            fontWeight = FontWeight.Bold
        )

        // 1. Background Noise Calibration Card
        Card(modifier = Modifier.fillMaxWidth()) {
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

                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(32.dp)
                            .clip(RoundedCornerShape(8.dp))
                    ) {
                        Canvas(modifier = Modifier.fillMaxSize()) {
                            drawRect(color = Color.Gray.copy(alpha = 0.25f))
                            drawRect(
                                color = if (isAboveThreshold) Color(0xFF4CAF50) else Color(0xFF2196F3),
                                size = size.copy(width = size.width * currentLevel)
                            )
                            val markerX = size.width * threshold
                            drawLine(
                                color = Color(0xFFD32F2F),
                                start = Offset(markerX, 0f),
                                end = Offset(markerX, size.height),
                                strokeWidth = 4.dp.toPx()
                            )
                        }
                    }

                    Slider(
                        value = threshold,
                        onValueChange = { AudioSettings.setNoiseThreshold(context, it) },
                        valueRange = 0f..1f
                    )

                    Text(
                        text = "Threshold: ${(threshold * 100).toInt()}%",
                        style = MaterialTheme.typography.labelMedium
                    )
                }
            }
        }

        // 2. Pitch Stability Card
        Card(modifier = Modifier.fillMaxWidth()) {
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

        // 3. Live Detected Note Readout Card
        Card(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Live Detected Note Readout",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = "Test your piano by displaying each detected note in real time.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = liveReadoutEnabled,
                        onCheckedChange = { enabled ->
                            AudioSettings.setLiveReadoutEnabled(context, enabled)
                            if (!enabled) {
                                lastDetectedNote = null
                                lastDetectedFreq = null
                            }
                        }
                    )
                }

                if (liveReadoutEnabled) {
                    if (!hasMicPermission) {
                        Button(
                            onClick = onRequestPermission,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("Enable Microphone for Readout")
                        }
                    } else {
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.secondaryContainer
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(16.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column {
                                    Text(
                                        text = "DETECTED NOTE",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSecondaryContainer
                                    )
                                    Text(
                                        text = lastDetectedNote?.let {
                                            "${it.name} (0x${it.hexCode})"
                                        } ?: "Play a key...",
                                        style = MaterialTheme.typography.headlineSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onSecondaryContainer
                                    )
                                    if (lastDetectedFreq != null) {
                                        Text(
                                            text = String.format(Locale.US, "%.1f Hz", lastDetectedFreq),
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSecondaryContainer
                                        )
                                    }
                                }

                                if (lastDetectedNote != null) {
                                    TextButton(onClick = {
                                        lastDetectedNote = null
                                        lastDetectedFreq = null
                                    }) {
                                        Text("Clear")
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // 4. Remap Note Library Card
        Card(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Remap Note Library",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = if (customRubric.isEmpty()) "Standard" else "${customRubric.size} Keys Custom",
                        style = MaterialTheme.typography.labelLarge,
                        color = if (customRubric.isEmpty()) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.Bold
                    )
                }

                Text(
                    text = "Play a set of keys on your instrument to rebuild the pitch rubric if your piano is detuned or transposed.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                if (!hasMicPermission) {
                    Button(
                        onClick = onRequestPermission,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Enable Microphone to Remap")
                    }
                } else if (isRemapping) {
                    val targetNote = targetRemapNotes.getOrNull(remapStepIndex)
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.primaryContainer
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = "Step ${remapStepIndex + 1} of ${targetRemapNotes.size}",
                                style = MaterialTheme.typography.labelMedium
                            )
                            Text(
                                text = "Play key: ${targetNote?.name ?: ""} (0x${targetNote?.hexCode ?: ""})",
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold
                            )
                            LinearProgressIndicator(
                                progress = { (remapStepIndex.toFloat() / targetRemapNotes.size.coerceAtLeast(1)) },
                                modifier = Modifier.fillMaxWidth()
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.End
                            ) {
                                TextButton(onClick = {
                                    isRemapping = false
                                    remapStepIndex = 0
                                    recordedRubric = emptyMap()
                                }) {
                                    Text("Cancel")
                                }
                            }
                        }
                    }
                } else {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        FilterChip(
                            selected = remapKeyCount == 4,
                            onClick = { remapKeyCount = 4 },
                            label = { Text("4 Keys (C3–C5)") }
                        )
                        FilterChip(
                            selected = remapKeyCount == 8,
                            onClick = { remapKeyCount = 8 },
                            label = { Text("8 Keys (C4–C5)") }
                        )
                    }

                    if (remapStatusMessage != null) {
                        Text(
                            text = remapStatusMessage!!,
                            style = MaterialTheme.typography.bodySmall,
                            color = Color(0xFF2E7D32),
                            fontWeight = FontWeight.SemiBold
                        )
                    }

                    OutlinedButton(
                        onClick = {
                            recordedRubric = emptyMap()
                            remapStepIndex = 0
                            remapStatusMessage = null
                            isRemapping = true
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Start Library Remap")
                    }
                }
            }
        }

        // 5. Restore to Default Button
        OutlinedButton(
            onClick = { showResetDialog = true },
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp),
            colors = ButtonDefaults.outlinedButtonColors(
                contentColor = MaterialTheme.colorScheme.error
            )
        ) {
            Text("Restore to Default")
        }

        Button(
            onClick = onBack,
            modifier = Modifier
                .fillMaxWidth()
                .height(52.dp)
        ) {
            Text("Done")
        }
    }

    if (showResetDialog) {
        AlertDialog(
            onDismissRequest = { showResetDialog = false },
            title = { Text("Restore Default Settings?") },
            text = {
                Text("This will reset the background noise threshold, pitch stability, live readout toggle, and clear any custom remapped note library.")
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        AudioSettings.resetAllToDefaults(context)
                        lastDetectedNote = null
                        lastDetectedFreq = null
                        isRemapping = false
                        remapStepIndex = 0
                        recordedRubric = emptyMap()
                        remapStatusMessage = null
                        showResetDialog = false
                    }
                ) {
                    Text("Restore", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { showResetDialog = false }) {
                    Text("Cancel")
                }
            }
        )
    }
}
