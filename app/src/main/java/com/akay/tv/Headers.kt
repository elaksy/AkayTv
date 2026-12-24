package com.akay.tv

/** "adres|User-Agent=X&Referer=Y" biçimini (Kodi tarzı) adres ve başlıklara ayırır. */
fun splitHeaders(raw: String): Pair<String, Map<String, String>> {
    val i = raw.indexOf('|')
    if (i < 0) return raw to emptyMap()
    val h = LinkedHashMap<String, String>()
    raw.substring(i + 1).split('&').forEach { p ->
        val k = p.substringBefore('=', "").trim(); val v = p.substringAfter('=', "").trim()
        if (k.isNotEmpty() && v.isNotEmpty()) h[k] = try { java.net.URLDecoder.decode(v, "UTF-8") } catch (e: Exception) { v }
    }
    return raw.substring(0, i) to h
}

