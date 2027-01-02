package com.akay.tv

import android.content.Context
import android.content.Intent
import android.os.Build
import java.io.File
import java.text.SimpleDateFormat
import java.util.ArrayDeque
import java.util.Date
import java.util.Locale

/**
 * Yerel tanılama: son olayları (oynatıcı hataları, çökmeler, güncelleme hataları) cihazda tutar.
 * Hiçbir yere kendiliğinden gönderilmez; kullanıcı "Tanılama raporunu paylaş" der ve metni kendisi iletir.
 * Adreslerdeki kullanıcı adı, şifre ve sorgu parçaları (token) silinir.
 */
object Diag {
    private val buf = ArrayDeque<String>()
    private var dir: File? = null
    private val fmt = SimpleDateFormat("HH:mm:ss", Locale.US)

    fun init(ctx: Context) {
        dir = ctx.filesDir
        DiagWatch.start(ctx)
        val prev = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { t, e ->
            try {
                File(ctx.filesDir, "crash.txt").writeText(scrub("Zaman: ${Date()}\nEkran: ${DiagWatch.screen}\nİş parçacığı: ${t.name}\n${e.stackTraceToString().take(6000)}\n\nSon olaylar:\n${tail()}"))
            } catch (_: Throwable) {}
            prev?.uncaughtException(t, e)
        }
    }

    /** Adresten yalnızca sunucu adı, yol uzantısı ve şema kalır. */
    fun safe(url: String): String = try {
        val u = splitHeaders(url).first
        val uri = android.net.Uri.parse(u)
        val ext = uri.lastPathSegment?.substringAfterLast('.', "")?.take(5).orEmpty()
        "${uri.scheme}://${uri.host}${if (uri.port > 0) ":${uri.port}" else ""}/…${if (ext.isNotEmpty()) ".$ext" else ""}"
    } catch (e: Exception) { "?" }

    /** Serbest metindeki adresleri ve şifre parçalarını temizler (hata iletileri adres içerebilir). */
    fun scrub(text: String): String = text
        .replace(Regex("(?i)\\b(https?|rtsp|rtmp)://[^\\s\"')\\]]+")) { safe(it.value) }
        .replace(Regex("(?i)(username|password|token|api_key)=[^&\\s]+"), "$1=…")

    /** Günlükteki oynatıcı hata kodları ve kaç kez görüldükleri. */
    @Synchronized fun playerErrors(): List<Pair<String, Int>> =
        buf.mapNotNull { Regex("\\[oynatıcı] hata (ERROR_CODE_\\w+)").find(it)?.groupValues?.get(1) }
            .groupingBy { it }.eachCount().toList().sortedByDescending { it.second }.take(3)

    @Synchronized fun log(tag: String, msg: String) {
        buf.addLast("${fmt.format(Date())} [$tag] ${scrub(msg).take(300)}")
        while (buf.size > 300) buf.removeFirst()
    }

    @Synchronized private fun tail(n: Int = 120): String = buf.toList().takeLast(n).joinToString("\n")

    fun lastCrash(): String? = dir?.let { File(it, "crash.txt").takeIf { f -> f.exists() }?.readText() }
    fun clearCrash() { dir?.let { File(it, "crash.txt").delete() } }

    fun report(ctx: Context): String = buildString {
        appendLine("AkayTV tanılama raporu")
        appendLine("Sürüm: ${Updater.currentName(ctx)} (${Updater.currentCode(ctx)})")
        appendLine("Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT}) · ${Build.MANUFACTURER} ${Build.MODEL} · ${Build.SUPPORTED_ABIS.firstOrNull()}")
        val c = ctx.resources.configuration
        appendLine("Ekran: ${c.screenWidthDp}x${c.screenHeightDp}dp")
        appendLine("\n--- TEŞHİS ---")
        DiagWatch.findings(ctx).forEach { appendLine(it); appendLine() }
        Perf.lines().takeIf { it.isNotEmpty() }?.let { appendLine("--- YÜKLEME SÜRELERİ ---"); it.forEach { l -> appendLine(l) } }
        lastCrash()?.let { appendLine("\n--- SON ÇÖKME ---\n$it") }
        appendLine("\n--- SON OLAYLAR ---")
        appendLine(tail(200))
    }.let { scrub(it) }.take(60000)

    fun share(ctx: Context) {
        val i = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_SUBJECT, "AkayTV tanılama raporu").putExtra(Intent.EXTRA_TEXT, report(ctx))
        ctx.startActivity(Intent.createChooser(i, "Raporu paylaş").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }
}
