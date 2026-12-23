package com.akay.tv

import com.google.gson.JsonObject
import com.google.gson.JsonParser
import java.security.MessageDigest

/**
 * Kod ile açılan özel bölüm. Kodlar ve içerikleri depodaki codes.json dosyasında tutulur:
 * { "codes": [ { "code": "akay1", "title": "Özel", "sources": [ { "id": "a", "name": "…", "type": "m3u|json|xtream|builtin|repo", "url": "…", "target": "live|movie|series|auto" } ] } ] }
 * "code" yerine "hash" (kodun küçük harfli SHA-256 özeti) yazılırsa kod dosyada açık görünmez.
 */
object Codes {
    private const val URL = "https://raw.githubusercontent.com/elaksy/AkayTv/main/codes.json"
    const val DEFAULT_TITLE = "Özel"

    private fun sha(s: String) = MessageDigest.getInstance("SHA-256").digest(s.toByteArray()).joinToString("") { "%02x".format(it) }
    fun norm(c: String) = c.trim().lowercase().replace(" ", "")

    private fun defs(): List<JsonObject> =
        JsonParser.parseString(Http.get(URL)).asJsonObject.get("codes")?.objs().orEmpty()

    private fun matches(d: JsonObject, code: String) =
        (d.str("code").isNotBlank() && norm(d.str("code")) == code) || (d.str("hash").isNotBlank() && d.str("hash").equals(sha(code), true))

    /** Kod tanımındaki kaynaklardan hesapları üretir ("repo" türü deponun m3u/json dosyalarına açılır). */
    private fun accountsFor(d: JsonObject, code: String): List<Account> {
        val title = d.str("title").ifBlank { DEFAULT_TITLE }
        val out = mutableListOf<Account>()
        for (o in d.get("sources")?.objs().orEmpty()) {
            val id = o.str("id").ifBlank { out.size.toString() }
            val target = o.str("target").ifBlank { "auto" }
            val base = "cd-${code.take(12)}-$id"
            if (o.str("type") == "repo") {
                RepoSource.list(o.str("url")).forEachIndexed { i, f ->
                    out += Account("$base-$i", f.name.substringBeforeLast('.'), f.type, url = f.url, target = target, pack = title)
                }
            } else out += Account(base, o.str("name").ifBlank { id }, o.str("type").ifBlank { "m3u" }, o.str("server"), o.str("user"), o.str("pass"), o.str("url"), target, title)
        }
        return out
    }

    /** Kodu doğrular. Geçerliyse kayıtlı koda ekler ve bölüm adını döndürür; geçersizse null. */
    fun activate(st: AppState, raw: String): String? {
        val code = norm(raw)
        if (code.isEmpty()) return null
        val d = defs().firstOrNull { matches(it, code) } ?: return null
        val have = st.prefs.csv("codes").toMutableSet().also { it += code }
        st.prefs.set("codes", have.joinToString(","))
        syncActive(st)
        return d.str("title").ifBlank { DEFAULT_TITLE }
    }

    fun deactivate(st: AppState, code: String) {
        st.prefs.set("codes", st.prefs.csv("codes").filter { it != code }.joinToString(","))
        syncActive(st)
    }

    /** Etkin kodları güncel dosyayla eşler: değişen içerik güncellenir, dosyadan silinen/değiştirilen kodlar kapanır. */
    fun syncActive(st: AppState) {
        val active = st.prefs.csv("codes")
        if (active.isEmpty()) { st.applyCodes(emptyList(), true); return }
        val all = defs()
        val keep = mutableListOf<String>(); val accs = mutableListOf<Account>()
        for (c in active) {
            val d = all.firstOrNull { matches(it, c) } ?: continue
            keep += c
            try { accs += accountsFor(d, c) } catch (e: Exception) { }
        }
        st.prefs.set("codes", keep.joinToString(","))
        st.applyCodes(accs, true)
    }
}
