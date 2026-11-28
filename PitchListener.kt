package com.example.pianotrainer.audio

import android.annotation.SuppressLint
import android.content.Context
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import com.example.pianotrainer.model.MusicalNote
import com.example.pianotrainer.model.NoteLibrary
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.sqrt

object AudioSettings {
    private const val PREFS_NAME = "piano_trainer_audio_prefs"
    private const val KEY_NOISE_THRESHOLD = "noise_threshold"

    // Normalized 0.0f..1.0f (-60 dBFS to 0 dBFS). Default 0.45f (~ -33 dBFS)
    private val _noiseThreshold = MutableStateFlow(0.45f)
    val noiseThreshold: StateFlow<Float> = _noiseThreshold.asStateFlow()

    fun init(context: Context) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        _noiseThreshold.value = prefs.getFloat(KEY_NOISE_THRESHOLD, 0.45f)
    }

    fun setNoiseThreshold(context: Context, value: Float) {
        val clamped = value.coerceIn(0f, 1f)
        _noiseThreshold.value = clamped
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putFloat(KEY_NOISE_THRESHOLD, clamped)
            .apply()
    }

    // Converts normalized 0..1 threshold into linear RMS amplitude (0..1)
    fun thresholdToRms(normalized: Float): Double {
        val db = (normalized.coerceIn(0f, 1f) * 60.0) - 60.0
        return 10.0.pow(db / 20.0)
    }

    // Converts linear RMS amplitude (0..1) into normalized 0..1 bar level
    fun rmsToNormalized(rms: Double): Float {
        if (rms <= 0.001) return 0f
        val db = 20.0 * log10(rms)
        return ((db + 60.0) / 60.0).toFloat().coerceIn(0f, 1f)
    }
}

class PitchListener {
    private val sampleRate = 44100
    private val bufferSize = 4096 // ~93ms window, accurate down to ~50Hz

    private val _currentLevel = MutableStateFlow(0f)
    val currentLevel: StateFlow<Float> = _currentLevel.asStateFlow()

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
            _currentLevel.value = 0f
            record.stop()
            record.release()
        }
    }

    private fun detectPitchAutocorrelation(buffer: ShortArray, length: Int, sampleRate: Int): Double? {
        // 1. Measure RMS volume and update live level meter
        var sumSquares = 0.0
        for (i in 0 until length) {
            val sample = buffer[i] / 32768.0
            sumSquares += sample * sample
        }
        val rms = sqrt(sumSquares / length)
        _currentLevel.value = AudioSettings.rmsToNormalized(rms)

        // Ignore audio below the calibrated noise threshold
        val minRms = AudioSettings.thresholdToRms(AudioSettings.noiseThreshold.value)
        if (rms < minRms) return null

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
