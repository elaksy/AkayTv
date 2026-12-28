package com.akay.tv

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.google.gson.JsonParser
import okhttp3.Request
import java.io.File
import java.security.KeyFactory
import java.security.MessageDigest
import java.security.Signature
import java.security.spec.X509EncodedKeySpec
import kotlin.system.exitProcess

/**
 * Windows güncellemesi. Android ile aynı depo ve AYNI imza anahtarı: kurulum dosyası GitHub'da Akay anahtarıyla
 * imzalanır, uygulama imzayı içine gömülü açık anahtarla doğrulamadan hiçbir şeyi çalıştırmaz.
 * Windows sürümleri "win-N" etiketiyle "ön sürüm" olarak yayınlanır; böylece Android'in gördüğü "son sürüm" bozulmaz.
 */
object Updater {
    private const val API = "https://api.github.com/repos/elaksy/AkayTv/releases?per_page=100"

    class Info(val code: Long, val url: String, val notes: String, val sha256: String = "", val sigUrl: String = "")

    var pending by mutableStateOf<Info?>(null)
    var progress by mutableStateOf<String?>(null)

    fun currentCode(ctx: Context): Long = BuildConfig.VERSION_CODE
    fun currentName(ctx: Context): String = BuildConfig.VERSION_NAME

    fun check(ctx: Context): Info? {
        val all = JsonParser.parseString(Http.get(API)).asJsonArray.map { it.asJsonObject }
        var best: Info? = null
        for (o in all) {
            val tag = o.str("tag_name")
            if (!tag.startsWith("win-") || o.get("draft")?.asBoolean == true) continue
            val code = tag.substringAfterLast('-').toLongOrNull() ?: continue
            if (code <= currentCode(ctx) || code <= (best?.code ?: 0L)) continue
            val assets = o.get("assets").objs()
            val exe = assets.firstOrNull { it.str("name").endsWith(".exe") } ?: continue
            val sig = assets.firstOrNull { it.str("name") == exe.str("name") + ".sig" } ?: continue
            val body = o.str("body")
            val sha = Regex("sha256:\\s*([0-9a-fA-F]{64})").find(body)?.groupValues?.get(1).orEmpty()
            best = Info(code, exe.str("browser_download_url"), body.lines().filterNot { it.startsWith("sha256:") }.joinToString("\n").trim(), sha, sig.str("browser_download_url"))
        }
        return best
    }

    fun download(ctx: Context, info: Info, onProgress: (Int) -> Unit): File {
        val dir = File(ctx.cacheDir, "updates").also { it.mkdirs(); it.listFiles()?.forEach { f -> f.delete() } }
        val out = File(dir, "AkayTV-Kurulum.exe")
        fetch(info.url, out, onProgress)
        fetch(info.sigUrl, File(dir, "AkayTV-Kurulum.exe.sig")) {}
        return out
    }

    private fun fetch(url: String, out: File, onProgress: (Int) -> Unit) {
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
    }

    /** SHA-256 özeti ve Akay imzası tutmuyorsa hata fırlatır. */
    fun verify(ctx: Context, exe: File, expectedSha: String) {
        if (BuildConfig.UPDATE_PUBKEY.isBlank()) throw RuntimeException("Güvenlik: bu derlemede imza anahtarı yok, otomatik kurulum yapılamaz")
        val md = MessageDigest.getInstance("SHA-256")
        val spec = X509EncodedKeySpec(java.util.Base64.getDecoder().decode(BuildConfig.UPDATE_PUBKEY))
        val key = try { KeyFactory.getInstance("RSA").generatePublic(spec) } catch (e: Exception) { KeyFactory.getInstance("EC").generatePublic(spec) }
        val sig = Signature.getInstance(if (key.algorithm == "RSA") "SHA256withRSA" else "SHA256withECDSA").apply { initVerify(key) }
        exe.inputStream().use { i -> val b = ByteArray(64 * 1024); while (true) { val n = i.read(b); if (n < 0) break; md.update(b, 0, n); sig.update(b, 0, n) } }
        val sum = md.digest().joinToString("") { "%02x".format(it) }
        if (expectedSha.isNotEmpty() && !sum.equals(expectedSha, true)) throw RuntimeException("Güvenlik: indirilen dosyanın özet kodu tutmuyor, kurulum iptal edildi")
        if (!sig.verify(File(exe.path + ".sig").readBytes())) throw RuntimeException("Güvenlik: güncelleme farklı bir anahtarla imzalanmış, kurulum iptal edildi")
    }

    /** Sessiz kurulumu başlatıp uygulamayı kapatır; kurulum bitince yeni sürüm kendiliğinden açılır. */
    fun install(ctx: Context, exe: File): Boolean {
        ProcessBuilder(exe.absolutePath, "/SILENT", "/SUPPRESSMSGBOXES", "/NORESTART", "/CLOSEAPPLICATIONS").start()
        exitProcess(0)
    }
}
