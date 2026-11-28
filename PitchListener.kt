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
    private const val KEY_STABILITY_FRAMES = "stability_frames"

    // Normalized 0.0f..1.0f (-60 dBFS to 0 dBFS). Default 0.45f
    private val _noiseThreshold = MutableStateFlow(0.45f)
    val noiseThreshold: StateFlow<Float> = _noiseThreshold.asStateFlow()

    // Number of consecutive matching frames (~93ms each) required to trigger a note
    private val _stabilityFrames = MutableStateFlow(3)
    val stabilityFrames: StateFlow<Int> = _stabilityFrames.asStateFlow()

    fun init(context: Context) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        _noiseThreshold.value = prefs.getFloat(KEY_NOISE_THRESHOLD, 0.45f)
        _stabilityFrames.value = prefs.getInt(KEY_STABILITY_FRAMES, 3).coerceIn(2, 5)
    }

    fun setNoiseThreshold(context: Context, value: Float) {
        val clamped = value.coerceIn(0f, 1f)
        _noiseThreshold.value = clamped
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putFloat(KEY_NOISE_THRESHOLD, clamped)
            .apply()
    }

    fun setStabilityFrames(context: Context, frames: Int) {
        val clamped = frames.coerceIn(2, 5)
        _stabilityFrames.value = clamped
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putInt(KEY_STABILITY_FRAMES, clamped)
            .apply()
    }

    fun thresholdToRms(normalized: Float): Double {
        val db = (normalized.coerceIn(0f, 1f) * 60.0) - 60.0
        return 10.0.pow(db / 20.0)
    }

    fun rmsToNormalized(rms: Double): Float {
        if (rms <= 0.001) return 0f
        val db = 20.0 * log10(rms)
        return ((db + 60.0) / 60.0).toFloat().coerceIn(0f, 1f)
    }
}

class PitchListener {
    private val sampleRate = 44100
    private val bufferSize = 4096 // ~93ms window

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

        var candidateMidi: Int? = null
        var confirmedMidi: Int? = null
        var consecutiveFrames = 0
        var silenceFrames = 0

        try {
            while (isActive) {
                val read = record.read(buffer, 0, bufferSize)
                if (read > 0) {
                    val freq = detectPitchStable(buffer, read, sampleRate)
                    val note = freq?.let { NoteLibrary.frequencyToNote(it) }
                    val requiredFrames = AudioSettings.stabilityFrames.value

                    if (note != null) {
                        silenceFrames = 0
                        if (note.midiNumber == candidateMidi) {
                            consecutiveFrames++
                            // Trigger once when stability threshold is reached
                            if (consecutiveFrames == requiredFrames && note.midiNumber != confirmedMidi) {
                                confirmedMidi = note.midiNumber
                                withContext(Dispatchers.Main) {
                                    onNoteDetected(note)
                                }
                            }
                        } else {
                            // Pitch shifted: restart stability counter for the new candidate
                            candidateMidi = note.midiNumber
                            consecutiveFrames = 1
                        }
                    } else {
                        silenceFrames++
                        // Allow 1 brief dropped frame without losing lock; reset after 3 quiet frames
                        if (silenceFrames > 3) {
                            candidateMidi = null
                            confirmedMidi = null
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

    private fun detectPitchStable(buffer: ShortArray, length: Int, sampleRate: Int): Double? {
        // 1. Noise gate check
        var sumSquares = 0.0
        for (i in 0 until length) {
            val sample = buffer[i] / 32768.0
            sumSquares += sample * sample
        }
        val rms = sqrt(sumSquares / length)
        _currentLevel.value = AudioSettings.rmsToNormalized(rms)

        val minRms = AudioSettings.thresholdToRms(AudioSettings.noiseThreshold.value)
        if (rms < minRms) return null

        // 2. Normalized Square Difference Function (NSDF)
        val minLag = sampleRate / 1200 // ~1200 Hz (D6)
        val maxLag = sampleRate / 65   // ~65 Hz (C2)
        val upperLag = minOf(maxLag, length / 2)
        val nsdfValues = DoubleArray(upperLag + 1)

        var globalMax = 0.0
        for (lag in minLag..upperLag) {
            var acf = 0.0
            var divisor = 0.0
            for (i in 0 until length - lag) {
                val s1 = buffer[i] / 32768.0
                val s2 = buffer[i + lag] / 32768.0
                acf += s1 * s2
                divisor += s1 * s1 + s2 * s2
            }
            val nsdf = if (divisor > 0) (2.0 * acf) / divisor else 0.0
            nsdfValues[lag] = nsdf
            if (nsdf > globalMax) {
                globalMax = nsdf
            }
        }

        // Reject non-harmonic sounds (speech, bumps, rustling)
        if (globalMax < 0.82) return null

        // 3. First-peak selection (McLeod method) to prevent octave-down jumps
        val peakThreshold = globalMax * 0.85
        var bestLag = -1
        for (lag in (minLag + 1) until upperLag) {
            val prev = nsdfValues[lag - 1]
            val curr = nsdfValues[lag]
            val next = nsdfValues[lag + 1]
            if (curr >= peakThreshold && curr >= prev && curr >= next) {
                bestLag = lag
                break
            }
        }

        if (bestLag <= 0) return null

        // 4. Parabolic interpolation for sub-sample frequency precision
        val refinedLag = if (bestLag in (minLag + 1) until upperLag) {
            val y1 = nsdfValues[bestLag - 1]
            val y2 = nsdfValues[bestLag]
            val y3 = nsdfValues[bestLag + 1]
            val denom = 2.0 * (2.0 * y2 - y1 - y3)
            if (denom != 0.0) bestLag + (y1 - y3) / denom else bestLag.toDouble()
        } else {
            bestLag.toDouble()
        }

        return sampleRate.toDouble() / refinedLag
    }
}
