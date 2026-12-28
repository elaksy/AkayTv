package androidx.media3.common

import android.net.Uri

object C {
    const val TRACK_TYPE_AUDIO = 1
    const val TRACK_TYPE_VIDEO = 2
    const val TRACK_TYPE_TEXT = 3
    const val SELECTION_FLAG_DEFAULT = 1
}

object MimeTypes {
    const val TEXT_VTT = "text/vtt"
    const val TEXT_SSA = "text/x-ssa"
    const val APPLICATION_TTML = "application/ttml+xml"
    const val APPLICATION_SUBRIP = "application/x-subrip"
    const val APPLICATION_M3U8 = "application/x-mpegURL"
    const val VIDEO_MP4 = "video/mp4"
    const val VIDEO_MP2T = "video/mp2t"
}

class Format(val label: String? = null, val language: String? = null, val channelCount: Int = 0, val height: Int = 0, val bitrate: Int = 0)

class TrackGroup(val type: Int, val id: Int, val formats: List<Format>) {
    override fun equals(other: Any?) = other is TrackGroup && other.type == type && other.id == id
    override fun hashCode() = type * 1000 + id
}

class Tracks(val groups: List<Group>) {
    class Group(val mediaTrackGroup: TrackGroup, val isSelected: Boolean, private val selected: Int = 0) {
        val type: Int get() = mediaTrackGroup.type
        val length: Int get() = mediaTrackGroup.formats.size
        fun getTrackFormat(i: Int): Format = mediaTrackGroup.formats[i]
        fun isTrackSupported(i: Int) = true
        fun isTrackSelected(i: Int) = isSelected && i == selected
    }
    fun isTypeSelected(type: Int) = groups.any { it.type == type && it.isSelected }
    companion object { val EMPTY = Tracks(emptyList()) }
}

class TrackSelectionOverride(val mediaTrackGroup: TrackGroup, val trackIndices: List<Int>) {
    constructor(group: TrackGroup, index: Int) : this(group, listOf(index))
    val type: Int get() = mediaTrackGroup.type
}

data class TrackSelectionParameters(
    val preferredAudioLanguage: String? = null,
    val preferredTextLanguage: String? = null,
    val disabledTrackTypes: Set<Int> = emptySet(),
    val overrides: Map<TrackGroup, TrackSelectionOverride> = emptyMap()
) {
    fun buildUpon() = Builder(this)
    class Builder(private var p: TrackSelectionParameters) {
        fun setPreferredAudioLanguage(l: String?) = apply { p = p.copy(preferredAudioLanguage = l) }
        fun setPreferredTextLanguage(l: String?) = apply { p = p.copy(preferredTextLanguage = l) }
        fun setTrackTypeDisabled(type: Int, disabled: Boolean) =
            apply { p = p.copy(disabledTrackTypes = if (disabled) p.disabledTrackTypes + type else p.disabledTrackTypes - type) }
        fun setOverrideForType(o: TrackSelectionOverride) =
            apply { p = p.copy(overrides = p.overrides.filterKeys { it.type != o.type } + (o.mediaTrackGroup to o)) }
        fun clearOverridesOfType(type: Int) = apply { p = p.copy(overrides = p.overrides.filterKeys { it.type != type }) }
        fun build() = p
    }
}

class MediaItem private constructor(val uri: String, val mimeType: String?, val subtitleConfigurations: List<SubtitleConfiguration>) {
    class SubtitleConfiguration(val uri: Uri) {
        class Builder(private val uri: Uri) {
            fun setMimeType(m: String) = this
            fun setLanguage(l: String) = this
            fun setSelectionFlags(f: Int) = this
            fun build() = SubtitleConfiguration(uri)
        }
    }
    class Builder {
        private var uri = ""
        private var mime: String? = null
        private var subs = emptyList<SubtitleConfiguration>()
        fun setUri(u: String) = apply { uri = u }
        fun setMimeType(m: String) = apply { mime = m }
        fun setSubtitleConfigurations(l: List<SubtitleConfiguration>) = apply { subs = l }
        fun build() = MediaItem(uri, mime, subs)
    }
}

class PlaybackException(val errorCode: Int, message: String, cause: Throwable? = null) : Exception(message, cause) {
    val errorCodeName: String get() = when (errorCode) {
        ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT -> "ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT"
        ERROR_CODE_IO_NETWORK_CONNECTION_FAILED -> "ERROR_CODE_IO_NETWORK_CONNECTION_FAILED"
        else -> "ERROR_CODE_VLC_PLAYBACK"
    }
    companion object {
        const val ERROR_CODE_BEHIND_LIVE_WINDOW = 1002
        const val ERROR_CODE_IO_NETWORK_CONNECTION_FAILED = 2001
        const val ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT = 2002
        const val ERROR_CODE_IO_FILE_NOT_FOUND = 2005
        const val ERROR_CODE_PARSING_CONTAINER_MALFORMED = 3001
        const val ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED = 3003
        const val ERROR_CODE_DECODER_INIT_FAILED = 4001
        const val ERROR_CODE_DECODING_FAILED = 4003
    }
}

class VideoSize(val width: Int = 0, val height: Int = 0)

interface Player {
    interface Listener {
        fun onIsPlayingChanged(isPlaying: Boolean) {}
        fun onPlaybackStateChanged(state: Int) {}
        fun onTracksChanged(tracks: Tracks) {}
        fun onPlayerError(error: PlaybackException) {}
    }
    val isPlaying: Boolean
    val currentPosition: Long
    val duration: Long
    val videoSize: VideoSize
    fun addListener(l: Listener)
    fun removeListener(l: Listener)
    fun setMediaItem(item: MediaItem)
    fun setMediaItem(item: MediaItem, startMs: Long)
    fun prepare()
    fun play()
    fun pause()
    fun seekTo(ms: Long)
    fun seekToDefaultPosition()
    fun setPlaybackSpeed(speed: Float)
    fun release()
    companion object {
        const val STATE_IDLE = 1
        const val STATE_BUFFERING = 2
        const val STATE_READY = 3
        const val STATE_ENDED = 4
    }
}
