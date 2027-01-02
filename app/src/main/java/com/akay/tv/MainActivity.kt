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

    override fun onResume() { super.onResume(); DiagWatch.resume(); Power.refresh(this, st.prefs) }

    override fun onPause() { DiagWatch.pause(); super.onPause() }

    /** Kumanda sorun çıkarırsa kaçış yolu: Geri tuşunu 3 saniye basılı tutmak yeni/eski TV görünümünü değiştirir. */
    private var backHeld = false
    override fun dispatchKeyEvent(event: android.view.KeyEvent): Boolean {
        if (event.keyCode == android.view.KeyEvent.KEYCODE_BACK && isTvMode(st.prefs, this)) {
            if (event.action == android.view.KeyEvent.ACTION_DOWN && event.repeatCount == 0) backHeld = false
            if (event.action == android.view.KeyEvent.ACTION_UP && event.eventTime - event.downTime >= 3000 && !backHeld) {
                backHeld = true
                val on = !st.prefs.bool(TV_NEW_KEY, true)
                st.prefs.set(TV_NEW_KEY, on)
                android.widget.Toast.makeText(this, if (on) "Yeni TV görünümü açıldı" else "Eski görünüme dönüldü", android.widget.Toast.LENGTH_LONG).show()
                return true
            }
        }
        return super.dispatchKeyEvent(event)
    }

    override fun onKeyDown(keyCode: Int, event: android.view.KeyEvent?): Boolean {
        if ((keyCode == android.view.KeyEvent.KEYCODE_SEARCH || keyCode == android.view.KeyEvent.KEYCODE_VOICE_ASSIST) && !PipState.active) {
            SearchBus.request(); return true
        }
        return super.onKeyDown(keyCode, event)
    }

    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        handleSearchIntent(intent)
    }

    private fun handleSearchIntent(intent: android.content.Intent?) {
        if (intent?.action == android.content.Intent.ACTION_SEARCH || intent?.action == "android.media.action.MEDIA_PLAY_FROM_SEARCH") {
            val q = intent.getStringExtra(android.app.SearchManager.QUERY).orEmpty()
            if (q.isNotBlank()) { SearchBus.query = q; SearchBus.request() }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Diag.init(applicationContext)
        DiagWatch.watchFrames(this)
        handleSearchIntent(intent)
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
                    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                        Crossfade(splash, animationSpec = tween(400), label = "splash") { s ->
                            if (s) AkaiSplash { splash = false } else AccessGate(st) { AppRoot(st) }
                        }
                    }
                }
            }
        }
    }
}
