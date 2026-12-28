package com.akay.tv

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp

/** Android'de parmakla kaydırılan yatay listeler Windows'ta fareyle sürüklenir (Shift + tekerlek de çalışır). */
fun Modifier.mouseHScroll(state: ScrollState): Modifier =
    pointerInput(state) { detectHorizontalDragGestures { change, amount -> change.consume(); state.dispatchRawDelta(-amount) } }
        .horizontalScroll(state)

@Composable
fun MouseLazyRow(
    modifier: Modifier = Modifier,
    state: LazyListState = rememberLazyListState(),
    contentPadding: PaddingValues = PaddingValues(0.dp),
    reverseLayout: Boolean = false,
    horizontalArrangement: Arrangement.Horizontal = Arrangement.Start,
    verticalAlignment: Alignment.Vertical = Alignment.Top,
    content: LazyListScope.() -> Unit
) {
    LazyRow(
        modifier.pointerInput(state) { detectHorizontalDragGestures { change, amount -> change.consume(); state.dispatchRawDelta(-amount) } },
        state = state, contentPadding = contentPadding, reverseLayout = reverseLayout,
        horizontalArrangement = horizontalArrangement, verticalAlignment = verticalAlignment, content = content
    )
}

/** Android tuş kodu yerine masaüstü tuş kodu (yalnızca kanal numarası yazmak için kullanılır). */
val Any.keyCode: Int get() = (this as? java.awt.event.KeyEvent)?.keyCode ?: 0

object R {
    object mipmap { const val ic_launcher = 0 }
    object drawable {
        const val ic_pv_1 = 1; const val ic_pv_2 = 2; const val ic_pv_3 = 3
        const val ic_pv_4 = 4; const val ic_pv_5 = 5; const val ic_pv_6 = 6
    }
    fun bytes(id: Int): ByteArray =
        R::class.java.getResourceAsStream("/icons/${if (id == 0) "ic_launcher" else "ic_pv_$id"}.png")!!.use { it.readBytes() }
}
