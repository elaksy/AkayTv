package com.akay.tv

const val PRESET_TR_ID = "preset-tr"
const val PRESET_OPEN_ID = "preset-open"

/** Hazır listeler: Türkiye ulusal kanalları (herkese açık iptv-org listesi) ve telifsiz film arşivi. */
val PresetTr = Account(PRESET_TR_ID, "Türkiye Ulusal Kanallar", "m3u", url = "https://iptv-org.github.io/iptv/countries/tr.m3u")
val PresetOpen = Account(PRESET_OPEN_ID, "AkayTV Telifsiz Film ve Dizi Arşivi", "builtin")

private fun poster(n: String) = "file:///android_asset/posters/$n.png"
private const val G = "https://commondatastorage.googleapis.com/gtv-videos-bucket/sample/"
private const val B = "https://download.blender.org/"

fun openCatalog(): Catalog {
    fun m(id: String, title: String, img: String, url: String, r: String) =
        Item(Kind.MOVIE, id, title, poster(img), "open", url, "mp4", "", r)
    val films = listOf(
        m("bbb", "Big Buck Bunny (2008)", "poster_bbb", B + "demo/movies/BBB/bbb_sunflower_1080p_30fps_normal.mp4", "7.2"),
        m("sintel", "Sintel (2010)", "poster_sintel", B + "durian/movies/Sintel.2010.720p.mkv", "7.5"),
        m("tos", "Tears of Steel (2012)", "poster_tos", B + "demo/movies/ToS/tears_of_steel_720p.mov", "6.4"),
        m("ed", "Elephants Dream (2006)", "poster_ed", G + "ElephantsDream.mp4", "6.0"),
        m("notld", "Night of the Living Dead (1968)", "poster_notld",
            "https://archive.org/download/PhantasmagoriaTheater-NightOfTheLivingDead1968321/PhantasmagoriaTheater-NightOfTheLivingDead1968321_512kb.mp4", "7.8")
    )
    val base = Catalog(
        mapOf(Kind.LIVE to emptyList(), Kind.MOVIE to listOf(Cat("open", "Telifsiz Filmler")), Kind.SERIES to emptyList()),
        mapOf(Kind.LIVE to emptyList(), Kind.MOVIE to films, Kind.SERIES to emptyList())
    )
    // İnternet varsa Internet Archive'daki büyük telifsiz arşiv de eklenir; yoksa yalnızca 5 film kalır.
    val ia = try { Archive.catalog() } catch (e: Exception) { return base }
    return Catalog(
        Kind.values().associateWith { base.cats[it].orEmpty() + ia.cats[it].orEmpty() },
        Kind.values().associateWith { base.items[it].orEmpty() + ia.items[it].orEmpty() }
    )
}
