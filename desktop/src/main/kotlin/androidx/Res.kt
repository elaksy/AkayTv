package androidx.compose.ui.res

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.toComposeImageBitmap

@Composable
fun painterResource(id: Int): Painter = remember(id) {
    BitmapPainter(org.jetbrains.skia.Image.makeFromEncoded(com.akay.tv.R.bytes(id)).toComposeImageBitmap())
}
