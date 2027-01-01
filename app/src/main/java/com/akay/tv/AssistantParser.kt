package com.akay.tv

/** Sesli komutu anlayan kurallar. Android'e bağlı değildir; yapay zeka servisi ya da anahtar gerektirmez. */
sealed class Cmd {
    data class Nav(val tab: Int) : Cmd()
    data class Volume(val dir: Int) : Cmd()          // 1 aç, -1 kıs, 0 sustur
    data class Suggest(val series: Boolean?, val genre: String) : Cmd()
    data class Open(val name: String) : Cmd()
    object Unknown : Cmd()
}

object CmdParser {
    private val numbers = mapOf("bir" to "1", "iki" to "2", "üç" to "3", "dört" to "4", "beş" to "5", "alti" to "6", "yedi" to "7", "sekiz" to "8", "dokuz" to "9")
    private val filler = setOf("aç", "göster", "git", "geç", "gel", "izle", "oynat", "ara", "bul", "lütfen", "bana", "akay", "hey", "kanal", "kanali", "kanalini", "kanalina", "sayfasi", "sayfasini", "sayfasina", "filmini", "dizisini")
    private val tabs = mapOf(
        "ana sayfa" to 0, "ana sayfaya" to 0, "anasayfa" to 0, "ana ekran" to 0,
        "canli tv" to 1, "canli yayin" to 1, "canli yayinlar" to 1,
        "film" to 2, "filmler" to 2, "filmleri" to 2, "filmlere" to 2,
        "dizi" to 3, "diziler" to 3, "dizileri" to 3, "dizilere" to 3,
        "radyo" to 4, "radyoyu" to 4, "radyolar" to 4,
        "ayarlar" to 5, "ayarlari" to 5, "ayarlara" to 5,
        "eklentiler" to 6,
        "profil" to 7, "profilim" to 7, "profilimi" to 7, "favoriler" to 7, "favorilerim" to 7, "favorilerimi" to 7
    )
    private val genres = listOf("komedi", "aksiyon", "korku", "dram", "macera", "animasyon", "belgesel", "romantik", "gerilim", "bilim kurgu", "aile", "çocuk")

    /** Küçük harf (Türkçe), ı/i birleştirilir, noktalama ve kesme işaretli ekler atılır. */
    fun clean(s: String): String = s.lowercase(java.util.Locale("tr")).replace('ı', 'i')
        .replace(Regex("['’][a-zçğöşü]+"), "").replace(Regex("[^a-z0-9çğöşü]+"), " ").trim()

    /** Kanal/film adını karşılaştırma anahtarı: "TR: TRT 1 HD" ve "trt bir" aynı olur. */
    fun key(s: String): String = clean(s).split(' ').filter { it !in setOf("tr", "hd", "fhd", "uhd", "sd", "4k") }
        .joinToString("") { numbers[it] ?: it }

    fun parse(text: String): Cmd {
        val t = clean(text)
        val w = t.split(' ').filter { it.isNotEmpty() }
        if (w.isEmpty()) return Cmd.Unknown
        if (w.any { it == "ses" || it == "sesi" }) {
            if (w.any { it in setOf("kis", "azalt", "düşür") }) return Cmd.Volume(-1)
            if (w.any { it in setOf("kapat", "kes") }) return Cmd.Volume(0)
            if (w.any { it in setOf("aç", "yükselt", "artir", "arttir") }) return Cmd.Volume(1)
        }
        if (w.any { it in setOf("öner", "önerir", "öneri") } || t.contains("ne izle")) {
            val series = if (w.any { it.startsWith("dizi") }) true else if (w.any { it.startsWith("film") }) false else null
            return Cmd.Suggest(series, genres.firstOrNull { t.contains(it) }.orEmpty())
        }
        val rest = w.filter { it !in filler }.joinToString(" ")
        if (rest.isEmpty()) return Cmd.Unknown
        return tabs[rest]?.let { Cmd.Nav(it) } ?: Cmd.Open(rest)
    }

    /** En iyi eşleşmenin sırası; yoksa -1. Önce tam ad, sonra baş kısım, sonra içinde geçen. */
    fun match(query: String, titles: List<String>): Int {
        val q = key(query)
        if (q.length < 2) return -1
        val keys = titles.map { key(it) }
        keys.indexOf(q).let { if (it >= 0) return it }
        // "trt1" araması "trt10" kanalını açmasın
        fun cut(k: String, at: Int) = q.last().isDigit() && k.getOrNull(at + q.length)?.isDigit() == true
        fun best(ok: (String) -> Boolean) = keys.indices.filter { ok(keys[it]) }.minByOrNull { keys[it].length } ?: -1
        best { it.startsWith(q) && !cut(it, 0) }.let { if (it >= 0) return it }
        return if (q.length < 3) -1 else best { val i = it.indexOf(q); i >= 0 && !cut(it, i) }
    }
}
