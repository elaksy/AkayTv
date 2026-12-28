@file:Suppress("UNUSED_PARAMETER")

package androidx.media3.cast

import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.VideoSize
import com.google.android.gms.cast.framework.CastContext

interface SessionAvailabilityListener {
    fun onCastSessionAvailable()
    fun onCastSessionUnavailable()
}

/** Windows'ta Chromecast oturumu oluşmaz (CastContext kurulamaz); yalnızca derleme için. */
class CastPlayer(context: CastContext) : Player {
    fun setSessionAvailabilityListener(l: SessionAvailabilityListener?) {}
    override val isPlaying = false
    override val currentPosition = 0L
    override val duration = 0L
    override val videoSize = VideoSize()
    override fun addListener(l: Player.Listener) {}
    override fun removeListener(l: Player.Listener) {}
    override fun setMediaItem(item: MediaItem) {}
    override fun setMediaItem(item: MediaItem, startMs: Long) {}
    override fun prepare() {}
    override fun play() {}
    override fun pause() {}
    override fun seekTo(ms: Long) {}
    override fun seekToDefaultPosition() {}
    override fun setPlaybackSpeed(speed: Float) {}
    override fun release() {}
}
