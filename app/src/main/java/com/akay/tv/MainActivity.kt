package com.akay.tv

import android.Manifest
import android.app.PictureInPictureParams
import android.content.res.Configuration
import android.os.Build
import android.util.Rational
import coil.Coil
import coil.ImageLoader
import coil.disk.DiskCache
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import android.os.Bundle
import androidx.appcompat.app.AppCompatActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.ui.draw.drawBehind
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color

private fun scheme(primary: Color) = darkColorScheme(
    primary = primary, onPrimary = Color(0xFF0E0F1A),
    secondary = Color(0xFFFFC857),
    background = Color(0xFF0E0F1A), surface = Color(0xFF161728),
    surfaceVariant = Color(0xFF23253B), onSurface = Color(0xFFECECF6), onBackground = Color(0xFFECECF6)
)

class MainActivity : AppCompatActivity() {
    private val st by lazy { AppState(applicationContext) }

    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        if (PipState.active && PipState.auto && Build.VERSION.SDK_INT >= 26) try {
            enterPictureInPictureMode(PictureInPictureParams.Builder().setAspectRatio(Rational(16, 9)).build())
        } catch (e: Throwable) { }
    }

    override fun onPictureInPictureModeChanged(isInPictureInPictureMode: Boolean, newConfig: Configuration) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
        PipState.inPip = isInPictureInPictureMode
    }

    override fun onResume() { super.onResume(); Power.refresh(this, st.prefs) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Diag.init(applicationContext)
        ListCache.init(applicationContext)
        Theme.idx = st.prefs.int("accent", 2)
        val tv = (getSystemService(UI_MODE_SERVICE) as android.app.UiModeManager).currentModeType == Configuration.UI_MODE_TYPE_TELEVISION
        if (tv && st.prefs.str("tvSeeded") == "") {
            st.prefs.set("fontScale", 130); st.prefs.set("posterW", 150); st.prefs.set("tvSeeded", "1")
        }
        val mb = listOf(100, 250, 500, 1000)[st.prefs.int("cacheIdx", 1).coerceIn(0, 3)]
        try {
            Coil.setImageLoader(ImageLoader.Builder(this)
                .diskCache { DiskCache.Builder().directory(cacheDir.resolve("img")).maxSizeBytes(mb * 1024L * 1024L).build() }
                .crossfade(true).build())
        } catch (e: Throwable) { }
        st.autoBackup(applicationContext)
        Power.refresh(this, st.prefs)
        setContent {
            val perm = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
            LaunchedEffect(Unit) {
                if (Build.VERSION.SDK_INT >= 33) perm.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
            val base = LocalDensity.current
            val fontScale = st.prefs.int("fontScale", 100) / 100f
            CompositionLocalProvider(
                LocalPrefs provides st.prefs,
                LocalDensity provides Density(base.density, base.fontScale * fontScale)
            ) {
                MaterialTheme(colorScheme = scheme(Violet)) {
                    var splash by rememberSaveable { mutableStateOf(st.prefs.bool("splashAnim", true)) }
                    // Arka plan: seçilen renk temasının hafif parıltısı (renk değişince yumuşakça geçer)
                    val ac = Accents[Theme.idx.coerceIn(0, Accents.lastIndex)]
                    val ca by androidx.compose.animation.animateColorAsState(ac.a, tween(700), label = "bgA")
                    val cb by androidx.compose.animation.animateColorAsState(ac.b, tween(700), label = "bgB")
                    val glow = st.prefs.bool("bgGlow", true)
                    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).drawBehind {
                        if (glow) {
                            val r = size.maxDimension * 0.85f
                            drawRect(androidx.compose.ui.graphics.Brush.radialGradient(listOf(ca.copy(alpha = 0.30f), Color.Transparent), center = androidx.compose.ui.geometry.Offset(0f, 0f), radius = r))
                            drawRect(androidx.compose.ui.graphics.Brush.radialGradient(listOf(cb.copy(alpha = 0.22f), Color.Transparent), center = androidx.compose.ui.geometry.Offset(size.width, size.height), radius = r))
                            drawRect(androidx.compose.ui.graphics.Brush.radialGradient(listOf(ca.copy(alpha = 0.10f), Color.Transparent), center = androidx.compose.ui.geometry.Offset(size.width, size.height * 0.35f), radius = r * 0.6f))
                        }
                    }) {
                    Surface(Modifier.fillMaxSize(), color = Color.Transparent) {
                        Crossfade(splash, animationSpec = tween(400), label = "splash") { s ->
                            if (s) AkaiSplash { splash = false } else AppRoot(st)
                        }
                    }
                    }
                }
            }
        }
    }
}
