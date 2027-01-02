package com.akay.tv

import android.app.Activity
import android.app.ActivityManager
import android.app.ApplicationExitInfo
import android.content.Context
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.os.SystemClock
import android.view.FrameMetrics
import android.view.Window
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Donma ve kasma ölçümü. Ana iş parçacığı yanıt vermediğinde o an hangi kodda olduğunu kaydeder;
 * yavaş karelerde sürenin hangi aşamada harcandığını ekran ekran sayar. Veri cihazda kalır.
 */
object DiagWatch {
    @Volatile var screen = "açılış"
    @Volatile private var foreground = false
    private var started = false
    private var file: File? = null
    private const val STALL_MS = 700L
    private const val SEP = "\u0001"

    /** Bir ekranın kare sayıları. phase: bekleme, animasyon, yerleşim, çizim, ekran kartı */
    class Frames { var total = 0; var slow = 0; var frozen = 0; val phase = LongArray(5) }
    private val frames = LinkedHashMap<String, Frames>()
    val phaseNames = listOf("ana iş parçacığı meşgul", "animasyon/girdi", "ekran yerleşimi (çok fazla öğe hesaplanıyor)", "çizim komutları (katman, gölge, ışıma)", "ekran kartı (büyük ya da üst üste çizim, büyük görsel)")

    fun start(ctx: Context) {
        if (started) return
        started = true
        file = File(ctx.filesDir, "stalls.txt")
        val main = Handler(Looper.getMainLooper())
        Thread({
            var seq = 0
            val done = java.util.concurrent.atomic.AtomicInteger(0)
            while (true) {
                try {
                    Thread.sleep(250)
                    if (!foreground) continue
                    val mine = ++seq
                    val t0 = SystemClock.uptimeMillis()
                    val at = screen
                    main.post { done.set(mine) }
                    var culprit: String? = null
                    var cause = ""
                    while (done.get() < mine && foreground) {
                        Thread.sleep(100)
                        if (SystemClock.uptimeMillis() - t0 < STALL_MS) continue
                        val st = Looper.getMainLooper().thread.stackTrace
                        val where = appFrame(st)
                        // Kendi kodumuzdaki satır bulunduysa onu tut
                        if (culprit == null || (culprit.startsWith("?") && !where.startsWith("?"))) { culprit = where; cause = category(st) }
                    }
                    val ms = SystemClock.uptimeMillis() - t0
                    if (foreground && culprit != null) save(listOf(System.currentTimeMillis().toString(), ms.toString(), at, cause, culprit).joinToString(SEP))
                } catch (e: Throwable) { }
            }
        }, "akay-tani").apply { isDaemon = true }.start()
    }

    fun resume() { foreground = true }
    fun pause() { foreground = false }

    fun watchFrames(activity: Activity) {
        if (Build.VERSION.SDK_INT < 24) return
        try {
            val t = HandlerThread("akay-kare").apply { start() }
            activity.window.addOnFrameMetricsAvailableListener(Window.OnFrameMetricsAvailableListener { _, m, _ ->
                if (m.getMetric(FrameMetrics.FIRST_DRAW_FRAME) == 1L) return@OnFrameMetricsAvailableListener
                val ms = m.getMetric(FrameMetrics.TOTAL_DURATION) / 1_000_000
                synchronized(frames) {
                    val f = frames.getOrPut(screen) { Frames() }
                    f.total++
                    if (ms > 50) {
                        f.slow++
                        if (ms > STALL_MS) f.frozen++
                        f.phase[0] += m.getMetric(FrameMetrics.UNKNOWN_DELAY_DURATION)
                        f.phase[1] += m.getMetric(FrameMetrics.ANIMATION_DURATION) + m.getMetric(FrameMetrics.INPUT_HANDLING_DURATION)
                        f.phase[2] += m.getMetric(FrameMetrics.LAYOUT_MEASURE_DURATION)
                        f.phase[3] += m.getMetric(FrameMetrics.DRAW_DURATION)
                        f.phase[4] += m.getMetric(FrameMetrics.SYNC_DURATION) + m.getMetric(FrameMetrics.COMMAND_ISSUE_DURATION) + m.getMetric(FrameMetrics.SWAP_BUFFERS_DURATION)
                    }
                }
            }, Handler(t.looper))
        } catch (e: Throwable) { }
    }

    /** Uygulamanın kendi kodundaki ilk satır; yoksa "?" ile başlayan sistem satırı. */
    fun appFrame(st: Array<StackTraceElement>): String {
        val own = st.firstOrNull { it.className.startsWith("com.akay.tv") && !it.className.contains("Diag") }
        val f = own ?: st.firstOrNull() ?: return "?bilinmiyor"
        val text = "${f.fileName ?: f.className}:${f.lineNumber} (${f.className.substringAfterLast('.').substringBefore('$')}.${f.methodName.substringBefore('$')})"
        return if (own != null) text else "?$text"
    }

    fun category(st: Array<StackTraceElement>): String {
        // Yalnızca o an çalışan kısım (kendi kodumuzdan yukarısı): alttaki çerçeve satırları nedeni yanıltmasın
        val own = st.indexOfFirst { it.className.startsWith("com.akay.tv") && !it.className.contains("Diag") }
        val top = if (own >= 0) st.take(own + 1) else st.take(12)
        val names = top.joinToString(" ") { it.className + "." + it.methodName }
        fun has(vararg k: String) = k.any { names.contains(it) }
        return when {
            has("java.lang.Thread.sleep", "java.lang.Object.wait", "Unsafe.park") -> "ana iş parçacığı bekletiliyor (bekleme/kilit)"
            has("com.google.gson") -> "büyük JSON verisi ana iş parçacığında okunuyor/yazılıyor"
            has("SharedPreferencesImpl", "QueuedWork", "java.io.File", "libcore.io", "android.database") -> "disk okuma/yazma beklemesi"
            has("java.net.", "okhttp3", "okio") -> "ağ beklemesi ana iş parçacığında"
            has("BitmapFactory", "ImageDecoder") -> "görsel açma (büyük resim)"
            has("MediaCodec", "exoplayer", "androidx.media3") -> "video oynatıcı / çözücü beklemesi"
            has("java.util.regex", "java.util.Arrays.sort", "java.util.TimSort", "kotlin.collections") -> "büyük liste tarama/sıralama"
            has("androidx.compose.ui.text", "android.text") -> "metin ölçme"
            has("androidx.compose") -> "ekranın oluşturulması (aynı anda çok fazla öğe)"
            has("BinderProxy") -> "sistem servisi beklemesi"
            else -> if (own >= 0) "uygulama kodunda uzun süren işlem" else "sistem işlemi"
        }
    }

    @Synchronized private fun save(line: String) {
        val f = file ?: return
        val old = if (f.exists()) f.readLines() else emptyList()
        f.writeText((old + line.replace("\n", " ")).takeLast(60).joinToString("\n"))
    }

    @Synchronized fun clear() { file?.delete(); synchronized(frames) { frames.clear() } }

    private class Stall(val at: Long, val ms: Long, val screen: String, val cause: String, val where: String)

    @Synchronized private fun stalls(): List<Stall> = file?.takeIf { it.exists() }?.readLines()?.mapNotNull { l ->
        val p = l.split(SEP)
        if (p.size < 5) null else Stall(p[0].toLongOrNull() ?: 0, p[1].toLongOrNull() ?: 0, p[2], p[3], p[4])
    }.orEmpty()

    /** Okunacak teşhis: her madde "ne oldu / neden / nerede". */
    fun findings(ctx: Context): List<String> {
        val out = mutableListOf<String>()
        val date = SimpleDateFormat("d.MM HH:mm", Locale.US)
        Diag.lastCrash()?.let { c ->
            val lines = c.lines()
            val error = lines.lastOrNull { it.startsWith("Caused by:") }?.removePrefix("Caused by:")?.trim()
                ?: lines.firstOrNull { it.contains("Exception") || it.contains("Error") }.orEmpty()
            val where = lines.firstOrNull { it.trim().startsWith("at com.akay.tv") }?.trim()?.removePrefix("at ").orEmpty()
            out.add("ÇÖKME\nNeden: ${error.take(200)}\nNerede: ${where.ifEmpty { "uygulama kodu dışında" }}")
        }
        stalls().groupBy { Triple(it.screen, it.cause, it.where) }.entries.sortedByDescending { e -> e.value.sumOf { it.ms } }.take(6).forEach { (k, l) ->
            val (screen, cause, where) = k
            out.add("DONMA · $screen ekranı · ${l.size} kez · en uzun ${"%.1f".format(l.maxOf { it.ms } / 1000.0)} sn · son ${date.format(Date(l.maxOf { it.at }))}\n" +
                "Neden: $cause\nNerede: ${if (where.startsWith("?")) "sistem kodu: " + where.drop(1) else where}")
        }
        synchronized(frames) {
            frames.entries.filter { it.value.total >= 60 && it.value.slow * 100 / it.value.total >= 5 }
                .sortedByDescending { it.value.slow * 100 / it.value.total }.take(5).forEach { (name, f) ->
                    val i = f.phase.indices.maxByOrNull { f.phase[it] } ?: 0
                    out.add("KASMA · $name ekranı · karelerin %${f.slow * 100 / f.total}'i yavaş (${f.slow}/${f.total}, ${f.frozen} tam donma)\nNeden: süre en çok ${phaseNames[i]} aşamasında")
                }
        }
        try {
            val am = ctx.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
            val mi = ActivityManager.MemoryInfo().also { am.getMemoryInfo(it) }
            val rt = Runtime.getRuntime()
            val used = (rt.totalMemory() - rt.freeMemory()) / 1_048_576
            val max = rt.maxMemory() / 1_048_576
            if (mi.lowMemory || used * 100 / max >= 80) out.add("BELLEK\nNeden: bellek dolmak üzere (uygulama $used/$max MB, cihazda boş ${mi.availMem / 1_048_576} MB). Çok büyük liste ya da görseller kapanmaya yol açabilir.")
            if (Build.VERSION.SDK_INT >= 30) am.getHistoricalProcessExitReasons(ctx.packageName, 0, 10).forEach { x ->
                val why = when (x.reason) {
                    ApplicationExitInfo.REASON_ANR -> "uygulama yanıt vermedi (ANR)"
                    ApplicationExitInfo.REASON_LOW_MEMORY -> "sistem bellek yetmediği için kapattı"
                    ApplicationExitInfo.REASON_CRASH_NATIVE -> "yerel kod (video çözücü vb.) çöktü"
                    else -> null
                }
                if (why != null && System.currentTimeMillis() - x.timestamp < 3 * 86_400_000L)
                    out.add("KAPANMA · ${date.format(Date(x.timestamp))}\nNeden: $why${x.description?.let { " · " + it.take(150) } ?: ""}")
            }
        } catch (e: Throwable) { }
        Diag.playerErrors().forEach { (code, n) -> out.add("OYNATICI · $n kez\nNeden: $code") }
        if (BuildConfig.DEBUG) out.add("DENEME SÜRÜMÜ\nBu 'debug' APK; yayın sürümünden belirgin biçimde yavaştır. Hız için 'AkayTV-hizli-apk' ile ölçün.")
        if (out.isEmpty()) out.add("Kayıtlı çökme, donma ya da belirgin kasma yok. Sorunu yaşadıktan hemen sonra bu ekranı açın.")
        return out.distinct()
    }
}
