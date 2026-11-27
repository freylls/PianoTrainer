package com.example.pianotrainer.model

import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.roundToInt

data class MusicalNote(
    val midiNumber: Int,
    val name: String,          // e.g., "C4", "F#4"
    val hexCode: String,       // e.g., "3C"
    val frequencyHz: Double,
    val staffStepFromC4: Int,  // Diatonic steps from Middle C (C4 = 0, D4 = 1, B3 = -1)
    val isSharp: Boolean
)

object NoteLibrary {
    private val noteNames = listOf("C", "C#", "D", "D#", "E", "F", "F#", "G", "G#", "A", "A#", "B")
    // Maps semitone index (0..11) to diatonic step within an octave (0..6)
    private val semitoneToDiatonic = listOf(0, 0, 1, 1, 2, 3, 3, 4, 4, 5, 5, 6)

    // Full 88-key piano range: A0 (MIDI 21 / 0x15) to C8 (MIDI 108 / 0x6C)
    val allNotes: List<MusicalNote> = (21..108).map { midi ->
        val octave = (midi / 12) - 1
        val semitone = midi % 12
        val name = "${noteNames[semitone]}$octave"
        val hex = midi.toString(16).uppercase().padStart(2, '0')
        val freq = 440.0 * 2.0.pow((midi - 69) / 12.0)

        val diatonicOctaveDiff = (octave - 4) * 7
        val staffStep = diatonicOctaveDiff + semitoneToDiatonic[semitone]

        MusicalNote(
            midiNumber = midi,
            name = name,
            hexCode = hex,
            frequencyHz = freq,
            staffStepFromC4 = staffStep,
            isSharp = noteNames[semitone].contains("#")
        )
    }

    // Quiz range: C3 (0x30) to C6 (0x54) for comfortable treble/bass clef reading
    val quizNotes: List<MusicalNote> = allNotes.filter { it.midiNumber in 48..84 }

    private val hexMap = allNotes.associateBy { it.hexCode }
    private val midiMap = allNotes.associateBy { it.midiNumber }

    fun fromHex(hex: String): MusicalNote? {
        val cleanHex = hex.trim().removePrefix("0x").removePrefix("0X").uppercase()
        return hexMap[cleanHex]
    }

    fun frequencyToNote(frequency: Double): MusicalNote? {
        if (frequency < 27.0 || frequency > 4200.0) return null
        val midi = (69 + 12 * (ln(frequency / 440.0) / ln(2.0))).roundToInt()
        return midiMap[midi]
    }

    /**
     * Parses a text file containing space, comma, or newline-separated hex codes.
     * Example file content: "3C 3C 43 43 45 45 43" (Twinkle Twinkle Little Star)
     */
    fun parseHexSong(rawText: String): List<MusicalNote> {
        return rawText
            .split(Regex("[\\s,;]+"))
            .filter { it.isNotBlank() }
            .mapNotNull { fromHex(it) }
    }
}
