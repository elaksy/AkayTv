package androidx.compose.ui.viewinterop

import android.content.Context
import android.view.View
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext

@Composable
fun <T : View> AndroidView(factory: (Context) -> T, modifier: Modifier = Modifier, update: (T) -> Unit = {}) {
    val ctx = LocalContext.current
    val view = remember { factory(ctx) }
    var tick by remember { mutableIntStateOf(0) }
    // Her yeniden çizimde güncelle (Android'deki AndroidView davranışı)
    SideEffect { update(view) }
    view.Draw(modifier, tick)
}
