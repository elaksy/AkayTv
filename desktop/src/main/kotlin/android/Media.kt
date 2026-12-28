@file:Suppress("UNUSED_PARAMETER")

package android.media

import javax.sound.sampled.AudioSystem
import javax.sound.sampled.FloatControl
import javax.sound.sampled.SourceDataLine

class AudioManager {
    fun getStreamVolume(stream: Int): Int = com.akay.tv.desktop.Desk.volume / 5
    fun getStreamMaxVolume(stream: Int): Int = 20
    fun setStreamVolume(stream: Int, v: Int, flags: Int) { com.akay.tv.desktop.Desk.volume = v.coerceIn(0, 20) * 5 }
    fun adjustStreamVolume(stream: Int, dir: Int, flags: Int) = setStreamVolume(stream, getStreamVolume(stream) + dir, flags)
    companion object {
        const val STREAM_MUSIC = 3
        const val ADJUST_RAISE = 1
        const val ADJUST_LOWER = -1
    }
}

class AudioAttributes {
    class Builder {
        fun setUsage(u: Int) = this
        fun setContentType(t: Int) = this
        fun build() = AudioAttributes()
    }
    companion object { const val USAGE_MEDIA = 1; const val CONTENT_TYPE_MUSIC = 2 }
}

class AudioFormat(val sampleRate: Int) {
    class Builder {
        private var rate = 44100
        fun setEncoding(e: Int) = this
        fun setSampleRate(r: Int) = apply { rate = r }
        fun setChannelMask(m: Int) = this
        fun build() = AudioFormat(rate)
    }
    companion object { const val ENCODING_PCM_16BIT = 2; const val CHANNEL_OUT_MONO = 4 }
}

/** Ortam sesleri (yağmur, çıtırtı…) için 16 bit mono çıkış. */
class AudioTrack(private val rate: Int, private val bufBytes: Int) {
    private val format = javax.sound.sampled.AudioFormat(rate.toFloat(), 16, 1, true, false)
    private val line: SourceDataLine = AudioSystem.getSourceDataLine(format).also { it.open(format, bufBytes) }
    private var bytes = ByteArray(0)

    fun setVolume(v: Float) {
        try {
            val g = line.getControl(FloatControl.Type.MASTER_GAIN) as FloatControl
            g.value = (20f * kotlin.math.log10(v.coerceAtLeast(0.001f))).coerceIn(g.minimum, g.maximum)
        } catch (e: Exception) { }
    }
    fun play() = line.start()
    fun write(b: ShortArray, off: Int, len: Int): Int {
        if (bytes.size < len * 2) bytes = ByteArray(len * 2)
        for (i in 0 until len) { val s = b[off + i].toInt(); bytes[2 * i] = s.toByte(); bytes[2 * i + 1] = (s shr 8).toByte() }
        line.write(bytes, 0, len * 2)
        return len
    }
    fun stop() { line.stop(); line.flush() }
    fun release() = line.close()

    class Builder {
        private var rate = 44100
        private var size = 16384
        fun setAudioAttributes(a: AudioAttributes) = this
        fun setAudioFormat(f: AudioFormat) = apply { rate = f.sampleRate }
        fun setBufferSizeInBytes(n: Int) = apply { size = n }
        fun setTransferMode(m: Int) = this
        fun build() = AudioTrack(rate, size)
    }
    companion object {
        const val MODE_STREAM = 1
        fun getMinBufferSize(rate: Int, ch: Int, enc: Int) = 8192
    }
}
