package androidx.compose.ui.platform

import android.content.Context
import android.content.res.Configuration
import android.view.View
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.staticCompositionLocalOf

val LocalContext = staticCompositionLocalOf<Context> { error("LocalContext yok") }
val LocalView = staticCompositionLocalOf<View> { error("LocalView yok") }
val LocalConfiguration = compositionLocalOf { Configuration() }
