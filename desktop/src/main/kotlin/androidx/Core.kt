@file:Suppress("UNUSED_PARAMETER")

package androidx.core.app

import android.app.Notification
import android.content.Context

object NotificationCompat {
    class Builder(ctx: Context, channel: String) {
        private var title = ""
        private var text = ""
        fun setSmallIcon(i: Int) = this
        fun setContentTitle(t: String) = apply { title = t }
        fun setContentText(t: String) = apply { text = t }
        fun setAutoCancel(b: Boolean) = this
        fun build() = Notification(title, text)
    }
}
