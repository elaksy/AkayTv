@file:Suppress("UNUSED_PARAMETER")

package androidx.media3.exoplayer

import android.content.Context
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionParameters
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import com.akay.tv.desktop.VlcPlayer

/** Android'deki ExoPlayer arayüzünün Windows karşılığı; asıl işi VLC yapar. */
interface ExoPlayer : Player {
    var trackSelectionParameters: TrackSelectionParameters
    val audioSessionId: Int
    fun setHandleAudioBecomingNoisy(b: Boolean)

    class Builder(private val ctx: Context, rf: DefaultRenderersFactory) {
        private var source: DefaultMediaSourceFactory? = null
        fun setMediaSourceFactory(f: DefaultMediaSourceFactory) = apply { source = f }
        fun setLoadControl(l: DefaultLoadControl) = this
        fun experimentalSetDynamicSchedulingEnabled(b: Boolean) = this
        fun build(): ExoPlayer = VlcPlayer(ctx, source!!.http)
    }
}

class DefaultLoadControl {
    class Builder {
        fun setBufferDurationsMs(min: Int, max: Int, play: Int, rebuffer: Int) = this
        fun build() = DefaultLoadControl()
    }
}

class DefaultRenderersFactory(ctx: Context) {
    fun setEnableDecoderFallback(b: Boolean) = this
    fun setExtensionRendererMode(m: Int) = this
    companion object { const val EXTENSION_RENDERER_MODE_ON = 1 }
}
