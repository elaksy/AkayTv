package com.akay.tv

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin

/** Radyo sahnelerine eşlik eden, telefonda üretilen ortam sesi (çıtırtı, yağmur, rüzgâr, su). Dosya indirmez; radyoyla birlikte çalar. */
object Ambient {
    const val NONE = 0; const val CRACKLE = 1; const val RAIN = 2; const val WIND = 3; const val WATER = 4; const val SEA = 5
    private const val RATE = 22050
    @Volatile private var running = false
    private var thread: Thread? = null
    private var track: AudioTrack? = null

    @Synchronized fun start(kind: Int, volume: Float) {
        stop()
        if (kind == NONE || volume <= 0f) return
        try {
            val min = AudioTrack.getMinBufferSize(RATE, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT)
            val t = AudioTrack.Builder()
                .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build())
                .setAudioFormat(AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_16BIT).setSampleRate(RATE).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
                .setBufferSizeInBytes(maxOf(min, 16384)).setTransferMode(AudioTrack.MODE_STREAM).build()
            t.setVolume(volume.coerceIn(0f, 1f))
            track = t; running = true
            t.play()
            thread = Thread {
                val buf = ShortArray(2205)
                var seed = 12345L
                fun rnd(): Float { seed = seed * 6364136223846793005L + 1442695040888963407L; return ((seed ushr 40).toInt() and 0xFFFF) / 32768f - 1f }
                var lp1 = 0f; var lp2 = 0f; var brown = 0f; var env = 0f; var n = 0L
                while (running) {
                    for (i in buf.indices) {
                        n++
                        val w = rnd()
                        var o = 0f
                        when (kind) {
                            CRACKLE -> {
                                brown = (brown + 0.02f * w) * 0.997f
                                val u = (rnd() + 1f) / 2f
                                if (u < 0.0007f) env = 0.35f + 0.65f * (rnd() + 1f) / 2f
                                else if (u < 0.006f) env = maxOf(env, 0.08f * (rnd() + 1f))
                                lp1 += 0.5f * (w - lp1)
                                o = brown * 1.6f + env * (w - lp1 * 0.4f) * 0.9f
                                env *= 0.991f
                            }
                            RAIN -> {
                                lp1 += 0.30f * (w - lp1)
                                val mod = 0.85f + 0.15f * sin(n * 2f * PI.toFloat() * 0.07f / RATE)
                                o = (w - lp1) * 0.30f * mod
                                if ((rnd() + 1f) / 2f < 0.0009f) env = 0.4f
                                o += env * w * 0.3f; env *= 0.985f
                            }
                            WIND -> {
                                brown = (brown + 0.03f * w) * 0.995f
                                lp1 += 0.02f * (brown - lp1)
                                val m = 0.55f + 0.45f * sin(n * 2f * PI.toFloat() * 0.11f / RATE) * sin(n * 2f * PI.toFloat() * 0.037f / RATE + 1f)
                                o = lp1 * 7f * abs(m)
                            }
                            WATER -> {
                                lp1 += 0.12f * (w - lp1); lp2 += 0.012f * (w - lp2)
                                o = (w - lp1) * 0.22f + lp2 * 1.6f
                            }
                            else -> { // SEA
                                brown = (brown + 0.03f * w) * 0.995f
                                lp1 += 0.05f * (brown - lp1)
                                val sw = abs(sin(n * PI.toFloat() * 0.09f / RATE))
                                o = lp1 * 8f * (0.25f + 0.75f * sw)
                            }
                        }
                        buf[i] = (o.coerceIn(-1f, 1f) * 14000f).toInt().toShort()
                    }
                    try { t.write(buf, 0, buf.size) } catch (e: Exception) { break }
                }
            }.also { it.isDaemon = true; it.start() }
        } catch (e: Throwable) { running = false }
    }

    @Synchronized fun stop() {
        running = false
        try { thread?.join(300) } catch (e: Exception) { }
        thread = null
        try { track?.stop() } catch (e: Exception) { }
        try { track?.release() } catch (e: Exception) { }
        track = null
    }
}
