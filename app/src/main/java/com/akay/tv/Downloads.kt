package com.akay.tv

import android.app.DownloadManager
import android.content.Context
import android.net.Uri
import android.os.Environment
import android.widget.Toast
import java.io.File

/** Çevrimdışı izleme için indirme: yalnızca doğrudan video dosyası adresleri (mp4, mkv…) indirilebilir. */
object Downloads {
    private val direct = Regex("\\.(mp4|mkv|avi|mov|m4v|webm|ts)(\\?.*)?$", RegexOption.IGNORE_CASE)

    fun canDownload(url: String): Boolean {
        val u = splitHeaders(url).first
        return u.startsWith("http", true) && direct.containsMatchIn(u)
    }

    fun dir(ctx: Context): File = File(ctx.getExternalFilesDir(Environment.DIRECTORY_MOVIES), "AkayTV").apply { mkdirs() }

    private fun safe(s: String) = s.replace(Regex("[^\\p{L}\\p{N} ._-]"), "").trim().take(80).ifEmpty { "video" }

    fun enqueue(ctx: Context, rawUrl: String, title: String) {
        val (url, headers) = splitHeaders(rawUrl)
        if (!canDownload(rawUrl)) { Toast.makeText(ctx, "Bu içerik doğrudan dosya olmadığı için indirilemez", Toast.LENGTH_LONG).show(); return }
        val ext = direct.find(url)?.groupValues?.get(1)?.lowercase() ?: "mp4"
        try {
            val r = DownloadManager.Request(Uri.parse(url)).setTitle(title).setDescription("AkayTV")
                .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
                .setDestinationInExternalFilesDir(ctx, Environment.DIRECTORY_MOVIES, "AkayTV/${safe(title)}.$ext")
            headers.forEach { (k, v) -> r.addRequestHeader(k, v) }
            (ctx.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager).enqueue(r)
            Toast.makeText(ctx, "İndirme başladı. Bildirimden izleyebilirsin; bitince Ana ekranda “İndirilenler”de görünür.", Toast.LENGTH_LONG).show()
        } catch (e: Exception) { Toast.makeText(ctx, "İndirme başlatılamadı: ${e.message}", Toast.LENGTH_LONG).show() }
    }

    /** İndirilen dosyalar, oynatılabilir film öğeleri olarak. Yarım kalan (.partial) dosyalar atlanır. */
    fun items(ctx: Context): List<Item> =
        (dir(ctx).listFiles()?.toList().orEmpty()).filter { it.isFile && it.length() > 0 && !it.name.endsWith(".partial") && direct.containsMatchIn(it.name) }
            .sortedByDescending { it.lastModified() }
            .map { Item(Kind.MOVIE, "dl:${it.name}", it.nameWithoutExtension, "", "dl", url = "file://" + it.absolutePath) }
}
