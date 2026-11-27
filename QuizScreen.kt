package com.example.pianotrainer.ui

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.pianotrainer.audio.PitchListener
import com.example.pianotrainer.model.MusicalNote
import com.example.pianotrainer.model.NoteLibrary
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun QuizScreen(hasMicPermission: Boolean, onRequestPermission: () -> Unit) {
    var currentNote by remember { mutableStateOf(NoteLibrary.quizNotes.random()) }
    var score by remember { mutableIntStateOf(0) }
    var lastHeard by remember { mutableStateOf<String?>(null) }
    var feedbackColor by remember { mutableStateOf(Color.Black) }
    var isTransitioning by remember { mutableStateOf(false) }

    val scope = rememberCoroutineScope()
    val pitchListener = remember { PitchListener() }

    LaunchedEffect(hasMicPermission) {
        if (hasMicPermission) {
            pitchListener.startListening { playedNote ->
                if (isTransitioning) return@startListening

                lastHeard = "${playedNote.name} (0x${playedNote.hexCode})"
                if (playedNote.midiNumber == currentNote.midiNumber) {
                    // Correct note played
                    score++
                    feedbackColor = Color(0xFF2E7D32) // Green
                    isTransitioning = true
                    scope.launch {
                        delay(450)
                        var nextNote: MusicalNote
                        do {
                            nextNote = NoteLibrary.quizNotes.random()
                        } while (nextNote.midiNumber == currentNote.midiNumber)
                        currentNote = nextNote
                        feedbackColor = Color.Black
                        isTransitioning = false
                    }
                } else {
                    // Wrong note played -> Reset score to 0
                    score = 0
                    feedbackColor = Color(0xFFC62828) // Red
                }
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text("CURRENT STREAK", style = MaterialTheme.typography.labelLarge)
                Text("$score", fontSize = 48.sp, fontWeight = FontWeight.Bold)
            }
        }

        if (!hasMicPermission) {
            Button(onClick = onRequestPermission) {
                Text("Enable Microphone to Listen to Piano")
            }
        } else {
            SheetMusicCanvas(note = currentNote, highlightColor = feedbackColor)
        }

        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = if (feedbackColor == Color(0xFFC62828)) "Wrong note! Streak reset to 0." else "Play the note shown above",
                color = if (feedbackColor == Color(0xFFC62828)) Color(0xFFC62828) else MaterialTheme.colorScheme.onSurface,
                fontWeight = FontWeight.SemiBold
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = "Last detected: ${lastHeard ?: "Listening..."}",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
