package com.example.pianotrainer.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.pianotrainer.model.NoteLibrary
import java.util.Locale

@Composable
fun LibraryScreen() {
    var searchQuery by remember { mutableStateOf("") }
    val filteredNotes = remember(searchQuery) {
        NoteLibrary.allNotes.filter {
            it.name.contains(searchQuery, ignoreCase = true) ||
            it.hexCode.contains(searchQuery, ignoreCase = true)
        }
    }

    Column(modifier = Modifier.fillMaxSize().padding(16.dp)) {
        OutlinedTextField(
            value = searchQuery,
            onValueChange = { searchQuery = it },
            label = { Text("Search Note (e.g., C4) or Hex (e.g., 3C)") },
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(modifier = Modifier.height(12.dp))

        Row(modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
            Text("Note", modifier = Modifier.weight(1f), fontWeight = FontWeight.Bold)
            Text("Hex Code", modifier = Modifier.weight(1f), fontWeight = FontWeight.Bold)
            Text("MIDI #", modifier = Modifier.weight(1f), fontWeight = FontWeight.Bold)
            Text("Freq (Hz)", modifier = Modifier.weight(1f), fontWeight = FontWeight.Bold)
        }
        HorizontalDivider()

        LazyColumn(modifier = Modifier.fillMaxSize()) {
            items(filteredNotes) { note ->
                Row(modifier = Modifier.fillMaxWidth().padding(vertical = 10.dp)) {
                    Text(note.name, modifier = Modifier.weight(1f), fontWeight = FontWeight.SemiBold)
                    Text("0x${note.hexCode}", modifier = Modifier.weight(1f), fontFamily = FontFamily.Monospace)
                    Text("${note.midiNumber}", modifier = Modifier.weight(1f))
                    Text(String.format(Locale.US, "%.1f", note.frequencyHz), modifier = Modifier.weight(1f))
                }
                HorizontalDivider(thickness = 0.5.dp)
            }
        }
    }
}
