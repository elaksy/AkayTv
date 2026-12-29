package com.akay.tv

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.absoluteValue

/** "Sinema" film/dizi stili: yan afişleri görünen, ortadaki büyüyen kaydırmalı afiş şeridi. Özgün tasarım. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun CinemaHero(items: List<Item>, compact: Boolean, onOpen: (Item) -> Unit) {
    if (items.isEmpty()) return
    val pager = rememberPagerState { items.size }
    var touching by remember { mutableStateOf(false) }
    // Otomatik ilerleme: dokunulmuyorsa 5 saniyede bir sonraki afişe geçer
    LaunchedEffect(items, touching) {
        while (!touching) {
            delay(5000)
            if (items.size > 1) pager.animateScrollToPage((pager.currentPage + 1) % items.size, animationSpec = tween(700, easing = FastOutSlowInEasing))
        }
    }
    val sh = LocalConfiguration.current.screenHeightDp
    val h = (sh * (if (compact) 0.46f else 0.52f)).dp.coerceIn(220.dp, 560.dp)
    val side = (LocalConfiguration.current.screenWidthDp * 0.17f).dp
    Column(Modifier.fillMaxWidth().padding(top = 6.dp, bottom = 10.dp)) {
        HorizontalPager(
            pager, Modifier.fillMaxWidth().height(h).pointerInput(Unit) { detectTapGestures(onPress = { touching = true; tryAwaitRelease(); touching = false }) },
            contentPadding = PaddingValues(horizontal = side), pageSpacing = 10.dp, key = { items[it].key }
        ) { page ->
            val it = items[page]
            val off = ((pager.currentPage - page) + pager.currentPageOffsetFraction).absoluteValue.coerceIn(0f, 1f)
            Box(
                Modifier.fillMaxSize().graphicsLayer { val s = 1f - 0.10f * off; scaleX = s; scaleY = s; alpha = 1f - 0.5f * off }
                    .clip(RoundedCornerShape(24.dp)).background(Brush.verticalGradient(listOf(Color(0xFF3A2A6B), Color(0xFF151A33))))
                    .tvFocus(24.dp).clickable { onOpen(it) }
            ) {
                AsyncImage(it.image.ifEmpty { null }, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0.55f to Color.Transparent, 1f to Color(0xE6000000))))
                Column(Modifier.align(Alignment.BottomStart).padding(16.dp)) {
                    Text(it.title, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 20.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    if (it.rating.isNotBlank()) Text("★ " + it.rating, color = Color(0xFFFFC857), fontSize = 13.sp, modifier = Modifier.padding(top = 2.dp))
                }
            }
        }
        Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.Center) {
            val n = items.size.coerceAtMost(10)
            repeat(n) { i ->
                val on = (pager.currentPage % n) == i
                Box(Modifier.padding(horizontal = 3.dp).height(5.dp).width(if (on) 18.dp else 5.dp).clip(CircleShape).background(if (on) Color.White else Color.White.copy(alpha = 0.3f)))
            }
        }
    }
}

/** Kategori şeridi: seçili kategorinin altında parlayan "hap" çentiği kategoriler arasında kayarak geçer. Özgün tasarım. */
@Composable
fun SlideChips(labels: List<Pair<String, String>>, sel: String, onSel: (String) -> Unit, compact: Boolean) {
    val scroll = rememberScrollState()
    val xs = remember { mutableStateMapOf<String, Pair<Float, Float>>() }
    val target = xs[sel]
    val ax = remember { Animatable(0f) }
    val aw = remember { Animatable(0f) }
    LaunchedEffect(target) {
        val t = target ?: return@LaunchedEffect
        if (aw.value == 0f) { ax.snapTo(t.first); aw.snapTo(t.second) }
        else { kotlinx.coroutines.coroutineScope {
            launch { ax.animateTo(t.first, tween(380, easing = FastOutSlowInEasing)) }
            launch { aw.animateTo(t.second, tween(380, easing = FastOutSlowInEasing)) }
        } }
        scroll.animateScrollTo((t.first - 120f).toInt().coerceAtLeast(0), tween(380))
    }
    val dens = LocalDensity.current
    val hpx = with(dens) { (if (compact) 28.dp else 38.dp).toPx() }
    Box(Modifier.fillMaxWidth().horizontalScroll(scroll).padding(horizontal = 12.dp, vertical = 4.dp)
        .drawBehind {
            if (aw.value > 0f) {
                val r = CornerRadius(hpx / 2)
                drawRoundRect(Color(0x558B5CF6), Offset(ax.value - 6f, -4f), Size(aw.value + 12f, hpx + 8f), r)   // dış parıltı
                drawRoundRect(Brush.horizontalGradient(listOf(Color(0xFF8B5CF6), Color(0xFFEC4899)), startX = ax.value, endX = ax.value + aw.value), Offset(ax.value, 0f), Size(aw.value, hpx), r)
            }
        }) {
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            labels.forEach { (id, name) ->
                val on = id == sel
                Box(Modifier.height(if (compact) 28.dp else 38.dp).onGloballyPositioned { c -> xs[id] = c.positionInParent().x to c.size.width.toFloat() }
                    .clip(RoundedCornerShape(50)).tvFocus(50.dp).clickable { onSel(id) }.padding(horizontal = if (compact) 12.dp else 16.dp), contentAlignment = Alignment.Center) {
                    Text(name, color = if (on) Color.White else Color.White.copy(alpha = 0.7f), fontWeight = if (on) FontWeight.Bold else FontWeight.Medium, fontSize = if (compact) 12.sp else 14.sp, maxLines = 1)
                }
            }
        }
    }
}
