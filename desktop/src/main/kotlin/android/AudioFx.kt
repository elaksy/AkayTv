@file:Suppress("UNUSED_PARAMETER")

package android.media.audiofx

import com.akay.tv.desktop.Desk

/** Ses artırma: VLC ses düzeyini %100'ün üzerine çıkarır. */
class LoudnessEnhancer(sessionId: Int) {
    private var gain = 0
    var enabled: Boolean = false
        set(v) { field = v; Desk.boostMb = if (v) gain else 0 }
    fun setTargetGain(mb: Int) { gain = mb }
    fun release() { Desk.boostMb = 0 }
}
