package com.example.pianotrainer.audio

import android.annotation.SuppressLint
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import com.example.pianotrainer.model.MusicalNote
import com.example.pianotrainer.model.NoteLibrary
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import kotlin.math.sqrt

class PitchListener {
    private val sampleRate = 44100
    private val bufferSize = 4096 // ~93ms window, accurate down to ~50Hz

    @SuppressLint("MissingPermission")
    suspend fun startListening(onNoteDetected: (MusicalNote) -> Unit) = withContext(Dispatchers.Default) {
        val minBuf = AudioRecord.getMinBufferSize(
            sampleRate,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        )
        val record = AudioRecord(
            MediaRecorder.AudioSource.MIC,
            sampleRate,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT,
            maxOf(minBuf, bufferSize * 2)
        )

        val buffer = ShortArray(bufferSize)
        record.startRecording()

        var lastDetectedMidi: Int? = null
        var consecutiveFrames = 0
        var silenceFrames = 0

        try {
            while (isActive) {
                val read = record.read(buffer, 0, bufferSize)
                if (read > 0) {
                    val freq = detectPitchAutocorrelation(buffer, read, sampleRate)
                    val note = freq?.let { NoteLibrary.frequencyToNote(it) }

                    if (note != null) {
                        silenceFrames = 0
                        if (note.midiNumber == lastDetectedMidi) {
                            consecutiveFrames++
                            // Require 2 consistent frames (~180ms) to confirm a clean piano strike
                            if (consecutiveFrames == 2) {
                                withContext(Dispatchers.Main) {
                                    onNoteDetected(note)
                                }
                            }
                        } else {
                            lastDetectedMidi = note.midiNumber
                            consecutiveFrames = 1
                        }
                    } else {
                        silenceFrames++
                        // Reset note lock once the piano note decays into silence
                        if (silenceFrames > 3) {
                            lastDetectedMidi = null
                            consecutiveFrames = 0
                        }
                    }
                }
            }
        } finally {
            record.stop()
            record.release()
        }
    }

    private fun detectPitchAutocorrelation(buffer: ShortArray, length: Int, sampleRate: Int): Double? {
        // 1. Check volume threshold (RMS) to ignore background room noise
        var sumSquares = 0.0
        for (i in 0 until length) {
            val sample = buffer[i] / 32768.0
            sumSquares += sample * sample
        }
        val rms = sqrt(sumSquares / length)
        if (rms < 0.025) return null // Too quiet

        // 2. Normalized Square Difference Function (NSDF) for fundamental frequency
        val minLag = sampleRate / 1200 // Max ~1200 Hz (D6)
        val maxLag = sampleRate / 65   // Min ~65 Hz (C2)
        var bestLag = -1
        var maxCorrelation = 0.0

        for (lag in minLag..minOf(maxLag, length / 2)) {
            var acf = 0.0
            var divisor = 0.0
            for (i in 0 until length - lag) {
                val s1 = buffer[i] / 32768.0
                val s2 = buffer[i + lag] / 32768.0
                acf += s1 * s2
                divisor += s1 * s1 + s2 * s2
            }
            val nsdf = if (divisor > 0) (2.0 * acf) / divisor else 0.0
            if (nsdf > maxCorrelation) {
                maxCorrelation = nsdf
                bestLag = lag
            }
        }

        // Confidence check: piano tones have strong periodic correlation (> 0.75)
        return if (maxCorrelation > 0.75 && bestLag > 0) {
            sampleRate.toDouble() / bestLag
        } else {
            null
        }
    }
}
