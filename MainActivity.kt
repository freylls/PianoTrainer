package com.example.pianotrainer

import android.Manifest
import android.content.pm.PackageManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import com.example.pianotrainer.audio.AudioSettings
import com.example.pianotrainer.ui.HexSongScreen
import com.example.pianotrainer.ui.HomeScreen
import com.example.pianotrainer.ui.LibraryScreen
import com.example.pianotrainer.ui.QuizScreen
import com.example.pianotrainer.ui.SettingsScreen

enum class AppScreen(val title: String) {
    HOME("PianoTrainer"),
    QUIZ("Note Quiz"),
    HEX_SONG("Hex Song Practice"),
    LIBRARY("Note Library"),
    SETTINGS("Settings")
}

class MainActivity : ComponentActivity() {
    @OptIn(ExperimentalMaterial3Api::class)
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        AudioSettings.init(this)

        setContent {
            MaterialTheme {
                val context = LocalContext.current
                var hasMicPermission by remember {
                    mutableStateOf(
                        ContextCompat.checkSelfPermission(
                            context,
                            Manifest.permission.RECORD_AUDIO
                        ) == PackageManager.PERMISSION_GRANTED
                    )
                }

                val permissionLauncher = rememberLauncherForActivityResult(
                    contract = ActivityResultContracts.RequestPermission()
                ) { granted ->
                    hasMicPermission = granted
                }

                var currentScreen by remember { mutableStateOf(AppScreen.HOME) }

                BackHandler(enabled = currentScreen != AppScreen.HOME) {
                    currentScreen = AppScreen.HOME
                }

                Scaffold(
                    topBar = {
                        if (currentScreen != AppScreen.HOME) {
                            TopAppBar(
                                title = { Text(currentScreen.title) },
                                navigationIcon = {
                                    IconButton(onClick = { currentScreen = AppScreen.HOME }) {
                                        Icon(
                                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                            contentDescription = "Back to Home"
                                        )
                                    }
                                }
                            )
                        }
                    }
                ) { innerPadding ->
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(innerPadding)
                    ) {
                        when (currentScreen) {
                            AppScreen.HOME -> HomeScreen(
                                onStartQuiz = {
                                    if (!hasMicPermission) {
                                        permissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                    }
                                    currentScreen = AppScreen.QUIZ
                                },
                                onOpenHexSong = {
                                    if (!hasMicPermission) {
                                        permissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                    }
                                    currentScreen = AppScreen.HEX_SONG
                                },
                                onOpenLibrary = { currentScreen = AppScreen.LIBRARY },
                                onOpenSettings = {
                                    if (!hasMicPermission) {
                                        permissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                    }
                                    currentScreen = AppScreen.SETTINGS
                                }
                            )

                            AppScreen.QUIZ -> QuizScreen(
                                hasMicPermission = hasMicPermission,
                                onRequestPermission = {
                                    permissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                }
                            )

                            AppScreen.HEX_SONG -> HexSongScreen(
                                hasMicPermission = hasMicPermission
                            )

                            AppScreen.LIBRARY -> LibraryScreen()

                            AppScreen.SETTINGS -> SettingsScreen(
                                hasMicPermission = hasMicPermission,
                                onRequestPermission = {
                                    permissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                },
                                onBack = { currentScreen = AppScreen.HOME }
                            )
                        }
                    }
                }
            }
        }
    }
}
