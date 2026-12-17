package com.example.doomport.audio

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import com.example.doomport.wad.DmxSound
import kotlin.concurrent.thread
import kotlin.math.PI
import kotlin.math.sin

/**
 * Multi-channel PCM audio mixer and chiptune soundtrack synthesizer using Android AudioTrack
 * with proper AudioManager focus handling and pause/resume lifecycle.
 */
class DoomAudioEngine(
    private val context: Context
) {
    private val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
    private val sampleRate = 22050
    private var audioTrack: AudioTrack? = null
    private var mixerThread: Thread? = null

    @Volatile
    private var running = false

    @Volatile
    private var paused = false

    @Volatile
    private var hasAudioFocus = true

    @Volatile
    var sfxVolume: Float = 0.8f

    @Volatile
    var musicVolume: Float = 0.5f

    @Volatile
    var muted: Boolean = false

    private var soundBank: Map<String, DmxSound> = emptyMap()

    private class ActiveVoice(
        val samples: ByteArray,
        val srcRate: Int,
        var srcPos: Double = 0.0
    )

    private val activeVoices = ArrayList<ActiveVoice>(16)
    private val voiceLock = Any()

    // E1M1-inspired industrial riff notes (Hz)
    private val riffNotes = doubleArrayOf(
        82.41, 82.41, 164.81, 82.41, 82.41, 146.83, 82.41, 82.41,
        130.81, 82.41, 82.41, 116.54, 82.41, 82.41, 123.47, 130.81,
        82.41, 82.41, 164.81, 82.41, 82.41, 146.83, 82.41, 82.41,
        130.81, 82.41, 82.41, 116.54, 116.54, 116.54, 123.47, 130.81
    )
    private var musicSampleCounter = 0L
    private var musicPhase = 0.0

    private val focusListener = AudioManager.OnAudioFocusChangeListener { change ->
        hasAudioFocus = when (change) {
            AudioManager.AUDIOFOCUS_GAIN -> true
            AudioManager.AUDIOFOCUS_LOSS, AudioManager.AUDIOFOCUS_LOSS_TRANSIENT -> false
            else -> true
        }
    }

    private val focusRequest: AudioFocusRequest = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
        .setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_GAME)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build()
        )
        .setOnAudioFocusChangeListener(focusListener)
        .build()

    fun loadSounds(sounds: Map<String, DmxSound>) {
        soundBank = sounds
    }

    fun playSfx(lumpName: String) {
        if (muted || sfxVolume <= 0.01f || paused) return
        val snd = soundBank[lumpName.uppercase()] ?: return
        synchronized(voiceLock) {
            if (activeVoices.size >= 8) activeVoices.removeAt(0)
            activeVoices.add(ActiveVoice(snd.samples, snd.sampleRate))
        }
    }

    fun start() {
        if (running) return
        requestFocus()
        val minBuf = AudioTrack.getMinBufferSize(
            sampleRate,
            AudioFormat.CHANNEL_OUT_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        ).coerceAtLeast(2048)

        val track = AudioTrack.Builder()
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_GAME)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build()
            )
            .setAudioFormat(
                AudioFormat.Builder()
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setSampleRate(sampleRate)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                    .build()
            )
            .setBufferSizeInBytes(minBuf * 2)
            .setTransferMode(AudioTrack.MODE_STREAM)
            .build()

        audioTrack = track
        running = true
        track.play()

        mixerThread = thread(start = true, name = "DoomAudioMixer") {
            val chunk = ShortArray(512)
            while (running) {
                if (paused || !hasAudioFocus || muted) {
                    chunk.fill(0)
                    track.write(chunk, 0, chunk.size)
                    Thread.sleep(20)
                    continue
                }
                mixBuffer(chunk)
                track.write(chunk, 0, chunk.size)
            }
        }
    }

    private fun mixBuffer(out: ShortArray) {
        val mVol = musicVolume
        val sVol = sfxVolume
        val samplesPerStep = sampleRate / 8 // 8 steps/sec

        for (i in out.indices) {
            var acc = 0.0

            // OPL-inspired industrial square/sawtooth bassline
            if (mVol > 0.01f) {
                val step = ((musicSampleCounter / samplesPerStep) % riffNotes.size).toInt()
                val freq = riffNotes[step]
                musicPhase += 2.0 * PI * freq / sampleRate
                if (musicPhase > 2.0 * PI) musicPhase -= 2.0 * PI
                val sq = if (sin(musicPhase) >= 0.0) 1.0 else -1.0
                val sub = sin(musicPhase * 2.0)
                val stepPos = (musicSampleCounter % samplesPerStep).toDouble() / samplesPerStep
                val env = (1.0 - stepPos * 0.65)
                acc += (sq * 0.35 + sub * 0.25) * env * mVol * 3800.0
                musicSampleCounter++
            }

            // Mix active DMX SFX voices
            if (sVol > 0.01f) {
                synchronized(voiceLock) {
                    val iter = activeVoices.iterator()
                    while (iter.hasNext()) {
                        val v = iter.next()
                        val idx = v.srcPos.toInt()
                        if (idx >= v.samples.size) {
                            iter.remove()
                            continue
                        }
                        val u8 = v.samples[idx].toInt() and 0xFF
                        val centered = (u8 - 128) * 160.0
                        acc += centered * sVol
                        v.srcPos += v.srcRate.toDouble() / sampleRate.toDouble()
                    }
                }
            }

            out[i] = acc.toInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
        }
    }

    fun onPause() {
        paused = true
        audioTrack?.pause()
        abandonFocus()
    }

    fun onResume() {
        paused = false
        requestFocus()
        audioTrack?.play()
    }

    fun release() {
        running = false
        mixerThread?.join(300)
        mixerThread = null
        audioTrack?.stop()
        audioTrack?.release()
        audioTrack = null
        abandonFocus()
    }

    private fun requestFocus() {
        val res = audioManager?.requestAudioFocus(focusRequest)
        hasAudioFocus = res == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
    }

    private fun abandonFocus() {
        audioManager?.abandonAudioFocusRequest(focusRequest)
    }
}
