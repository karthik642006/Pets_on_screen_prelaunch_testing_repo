package com.petsonscreen.app.emote

import android.content.Context
import android.media.AudioAttributes
import android.media.SoundPool
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin
import kotlin.random.Random

/**
 * Synchronized emote audio player using SoundPool + background-generated PCM WAV cues
 * (or external asset WAV/OGG files when present), with mute/unmute, looping control,
 * and deterministic cleanup.
 */
class EmoteAudioPlayer(private val context: Context) {

    private val appContext = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private var soundPool: SoundPool? = null
    private val loadedSounds = mutableMapOf<EmoteSoundType, Int>()
    private val readySampleIds = mutableSetOf<Int>()
    private val activeStreams = mutableMapOf<String, Int>()
    private val triggeredCues = mutableSetOf<String>()
    private val stoppedCues = mutableSetOf<String>()
    private val tempFiles = mutableListOf<File>()

    @Volatile
    var isMuted: Boolean = false
        private set

    @Volatile
    private var prepared: Boolean = false

    fun prepareAsync(cues: List<AudioCueSpec>) {
        if (prepared) return
        val neededTypes = cues.map { it.soundType }.distinct()
        if (neededTypes.isEmpty()) {
            prepared = true
            return
        }
        scope.launch {
            runCatching {
                val attrs = AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_GAME)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build()
                val pool = SoundPool.Builder()
                    .setMaxStreams(6)
                    .setAudioAttributes(attrs)
                    .build()

                pool.setOnLoadCompleteListener { _, sampleId, status ->
                    if (status == 0) {
                        readySampleIds.add(sampleId)
                    }
                }
                soundPool = pool

                neededTypes.forEach { type ->
                    val customAsset = cues.firstOrNull { it.soundType == type }?.assetPath
                    val sampleId = loadAssetOrSynthesize(pool, type, customAsset)
                    if (sampleId != null) {
                        loadedSounds[type] = sampleId
                    }
                }
                prepared = true
            }
        }
    }

    fun updateTimeline(cues: List<AudioCueSpec>, elapsedMs: Long) {
        val pool = soundPool ?: return
        for (i in cues.indices) {
            val cue = cues[i]
            val endMs = cue.endMs
            if (endMs != null && elapsedMs >= endMs && stoppedCues.add(cue.id)) {
                activeStreams.remove(cue.id)?.let { streamId ->
                    runCatching { pool.stop(streamId) }
                }
            }
            if (elapsedMs >= cue.atMs && (endMs == null || elapsedMs < endMs) && triggeredCues.add(cue.id)) {
                val sampleId = loadedSounds[cue.soundType] ?: continue
                if (sampleId !in readySampleIds) continue
                val vol = if (isMuted) 0f else cue.volume
                val loopCount = if (cue.loop) -1 else 0
                val streamId = pool.play(sampleId, vol, vol, 1, loopCount, 1.0f)
                if (streamId != 0) {
                    activeStreams[cue.id] = streamId
                }
            }
        }
    }

    fun setMuted(muted: Boolean) {
        isMuted = muted
        val pool = soundPool ?: return
        val vol = if (muted) 0f else 0.85f
        activeStreams.values.forEach { streamId ->
            runCatching { pool.setVolume(streamId, vol, vol) }
        }
    }

    fun stopAndResetTimeline() {
        val pool = soundPool
        if (pool != null) {
            activeStreams.values.forEach { streamId ->
                runCatching { pool.stop(streamId) }
            }
        }
        activeStreams.clear()
        triggeredCues.clear()
        stoppedCues.clear()
    }

    fun release() {
        stopAndResetTimeline()
        runCatching { soundPool?.release() }
        soundPool = null
        loadedSounds.clear()
        readySampleIds.clear()
        tempFiles.forEach { runCatching { it.delete() } }
        tempFiles.clear()
        prepared = false
        scope.cancel()
    }

    private fun loadAssetOrSynthesize(
        pool: SoundPool,
        type: EmoteSoundType,
        assetPath: String?
    ): Int? {
        if (!assetPath.isNullOrBlank()) {
            val fromAsset = runCatching {
                appContext.assets.openFd(assetPath).use { afd ->
                    pool.load(afd, 1)
                }
            }.getOrNull()
            if (fromAsset != null && fromAsset > 0) return fromAsset
        }

        val pcm = synthesizePcmForCue(type)
        val wavFile = File(appContext.cacheDir, "emote_sfx_${type.name.lowercase()}.wav")
        writeWavFile(wavFile, pcm, SAMPLE_RATE)
        tempFiles.add(wavFile)
        return pool.load(wavFile.absolutePath, 1)
    }

    private fun synthesizePcmForCue(type: EmoteSoundType): ShortArray {
        return when (type) {
            EmoteSoundType.COMMAND_WHISTLE -> {
                // Crisp ascending command whistle (280 ms)
                val n = (SAMPLE_RATE * 0.28).toInt()
                ShortArray(n) { i ->
                    val t = i / SAMPLE_RATE.toFloat()
                    val freq = 720f + 560f * (t / 0.28f)
                    val env = sin(PI * t / 0.28).toFloat()
                    (sin(2.0 * PI * freq * t) * env * 12000).toInt().toShort()
                }
            }
            EmoteSoundType.HELI_ROTOR -> {
                // Smooth rhythmic chopper blade thump (500 ms seamless loop)
                val n = (SAMPLE_RATE * 0.5).toInt()
                val rnd = Random(11)
                ShortArray(n) { i ->
                    val t = i / SAMPLE_RATE.toFloat()
                    val bladePulse = (0.35 + 0.65 * sin(2.0 * PI * 14.0 * t).let { if (it > 0) it else 0.1 })
                    val sub = sin(2.0 * PI * 68.0 * t) * 0.6 + sin(2.0 * PI * 136.0 * t) * 0.25
                    val air = (rnd.nextFloat() * 2f - 1f) * 0.22
                    ((sub + air) * bladePulse * 11000).toInt().coerceIn(-32767, 32767).toShort()
                }
            }
            EmoteSoundType.HELI_LAND_THUD -> {
                // Deep damped landing thud (360 ms)
                val n = (SAMPLE_RATE * 0.36).toInt()
                ShortArray(n) { i ->
                    val t = i / SAMPLE_RATE.toFloat()
                    val freq = 110f * exp(-t * 6.5f) + 38f
                    val env = exp(-t * 9f)
                    (sin(2.0 * PI * freq * t) * env * 18000).toInt().toShort()
                }
            }
            EmoteSoundType.DOOR_CHIME -> {
                // Two-note luxury chime (420 ms)
                val n = (SAMPLE_RATE * 0.42).toInt()
                ShortArray(n) { i ->
                    val t = i / SAMPLE_RATE.toFloat()
                    val f = if (t < 0.16f) 880f else 1174.66f
                    val lt = if (t < 0.16f) t else t - 0.16f
                    val env = exp(-lt * 8f)
                    (sin(2.0 * PI * f * t) * env * 13000).toInt().toShort()
                }
            }
            EmoteSoundType.GIFT_SHIMMER -> {
                // Golden ascending shimmer arpeggio (600 ms)
                val n = (SAMPLE_RATE * 0.60).toInt()
                val notes = floatArrayOf(587.33f, 739.99f, 880f, 1174.66f)
                ShortArray(n) { i ->
                    val t = i / SAMPLE_RATE.toFloat()
                    var sum = 0.0
                    notes.forEachIndexed { idx, freq ->
                        val start = idx * 0.09f
                        if (t >= start) {
                            val lt = t - start
                            sum += sin(2.0 * PI * freq * lt) * exp(-lt * 6.5f)
                        }
                    }
                    (sum * 6500).toInt().coerceIn(-32767, 32767).toShort()
                }
            }
            EmoteSoundType.COIN_BURST -> {
                // Bright metallic coin cascade (650 ms)
                val n = (SAMPLE_RATE * 0.65).toInt()
                val hits = floatArrayOf(0f, 0.08f, 0.15f, 0.23f, 0.34f, 0.44f)
                val freqs = floatArrayOf(2093f, 2637f, 2349f, 2793f, 2637f, 3136f)
                ShortArray(n) { i ->
                    val t = i / SAMPLE_RATE.toFloat()
                    var sum = 0.0
                    for (h in hits.indices) {
                        val dt = t - hits[h]
                        if (dt >= 0f) {
                            sum += sin(2.0 * PI * freqs[h] * dt) * exp(-dt * 14f)
                        }
                    }
                    (sum * 7500).toInt().coerceIn(-32767, 32767).toShort()
                }
            }
            EmoteSoundType.VICTORY_FANFARE -> {
                // Royal major triad swell (900 ms)
                val n = (SAMPLE_RATE * 0.90).toInt()
                val chord = floatArrayOf(261.63f, 329.63f, 392.00f, 523.25f)
                ShortArray(n) { i ->
                    val t = i / SAMPLE_RATE.toFloat()
                    val attack = (t / 0.08f).coerceIn(0f, 1f)
                    val decay = exp(-t * 2.1f)
                    var sum = 0.0
                    for (f in chord) {
                        sum += sin(2.0 * PI * f * t)
                    }
                    (sum * attack * decay * 5200).toInt().coerceIn(-32767, 32767).toShort()
                }
            }
        }
    }

    private fun writeWavFile(file: File, pcm: ShortArray, sampleRate: Int) {
        val dataBytes = pcm.size * 2
        val header = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN).apply {
            put("RIFF".toByteArray())
            putInt(36 + dataBytes)
            put("WAVE".toByteArray())
            put("fmt ".toByteArray())
            putInt(16)
            putShort(1) // PCM
            putShort(1) // mono
            putInt(sampleRate)
            putInt(sampleRate * 2)
            putShort(2)
            putShort(16)
            put("data".toByteArray())
            putInt(dataBytes)
        }
        val body = ByteBuffer.allocate(dataBytes).order(ByteOrder.LITTLE_ENDIAN).apply {
            for (s in pcm) putShort(s)
        }
        FileOutputStream(file).use { fos ->
            fos.write(header.array())
            fos.write(body.array())
        }
    }

    companion object {
        private const val SAMPLE_RATE = 22050
    }
}
