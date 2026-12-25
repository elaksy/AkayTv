package com.akay.tv

import java.net.URI
import java.net.URLDecoder

/** Sağlayıcının verdiği Xtream bilgilerini (sunucu/kullanıcı/şifre ya da get.php bağlantısı) düzenler. */
object XtreamLink {
    /** "example.com:8080/c/" → "http://example.com:8080"; yol, sorgu ve sondaki / atılır. */
    fun normalizeServer(raw: String): String {
        var s = raw.trim()
        if (s.isEmpty()) return s
        if (!s.contains("://")) s = "http://$s"
        return try {
            val u = URI(s)
            val host = u.host ?: return s.trimEnd('/')
            val port = if (u.port > 0) ":${u.port}" else ""
            "${u.scheme}://$host$port"
        } catch (e: Exception) { s.trimEnd('/') }
    }

    private fun query(u: URI): Map<String, String> =
        (u.rawQuery ?: "").split('&').filter { it.contains('=') }.associate {
            URLDecoder.decode(it.substringBefore('='), "UTF-8").lowercase() to URLDecoder.decode(it.substringAfter('='), "UTF-8")
        }

    /** get.php / player_api.php / panel_api.php bağlantısından (sunucu, kullanıcı, şifre) çıkarır; Xtream bağlantısı değilse null. */
    fun parse(raw: String): Triple<String, String, String>? = try {
        val u = URI(raw.trim())
        val path = (u.path ?: "").lowercase()
        if (u.host == null) null
        else if (path.endsWith("/get.php") || path.endsWith("/player_api.php") || path.endsWith("/panel_api.php") || path.endsWith("/xmltv.php")) {
            val q = query(u)
            val user = q["username"].orEmpty(); val pass = q["password"].orEmpty()
            if (user.isEmpty() || pass.isEmpty()) null else Triple(normalizeServer(raw), user, pass)
        } else null
    } catch (e: Exception) { null }

    /**
     * Hesabı girişe hazırlar: Xtream sunucu adresini temizler; "M3U adresi" olarak girilen
     * get.php?username=…&password=… bağlantısını Xtream hesabına çevirir (bitiş tarihi ve dizi bölümleri çalışsın diye).
     */
    fun prepare(a: Account): Account {
        if (a.type == "xtream") {
            parse(a.server)?.let { (s, u, p) -> return a.copy(server = s, user = u, pass = p) }
            return a.copy(server = normalizeServer(a.server))
        }
        if (a.type == "m3u" && a.url.startsWith("http", true)) {
            parse(a.url)?.let { (s, u, p) -> return a.copy(type = "xtream", server = s, user = u, pass = p, url = "") }
        }
        return a
    }
}
