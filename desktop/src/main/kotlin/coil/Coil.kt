package coil

import android.content.Context
import coil3.PlatformContext
import coil3.SingletonImageLoader

val Context.imageLoader: coil3.ImageLoader get() = SingletonImageLoader.get(PlatformContext.INSTANCE)
