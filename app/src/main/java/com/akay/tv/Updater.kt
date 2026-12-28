package com.akay.tv

import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.google.gson.JsonParser
import okhttp3.Request
import java.io.File

/** Uygulama içi güncelleme: GitHub'daki son sürümü denetler, APK'yı indirir ve kurulum ekranını açar. */
object Updater {
    private const val API = "https://api.github.com/repos/elaksy/AkayTv/releases/latest"

    class Info(val code: Long, val url: String, val notes: String, val sha256: String = "")

    /** Bekleyen güncelleme varsa arayüz bunu bir pencerede gösterir. */
    var pending by mutableStateOf<Info?>(null)
    var progress by mutableStateOf<String?>(null)

    fun currentCode(ctx: Context): Long = try {
        val pi = ctx.packageManager.getPackageInfo(ctx.packageName, 0)
        if (Build.VERSION.SDK_INT >= 28) pi.longVersionCode else @Suppress("DEPRECATION") pi.versionCode.toLong()
    } catch (e: Exception) { 0L }

    fun currentName(ctx: Context): String = try { ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName ?: "" } catch (e: Exception) { "" }

    /** Yeni sürüm varsa döndürür, yoksa null. */
    fun check(ctx: Context): Info? {
        val o = JsonParser.parseString(Http.get(API)).asJsonObject
        val tag = o.str("tag_name")
        val code = tag.substringAfterLast('-').toLongOrNull() ?: return null
        val asset = o.get("assets").objs().firstOrNull { it.str("name").endsWith(".apk") } ?: return null
        if (code <= currentCode(ctx)) return null
        val body = o.str("body")
        val sha = Regex("sha256:\\s*([0-9a-fA-F]{64})").find(body)?.groupValues?.get(1).orEmpty()
        return Info(code, asset.str("browser_download_url"), body.lines().filterNot { it.startsWith("sha256:") }.joinToString("\n").trim(), sha)
    }

    fun download(ctx: Context, url: String, onProgress: (Int) -> Unit): File {
        val dir = File(ctx.cacheDir, "updates").also { it.mkdirs(); it.listFiles()?.forEach { f -> f.delete() } }
        val out = File(dir, "AkayTV.apk")
        Http.client.newCall(Request.Builder().url(url).build()).execute().use { r ->
            if (!r.isSuccessful) throw RuntimeException("İndirme hatası: HTTP ${r.code}")
            val body = r.body ?: throw RuntimeException("Boş yanıt")
            val total = body.contentLength()
            body.byteStream().use { ins ->
                out.outputStream().use { os ->
                    val buf = ByteArray(64 * 1024); var done = 0L; var last = -1
                    while (true) {
                        val n = ins.read(buf); if (n < 0) break
                        os.write(buf, 0, n); done += n
                        if (total > 0) { val p = (done * 100 / total).toInt(); if (p != last) { last = p; onProgress(p) } }
                    }
                }
            }
        }
        return out
    }

    private fun sha256(f: File): String {
        val md = java.security.MessageDigest.getInstance("SHA-256")
        f.inputStream().use { i -> val b = ByteArray(64 * 1024); while (true) { val n = i.read(b); if (n < 0) break; md.update(b, 0, n) } }
        return md.digest().joinToString("") { "%02x".format(it) }
    }

    private fun signers(pi: android.content.pm.PackageInfo?): Set<String> {
        if (pi == null) return emptySet()
        val sigs = if (Build.VERSION.SDK_INT >= 28) pi.signingInfo?.apkContentsSigners else @Suppress("DEPRECATION") pi.signatures
        return sigs.orEmpty().map { java.security.MessageDigest.getInstance("SHA-256").digest(it.toByteArray()).joinToString("") { b -> "%02x".format(b) } }.toSet()
    }

    /** İndirilen APK, kurulu uygulamayla aynı anahtarla mı imzalanmış ve özet kodu tutuyor mu? Değilse hata fırlatır. */
    fun verify(ctx: Context, apk: File, expectedSha: String) {
        if (expectedSha.isNotEmpty() && !sha256(apk).equals(expectedSha, true)) throw RuntimeException("Güvenlik: indirilen dosyanın özet kodu tutmuyor, kurulum iptal edildi")
        val pm = ctx.packageManager
        val flags = if (Build.VERSION.SDK_INT >= 28) android.content.pm.PackageManager.GET_SIGNING_CERTIFICATES else @Suppress("DEPRECATION") android.content.pm.PackageManager.GET_SIGNATURES
        val newer = signers(pm.getPackageArchiveInfo(apk.absolutePath, flags))
        val mine = signers(pm.getPackageInfo(ctx.packageName, flags))
        if (newer.isEmpty() || newer != mine) throw RuntimeException("Güvenlik: güncelleme farklı bir anahtarla imzalanmış, kurulum iptal edildi")
    }

    /** Doğrulanmış APK'yı İndirilenler klasörüne kaydeder ve İndirilenler ekranını açar (kurulumu orada kullanıcı başlatır).
     *  Uygulama kendi kendini kurmaya çalışmaz: "paket yükleme" izni gerekmez. true = kaydedildi ve açıldı. */
    fun install(ctx: Context, apk: File): Boolean {
        try {
            val name = "AkayTV-${System.currentTimeMillis() / 1000}.apk"
            if (Build.VERSION.SDK_INT >= 29) {
                val v = android.content.ContentValues().apply {
                    put(android.provider.MediaStore.Downloads.DISPLAY_NAME, name)
                    put(android.provider.MediaStore.Downloads.MIME_TYPE, "application/vnd.android.package-archive")
                    put(android.provider.MediaStore.Downloads.RELATIVE_PATH, android.os.Environment.DIRECTORY_DOWNLOADS)
                }
                val uri = ctx.contentResolver.insert(android.provider.MediaStore.Downloads.EXTERNAL_CONTENT_URI, v) ?: return false
                ctx.contentResolver.openOutputStream(uri)?.use { os -> apk.inputStream().use { it.copyTo(os) } } ?: return false
            } else {
                val dir = android.os.Environment.getExternalStoragePublicDirectory(android.os.Environment.DIRECTORY_DOWNLOADS).also { it.mkdirs() }
                apk.copyTo(File(dir, name), overwrite = true)
            }
            android.widget.Toast.makeText(ctx, "İndirilenler klasörüne kaydedildi. AkayTV dosyasına dokunup kur.", android.widget.Toast.LENGTH_LONG).show()
            try { ctx.startActivity(Intent(android.app.DownloadManager.ACTION_VIEW_DOWNLOADS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } catch (e: Exception) { }
            return true
        } catch (e: Exception) { return false }
    }
}

/** Yayıncının sources.json dosyası: tüm kullanıcılar bu listeleri otomatik alır. */
object RemoteSources {
    private const val URL = "https://raw.githubusercontent.com/elaksy/AkayTv/main/sources.json"

    /** Başarılıysa true. Yayıncı listeleri "rm-" ile başlayan kimlikle tutulur ve hep başta durur. */
    fun sync(st: AppState): Boolean {
        val txt = Http.get(URL)
        val arr = JsonParser.parseString(txt).asJsonObject.get("sources")?.objs() ?: return false
        val remote = arr.mapNotNull { o ->
            val id = o.str("id"); val type = o.str("type").ifBlank { "m3u" }
            if (id.isBlank()) null else Account("rm-$id", o.str("name").ifBlank { id }, type, o.str("server"), o.str("user"), o.str("pass"), o.str("url"), o.str("target").ifBlank { "auto" })
        }
        if (remote.isEmpty()) return false
        st.applyRemote(remote)
        return true
    }
}
