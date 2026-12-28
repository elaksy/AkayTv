@file:Suppress("UNUSED_PARAMETER")

package android.app

import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.util.Rational
import com.akay.tv.desktop.Desk

object SearchManager { const val QUERY = "query" }

class UiModeManager { val currentModeType: Int get() = 1 }

class NotificationChannel(val id: String, val name: String, val importance: Int)
class Notification(val title: String, val text: String)

class NotificationManager {
    fun createNotificationChannel(c: NotificationChannel) {}
    fun notify(id: Int, n: Notification) = Desk.notify(n.title, n.text)
    companion object { const val IMPORTANCE_HIGH = 4 }
}

class PendingIntent(val context: Context, val intent: Intent, val code: Int) {
    companion object {
        const val FLAG_UPDATE_CURRENT = 1
        const val FLAG_IMMUTABLE = 2
        fun getBroadcast(ctx: Context, code: Int, intent: Intent, flags: Int) = PendingIntent(ctx, intent, code)
    }
}

/** Hatırlatıcılar uygulama açıkken çalışır. */
class AlarmManager {
    fun setAndAllowWhileIdle(type: Int, at: Long, pi: PendingIntent) = Desk.schedule(pi, at)
    companion object { const val RTC_WAKEUP = 0 }
}

class PictureInPictureParams {
    class Builder {
        fun setAspectRatio(r: Rational): Builder = this
        fun build() = PictureInPictureParams()
    }
}

class WindowAttributes {
    var screenBrightness: Float
        get() = Desk.brightness
        set(v) { Desk.brightness = if (v < 0f) 1f else v }
}

class Window {
    var attributes: WindowAttributes
        get() = WindowAttributes()
        set(_) {}
}

class Activity(base: Context) : ContextWrapper(base) {
    val window = Window()
    var requestedOrientation: Int = -1
        set(v) { field = v; Desk.orientation(v) }
    fun enterPictureInPictureMode(p: PictureInPictureParams) = Desk.enterPip()
}
