package com.akay.tv

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.CompositionLocalProvider

/** Yalnızca ekran testi: ana ekranı uydurma örnek veriyle çizer. */
class PreviewActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val st = AppState(this)
        fun item(k: Kind, i: Int, t: String, c: String) = Item(k, "$k$i", t, if (k == Kind.LIVE) "" else "file:///android_asset/posters/poster_" + listOf("bbb", "ed", "notld", "sintel", "tos")[i % 5] + ".png", c)
        val cat = Catalog(
            mapOf(Kind.LIVE to listOf(Cat("u", "Ulusal"), Cat("s", "Spor"), Cat("b", "Belgesel"), Cat("c", "Çocuk")), Kind.MOVIE to listOf(Cat("a", "Animasyon")), Kind.SERIES to listOf(Cat("d", "Dram"))),
            mapOf(
                Kind.LIVE to (listOf("Örnek Kanal 1", "Örnek Kanal 2", "Örnek Kanal 3", "Örnek Kanal 4").mapIndexed { i, t -> item(Kind.LIVE, i, t, "u") } +
                    item(Kind.LIVE, 7, "Spor Örnek", "s") + item(Kind.LIVE, 8, "Belgesel Örnek", "b") + item(Kind.LIVE, 9, "Çocuk Örnek", "c")),
                Kind.MOVIE to (0..5).map { item(Kind.MOVIE, it, "Örnek Film ${it + 1}", "a") },
                Kind.SERIES to (0..2).map { item(Kind.SERIES, it, "Örnek Dizi ${it + 1}", "d") }
            )
        )
        val p = Profile("onizleme", "Deneme", avatar = 3)
        st.addRecent(p.id, cat.items[Kind.MOVIE]!![1]); st.setProgress(p.id, cat.items[Kind.MOVIE]!![1].key, 1_080_000)
        if (st.favs[p.id].orEmpty().isEmpty()) st.toggleFav(p.id, cat.items[Kind.MOVIE]!![2])
        addHistory(st.prefs, p.id, cat.items[Kind.SERIES]!![0])
        setContent {
            CompositionLocalProvider(LocalPrefs provides st.prefs) {
                MaterialTheme(colorScheme = darkColorScheme()) {
                    when (intent.getStringExtra("page")) {
                        "ara" -> { SearchBus.query = "örnek"; TvSearch(cat) {} }
                        "gecmis" -> TvHistory(st, p, cat) {}
                        "favori" -> TvFavorites(st, p, cat) {}
                        else -> TvDashboard(st, p, cat, {}, {}, {}, {})
                    }
                }
            }
        }
    }
}
