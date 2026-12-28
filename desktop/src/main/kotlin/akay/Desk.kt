package com.akay.tv.desktop

import android.app.AlarmManager
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.UiModeManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.content.res.Configuration
import android.media.AudioManager
import androidx.compose.runtime.*
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.WindowPlacement
import androidx.compose.ui.window.WindowPosition
import androidx.compose.ui.window.WindowState
import com.akay.tv.Diag
import com.akay.tv.PipState
import com.sun.jna.Native
import com.sun.jna.win32.StdCallLibrary
import java.awt.SystemTray
import java.awt.TrayIcon
import java.awt.datatransfer.StringSelection
import java.io.File
import java.util.Timer
import java.util.concurrent.ConcurrentHashMap
import kotlin.concurrent.schedule

/** Windows tarafının tek noktası: klasörler, pencere, bildirim, dış uygulamalar. */
object Desk {
    private val home = System.getenv("AKAY_HOME")?.takeIf { it.isNotBlank() }
    val filesDir: File by lazy { File(home ?: File(System.getenv("APPDATA") ?: System.getProperty("user.home"), "AkayTV").path, "files").apply { mkdirs() } }
    val cacheDir: File by lazy { File(home ?: File(System.getenv("LOCALAPPDATA") ?: System.getProperty("user.home"), "AkayTV").path, "cache").apply { mkdirs() } }
    val appDir: File by lazy {
        System.getProperty("jpackage.app-path")?.let { File(it).parentFile }
            ?: File(System.getenv("AKAY_APPDIR") ?: ".")
    }

    private val prefMap = ConcurrentHashMap<String, SharedPreferences>()
    fun prefs(name: String): SharedPreferences = prefMap.getOrPut(name) { SharedPreferences(File(filesDir, "$name.json")) }

    fun service(name: String): Any? = when (name) {
        Context.AUDIO_SERVICE -> AudioManager()
        Context.NOTIFICATION_SERVICE -> NotificationManager()
        Context.ALARM_SERVICE -> AlarmManager()
        Context.UI_MODE_SERVICE -> UiModeManager()
        else -> null
    }

    // ---------- ses / parlaklık ----------
    var volume: Int = 100
        set(v) { field = v.coerceIn(0, 100); prefs("akay_desktop").edit().putString("volume", field.toString()).apply() }
    @Volatile var boostMb = 0
    var brightness by mutableFloatStateOf(1f)
    var appIcon by mutableIntStateOf(0)
    var configuration = Configuration()

    // ---------- pencere ----------
    var window: WindowState? = null
    val isFullscreen: Boolean get() = window?.placement == WindowPlacement.Fullscreen
    private var beforeFull = WindowPlacement.Floating

    fun fullscreen(on: Boolean) {
        val w = window ?: return
        if (on && !isFullscreen) { exitPip(); beforeFull = w.placement; w.placement = WindowPlacement.Fullscreen }
        else if (!on && isFullscreen) w.placement = beforeFull
    }

    fun orientation(value: Int) = fullscreen(value == android.content.pm.ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE)

    private var pipRestore: Pair<DpSize, WindowPosition>? = null
    var alwaysOnTop by mutableStateOf(false)

    /** Küçük, hep üstte duran pencere (Android'deki resim içinde resim). */
    fun enterPip() {
        val w = window ?: return
        fullscreen(false)
        w.placement = WindowPlacement.Floating
        pipRestore = w.size to w.position
        val screen = java.awt.GraphicsEnvironment.getLocalGraphicsEnvironment().maximumWindowBounds
        w.size = DpSize(480.dp, 302.dp)
        w.position = WindowPosition((screen.x + screen.width - 496).dp, (screen.y + screen.height - 318).dp)
        alwaysOnTop = true
        PipState.inPip = true
    }

    fun exitPip() {
        val (size, pos) = pipRestore ?: return
        pipRestore = null
        alwaysOnTop = false
        PipState.inPip = false
        window?.let { it.placement = WindowPlacement.Floating; it.size = size; it.position = pos }
    }

    /** Büyüt düğmesiyle ya da elle büyütülürse küçük pencere kipinden çık. */
    fun windowChanged() {
        val w = window ?: return
        if (pipRestore != null && (w.placement != WindowPlacement.Floating || w.size.width > 760.dp)) {
            alwaysOnTop = false; PipState.inPip = false; pipRestore = null
        }
    }

    // ---------- ekranı açık tut ----------
    private interface Kernel32 : StdCallLibrary { fun SetThreadExecutionState(flags: Int): Int }
    private val kernel: Kernel32? by lazy { try { Native.load("kernel32", Kernel32::class.java) } catch (e: Throwable) { null } }
    fun keepAwake(on: Boolean) {
        // ES_CONTINUOUS | ES_DISPLAY_REQUIRED | ES_SYSTEM_REQUIRED
        javax.swing.SwingUtilities.invokeLater { try { kernel?.SetThreadExecutionState(if (on) 0x80000003.toInt() else 0x80000000.toInt()) } catch (e: Throwable) { } }
    }

    // ---------- bildirimler ----------
    var toastText by mutableStateOf("")
    var toastId by mutableIntStateOf(0)
    var toastLong = false
    fun toast(text: String, long: Boolean) = javax.swing.SwingUtilities.invokeLater { toastText = text; toastLong = long; toastId++ }

    private var tray: TrayIcon? = null
    fun notify(title: String, text: String) {
        try {
            if (tray == null && SystemTray.isSupported()) {
                val img = javax.imageio.ImageIO.read(javaClass.getResource("/icons/ic_launcher.png"))
                tray = TrayIcon(img, "AkayTV").apply { isImageAutoSize = true }.also { SystemTray.getSystemTray().add(it) }
            }
            tray?.displayMessage(title, text, TrayIcon.MessageType.INFO)
        } catch (e: Exception) { toast("$title — $text", true) }
    }

    private val timer by lazy { Timer("akay-hatirlatici", true) }
    fun schedule(pi: PendingIntent, at: Long) {
        timer.schedule((at - System.currentTimeMillis()).coerceAtLeast(0)) {
            val r = pi.intent.target?.getDeclaredConstructor()?.newInstance() as? BroadcastReceiver
            r?.onReceive(pi.context, pi.intent)
        }
        toast("Hatırlatıcı kuruldu (uygulama açıkken bildirir)", false)
    }

    // ---------- dış uygulamalar ----------
    fun startActivity(i: Intent) {
        val action = i.action.orEmpty()
        when {
            action.startsWith("ms-settings") -> ProcessBuilder("cmd", "/c", "start", "", action).start()
            action == Intent.ACTION_SEND -> {
                val text = i.getStringExtra(Intent.EXTRA_TEXT).orEmpty()
                java.awt.Toolkit.getDefaultToolkit().systemClipboard.setContents(StringSelection(text), null)
                val dir = File(System.getProperty("user.home"), "Downloads").takeIf { it.isDirectory } ?: filesDir
                val f = File(dir, "AkayTV-tanilama.txt").apply { writeText(text) }
                toast("Rapor panoya kopyalandı ve kaydedildi: ${f.path}", true)
            }
            action == Intent.ACTION_VIEW -> {
                // Harici oynatıcı: adresi .m3u olarak varsayılan uygulamaya ver
                val url = i.data.toString()
                if (!Regex("^(https?|rtsp|rtmp|udp|file):", RegexOption.IGNORE_CASE).containsMatchIn(url) || url.any { it == '\r' || it == '\n' }) throw IllegalArgumentException("Adres açılamadı")
                val f = File(cacheDir, "harici.m3u").apply { writeText("#EXTM3U\n${url.substringBefore('|')}\n") }
                java.awt.Desktop.getDesktop().open(f)
            }
            else -> Diag.log("sistem", "desteklenmeyen istek: $action")
        }
    }

    init { volume = prefs("akay_desktop").getString("volume", "100")?.toIntOrNull() ?: 100 }
}

/** Geri (Esc) yığını: en son eklenen etkin işleyici çalışır. */
object Back {
    class Entry(val action: () -> Unit) { var enabled = true }
    private val list = ArrayList<Entry>()
    fun add(e: Entry) { list.add(e) }
    fun remove(e: Entry) { list.remove(e) }
    fun dispatch(): Boolean { val e = list.lastOrNull { it.enabled } ?: return false; e.action(); return true }
}
