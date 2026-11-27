package fr.leaderbox.baston

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin
import kotlin.random.Random

class SoundEngine {

    enum class Sfx {
        PUNCH,
        HEAVY,
        FART,
        BOTTLE,
        BLACKOUT,
        SLEEP,
        COUNTER,
        KO
    }

    var muted: Boolean = false
    private val sampleRate = 22050
    private val buffers = mutableMapOf<Sfx, ShortArray>()

    init {
        buffers[Sfx.PUNCH] = synthSweep(0.11, 210.0, 65.0, noiseMix = 0.45, amp = 0.75)
        buffers[Sfx.HEAVY] = synthSweep(0.20, 160.0, 42.0, noiseMix = 0.55, amp = 0.90)
        buffers[Sfx.FART] = synthFart(0.65)
        buffers[Sfx.BOTTLE] = synthBottleClink(0.22)
        buffers[Sfx.BLACKOUT] = synthSweep(0.32, 480.0, 55.0, noiseMix = 0.35, amp = 0.85)
        buffers[Sfx.SLEEP] = synthSleepChime(0.45)
        buffers[Sfx.COUNTER] = synthCounterDing(0.30)
        buffers[Sfx.KO] = synthSweep(0.55, 320.0, 48.0, noiseMix = 0.30, amp = 0.95)
    }

    fun play(sfx: Sfx) {
        if (muted) return
        val pcm = buffers[sfx] ?: return
        try {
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
                .setBufferSizeInBytes(pcm.size * 2)
                .setTransferMode(AudioTrack.MODE_STATIC)
                .build()

            track.write(pcm, 0, pcm.size)
            track.setNotificationMarkerPosition(pcm.size)
            track.setPlaybackPositionUpdateListener(object : AudioTrack.OnPlaybackPositionUpdateListener {
                override fun onMarkerReached(t: AudioTrack?) {
                    try {
                        t?.stop()
                        t?.release()
                    } catch (_: Exception) {
                    }
                }
                override fun onPeriodicNotification(t: AudioTrack?) {}
            })
            track.play()
        } catch (_: Exception) {
        }
    }

    private fun synthSweep(
        durationSec: Double,
        startHz: Double,
        endHz: Double,
        noiseMix: Double,
        amp: Double
    ): ShortArray {
        val n = (sampleRate * durationSec).toInt()
        val out = ShortArray(n)
        var phase = 0.0
        for (i in 0 until n) {
            val t = i.toDouble() / n
            val freq = startHz + (endHz - startHz) * t
            phase += 2.0 * PI * freq / sampleRate
            val env = exp(-4.2 * t)
            val tone = sin(phase)
            val noise = (Random.nextDouble() * 2.0 - 1.0)
            val s = ((1.0 - noiseMix) * tone + noiseMix * noise) * env * amp
            out[i] = (s.coerceIn(-1.0, 1.0) * 32767.0).toInt().toShort()
        }
        return out
    }

    private fun synthFart(durationSec: Double): ShortArray {
        val n = (sampleRate * durationSec).toInt()
        val out = ShortArray(n)
        var phase = 0.0
        for (i in 0 until n) {
            val t = i.toDouble() / n
            // Low sputtering brassy bass oscillation
            val flutter = sin(2.0 * PI * 28.0 * (i.toDouble() / sampleRate))
            val freq = 68.0 - 24.0 * t + 14.0 * flutter
            phase += 2.0 * PI * freq / sampleRate
            val raw = sin(phase) + 0.55 * sin(2.0 * phase) + 0.35 * sin(3.0 * phase)
            val env = sin(PI * t).coerceAtLeast(0.0) * (0.75 + 0.25 * flutter)
            val s = (raw * 0.45 * env).coerceIn(-1.0, 1.0)
            out[i] = (s * 32767.0).toInt().toShort()
        }
        return out
    }

    private fun synthBottleClink(durationSec: Double): ShortArray {
        val n = (sampleRate * durationSec).toInt()
        val out = ShortArray(n)
        for (i in 0 until n) {
            val t = i.toDouble() / n
            val sec = i.toDouble() / sampleRate
            val env = exp(-14.0 * t)
            val s = (sin(2.0 * PI * 1850.0 * sec) * 0.55 + sin(2.0 * PI * 2780.0 * sec) * 0.45) * env * 0.85
            out[i] = (s.coerceIn(-1.0, 1.0) * 32767.0).toInt().toShort()
        }
        return out
    }

    private fun synthSleepChime(durationSec: Double): ShortArray {
        val n = (sampleRate * durationSec).toInt()
        val out = ShortArray(n)
        for (i in 0 until n) {
            val t = i.toDouble() / n
            val sec = i.toDouble() / sampleRate
            val freq = if (t < 0.5) 523.25 else 392.00
            val env = exp(-4.5 * (t % 0.5))
            val s = sin(2.0 * PI * freq * sec) * env * 0.65
            out[i] = (s.coerceIn(-1.0, 1.0) * 32767.0).toInt().toShort()
        }
        return out
    }

    private fun synthCounterDing(durationSec: Double): ShortArray {
        val n = (sampleRate * durationSec).toInt()
        val out = ShortArray(n)
        for (i in 0 until n) {
            val t = i.toDouble() / n
            val sec = i.toDouble() / sampleRate
            val freq = if (t < 0.35) 659.25 else 987.77
            val env = exp(-5.0 * t)
            val s = sin(2.0 * PI * freq * sec) * env * 0.85
            out[i] = (s.coerceIn(-1.0, 1.0) * 32767.0).toInt().toShort()
        }
        return out
    }
}
