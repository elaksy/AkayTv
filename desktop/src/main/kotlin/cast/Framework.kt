@file:Suppress("UNUSED_PARAMETER")

package com.google.android.gms.cast.framework

import android.content.Context

class CastContext {
    companion object { fun getSharedInstance(ctx: Context): CastContext = throw UnsupportedOperationException("Chromecast yok") }
}
object CastButtonFactory { fun setUpMediaRouteButton(ctx: Context, b: Any) {} }
class CastOptions {
    class Builder {
        fun setReceiverApplicationId(id: String) = this
        fun build() = CastOptions()
    }
}
interface SessionProvider
interface OptionsProvider {
    fun getCastOptions(context: Context): CastOptions
    fun getAdditionalSessionProviders(context: Context): List<SessionProvider>?
}
