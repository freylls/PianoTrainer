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
import kotlin.math.abs
import kotlin.math.ln
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sqrt

object AudioSettings {
    private const val PREFS_NAME = "piano_trainer_audio_prefs"
    private const val KEY_NOISE_THRESHOLD = "noise_threshold"
    private const val KEY_STABILITY_FRAMES = "stability_frames"
    private const val KEY_LIVE_READOUT = "live_readout_enabled"
    private const val KEY_CUSTOM_RUBRIC = "custom_library_rubric"

    const val DEFAULT_THRESHOLD = 0.45f
    const val DEFAULT_STABILITY = 3

    private val _noiseThreshold = MutableStateFlow(DEFAULT_THRESHOLD)
    val noiseThreshold: StateFlow<Float> = _noiseThreshold.asStateFlow()

    private val _stabilityFrames = MutableStateFlow(DEFAULT_STABILITY)
    val stabilityFrames: StateFlow<Int> = _stabilityFrames.asStateFlow()

    private val _liveReadoutEnabled = MutableStateFlow(false)
    val liveReadoutEnabled: StateFlow<Boolean> = _liveReadoutEnabled.asStateFlow()

    // Maps MIDI number -> calibrated frequency in Hz
    private val _customRubric = MutableStateFlow<Map<Int, Double>>(emptyMap())
    val customRubric: StateFlow<Map<Int, Double>> = _customRubric.asStateFlow()

    fun init(context: Context) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        _noiseThreshold.value = prefs.getFloat(KEY_NOISE_THRESHOLD, DEFAULT_THRESHOLD)
        _stabilityFrames.value = prefs.getInt(KEY_STABILITY_FRAMES, DEFAULT_STABILITY).coerceIn(2, 5)
        _liveReadoutEnabled.value = prefs.getBoolean(KEY_LIVE_READOUT, false)
        _customRubric.value = parseRubric(prefs.getString(KEY_CUSTOM_RUBRIC, "") ?: "")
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

    fun setLiveReadoutEnabled(context: Context, enabled: Boolean) {
        _liveReadoutEnabled.value = enabled
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_LIVE_READOUT, enabled)
            .apply()
    }

    fun saveCustomRubric(context: Context, rubric: Map<Int, Double>) {
        _customRubric.value = rubric.toSortedMap()
        val serialized = rubric.entries.joinToString(";") { "${it.key}:${it.value}" }
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_CUSTOM_RUBRIC, serialized)
            .apply()
    }

    fun resetAllToDefaults(context: Context) {
        _noiseThreshold.value = DEFAULT_THRESHOLD
        _stabilityFrames.value = DEFAULT_STABILITY
        _liveReadoutEnabled.value = false
        _customRubric.value = emptyMap()

        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .clear()
            .apply()
    }

    /**
     * Resolves a detected frequency using the custom remapped rubric if present,
     * otherwise falls back to the standard NoteLibrary mapping.
     */
    fun resolveNote(freqHz: Double): MusicalNote? {
        val rubric = _customRubric.value
        if (rubric.isEmpty()) {
            return NoteLibrary.frequencyToNote(freqHz)
        }

        val sortedAnchors = rubric.entries.sortedBy { it.value }
        if (sortedAnchors.size == 1) {
            val anchor = sortedAnchors.first()
            val semitoneOffset = (12.0 * ln(freqHz / anchor.value) / ln(2.0)).roundToInt()
            val targetMidi = anchor.key + semitoneOffset
            return NoteLibrary.allNotes.find { it.midiNumber == targetMidi }
                ?: NoteLibrary.frequencyToNote(freqHz)
        }

        // Interpolate/extrapolate MIDI number across calibrated anchor keys in log-frequency space
        val lower = sortedAnchors.lastOrNull { it.value <= freqHz } ?: sortedAnchors.first()
        val upper = sortedAnchors.firstOrNull { it.value > freqHz } ?: sortedAnchors.last()

        val estimatedMidi = if (lower.key == upper.key || lower.value == upper.value) {
            lower.key + (12.0 * ln(freqHz / lower.value) / ln(2.0)).roundToInt()
        } else {
            val logSpan = ln(upper.value / lower.value)
            val ratio = ln(freqHz / lower.value) / logSpan
            (lower.key + ratio * (upper.key - lower.key)).roundToInt()
        }

        return NoteLibrary.allNotes.minByOrNull { abs(it.midiNumber - estimatedMidi) }
            ?.takeIf { abs(it.midiNumber - estimatedMidi) <= 1 }
    }

    private fun parseRubric(raw: String): Map<Int, Double> {
        if (raw.isBlank()) return emptyMap()
        return raw.split(";").mapNotNull { entry ->
            val parts = entry.split(":")
            if (parts.size == 2) {
                val midi = parts[0].toIntOrNull()
                val freq = parts[1].toDoubleOrNull()
                if (midi != null && freq != null && freq > 0.0) midi to freq else null
            } else {
                null
            }
        }.toMap()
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

    /**
     * Standard note listener used by QuizScreen, HexSongScreen, and Live Readout.
     */
    suspend fun startListening(onNoteDetected: (MusicalNote) -> Unit) {
        startListeningDetailed { note, _ ->
            if (note != null) {
                onNoteDetected(note)
            }
        }
    }

    /**
     * Detailed listener providing both the resolved MusicalNote and raw frequency in Hz
     * (used by SettingsScreen for Live Readout and Library Remapping).
     */
    @SuppressLint("MissingPermission")
    suspend fun startListeningDetailed(
        onFrameConfirmed: (note: MusicalNote?, rawFreqHz: Double) -> Unit
    ) = withContext(Dispatchers.Default) {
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

        var candidateSemitone: Int? = null
        var confirmedSemitone: Int? = null
        var consecutiveFrames = 0
        var silenceFrames = 0

        try {
            while (isActive) {
                val read = record.read(buffer, 0, bufferSize)
                if (read > 0) {
                    val freq = detectPitchStable(buffer, read, sampleRate)
                    val requiredFrames = AudioSettings.stabilityFrames.value

                    if (freq != null) {
                        silenceFrames = 0
                        // Quantize raw frequency to nearest semitone index for stability tracking
                        val rawSemitone = (69.0 + 12.0 * (ln(freq / 440.0) / ln(2.0))).roundToInt()

                        if (rawSemitone == candidateSemitone) {
                            consecutiveFrames++
                            if (consecutiveFrames == requiredFrames && rawSemitone != confirmedSemitone) {
                                confirmedSemitone = rawSemitone
                                val resolvedNote = AudioSettings.resolveNote(freq)
                                withContext(Dispatchers.Main) {
                                    onFrameConfirmed(resolvedNote, freq)
                                }
                            }
                        } else {
                            candidateSemitone = rawSemitone
                            consecutiveFrames = 1
                        }
                    } else {
                        silenceFrames++
                        if (silenceFrames > 3) {
                            candidateSemitone = null
                            confirmedSemitone = null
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
        var sumSquares = 0.0
        for (i in 0 until length) {
            val sample = buffer[i] / 32768.0
            sumSquares += sample * sample
        }
        val rms = sqrt(sumSquares / length)
        _currentLevel.value = AudioSettings.rmsToNormalized(rms)

        val minRms = AudioSettings.thresholdToRms(AudioSettings.noiseThreshold.value)
        if (rms < minRms) return null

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

        if (globalMax < 0.82) return null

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
