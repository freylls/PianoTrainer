package com.example.pianotrainer.ui

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.pianotrainer.audio.PitchListener
import com.example.pianotrainer.model.MusicalNote
import com.example.pianotrainer.model.NoteLibrary

@Composable
fun HexSongScreen(hasMicPermission: Boolean) {
    val context = LocalContext.current
    var songNotes by remember {
        // Default sample song: Twinkle Twinkle Little Star in Hex
        mutableStateOf(NoteLibrary.parseHexSong("3C 3C 43 43 45 45 43 41 41 40 40 3E 3E 3C"))
    }
    var songTitle by remember { mutableStateOf("Sample: Twinkle Twinkle (Hex)") }
    var currentIndex by remember { mutableIntStateOf(0) }
    var statusMessage by remember { mutableStateOf("Play the highlighted note") }
    var noteColor by remember { mutableStateOf(Color.Black) }

    val filePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri: Uri? ->
        uri?.let {
            val text = context.contentResolver.openInputStream(it)?.bufferedReader()?.use { r -> r.readText() } ?: ""
            val parsed = NoteLibrary.parseHexSong(text)
            if (parsed.isNotEmpty()) {
                songNotes = parsed
                songTitle = uri.lastPathSegment ?: "Uploaded Song"
                currentIndex = 0
                noteColor = Color.Black
                statusMessage = "Loaded ${parsed.size} notes. Play the first note!"
            } else {
                statusMessage = "No valid hex notes found in file."
            }
        }
    }

    val pitchListener = remember { PitchListener() }

    LaunchedEffect(hasMicPermission, songNotes) {
        if (hasMicPermission && songNotes.isNotEmpty()) {
            pitchListener.startListening { playedNote ->
                if (currentIndex >= songNotes.size) return@startListening

                val expectedNote = songNotes[currentIndex]
                if (playedNote.midiNumber == expectedNote.midiNumber) {
                    noteColor = Color(0xFF2E7D32)
                    if (currentIndex + 1 >= songNotes.size) {
                        currentIndex++
                        statusMessage = "Song Complete! Tap Restart to play again."
                    } else {
                        currentIndex++
                        noteColor = Color.Black
                        statusMessage = "Correct! Next note: ${songNotes[currentIndex].name} (0x${songNotes[currentIndex].hexCode})"
                    }
                } else {
                    // Wrong note -> Reset song back to the first note (index 0)
                    currentIndex = 0
                    noteColor = Color(0xFFC62828)
                    statusMessage = "Played ${playedNote.name} (0x${playedNote.hexCode}). Wrong note — song reset to start!"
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
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(songTitle, fontWeight = FontWeight.Bold)
                Text("Progress: $currentIndex / ${songNotes.size} notes")
            }
            Button(onClick = { filePickerLauncher.launch("text/plain") }) {
                Text("Upload .txt")
            }
        }

        val targetNote: MusicalNote? = songNotes.getOrNull(currentIndex)
        SheetMusicCanvas(note = targetNote, highlightColor = noteColor)

        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            if (targetNote != null) {
                Text(
                    text = "Target: ${targetNote.name}  |  Hex: 0x${targetNote.hexCode}",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
            }
            Spacer(modifier = Modifier.height(6.dp))
            Text(text = statusMessage, color = if (noteColor == Color(0xFFC62828)) Color(0xFFC62828) else Color.Unspecified)
            Spacer(modifier = Modifier.height(12.dp))
            OutlinedButton(onClick = {
                currentIndex = 0
                noteColor = Color.Black
                statusMessage = "Song restarted."
            }) {
                Text("Restart Song")
            }
        }
    }
}
