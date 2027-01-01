package com.akay.tv

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.animateFloat
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

val Violet: Color get() = Accents[Theme.idx.coerceIn(0, Accents.lastIndex)].a
val Pink: Color get() = Accents[Theme.idx.coerceIn(0, Accents.lastIndex)].b
val Ink = Color(0xFF0E0F1A)
val AkaiGradient: Brush get() = Brush.horizontalGradient(listOf(Violet, Pink))

/** Açılış animasyonu: harfler tek tek yukarıdan süzülür, TV rozeti yaylanarak gelir, ışık çizgisi dolar. */
@Composable
fun AkaiSplash(onDone: () -> Unit) {
    val letters = "Akay"
    val prog = remember { List(letters.length) { Animatable(0f) } }
    val tv = remember { Animatable(0f) }
    val sweep = remember { Animatable(0f) }

    LaunchedEffect(Unit) {
        letters.indices.forEach { i ->
            launch { delay(i * 140L); prog[i].animateTo(1f, tween(550, easing = FastOutSlowInEasing)) }
        }
        delay(650)
        launch { tv.animateTo(1f, spring(dampingRatio = 0.45f, stiffness = Spring.StiffnessLow)) }
        sweep.animateTo(1f, tween(800, easing = FastOutSlowInEasing))
        delay(450)
        onDone()
    }

    Box(
        Modifier.fillMaxSize().background(Brush.radialGradient(listOf(Color(0xFF2A1A5E), Color(0xFF07070F)))),
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                letters.forEachIndexed { i, c ->
                    Text(
                        c.toString(), fontSize = 58.sp, fontWeight = FontWeight.Black, letterSpacing = 1.sp, color = Color.White,
                        modifier = Modifier.graphicsLayer {
                            val p = prog[i].value
                            alpha = p; translationY = (1f - p) * -70f; scaleX = 0.6f + 0.4f * p; scaleY = 0.6f + 0.4f * p
                        }
                    )
                }
                Spacer(Modifier.width(12.dp))
                Box(
                    Modifier.graphicsLayer {
                        val v = tv.value
                        scaleX = v; scaleY = v; alpha = v.coerceIn(0f, 1f)
                    }.clip(RoundedCornerShape(12.dp)).background(AkaiGradient).padding(horizontal = 14.dp, vertical = 2.dp)
                ) { Text("TV", fontSize = 46.sp, fontWeight = FontWeight.Black, color = Ink) }
            }
            Spacer(Modifier.height(18.dp))
            Box(Modifier.width(220.dp).height(3.dp).clip(RoundedCornerShape(2.dp)).background(Color(0x22FFFFFF))) {
                Box(Modifier.fillMaxHeight().fillMaxWidth(sweep.value).background(AkaiGradient))
            }
            Spacer(Modifier.height(12.dp))
            Text("Kendi akışın", color = Color.White.copy(alpha = 0.7f * sweep.value), letterSpacing = 3.sp, fontSize = 13.sp)
        }
    }
}

/** Küçük logo yazısı: Akay + gradyanlı TV rozeti. */
@Composable
fun AkaiWordmark(size: TextUnit = 22.sp) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text("Akay", fontSize = size, fontWeight = FontWeight.Black, color = Color.White)
        Spacer(Modifier.width(6.dp))
        Box(Modifier.clip(RoundedCornerShape(7.dp)).background(AkaiGradient).padding(horizontal = 7.dp)) {
            Text("TV", fontSize = size * 0.78f, fontWeight = FontWeight.Black, color = Ink)
        }
    }
}

/** Her sekmenin üstündeki başlık şeridi: logo, sayfa adı, profil avatarı. */
@Composable
fun AkaiHeader(title: String, profileName: String, onBack: (() -> Unit)? = null, avatar: Int = 0, onSettings: (() -> Unit)? = null, onProfile: () -> Unit) {
    val tv = compactUi()
    Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = if (tv) 4.dp else 10.dp), verticalAlignment = Alignment.CenterVertically) {
        if (onBack != null) {
            Text("←", Modifier.clip(androidx.compose.foundation.shape.CircleShape).tvFocus(20.dp).clickable(onClick = onBack).padding(horizontal = 10.dp, vertical = 4.dp), fontSize = 22.sp, color = Color.White)
            Spacer(Modifier.width(6.dp))
        }
        AkaiWordmark(if (tv) 16.sp else 22.sp)
        Spacer(Modifier.weight(1f))
        // dar ekranda (geri oku + logo + saat + ikonlar sığmaz) tarih gizlenir, yalnızca saat kalır
        ClockText(tv, !(onBack != null && androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp < 420))
        Spacer(Modifier.width(6.dp))
        if (onSettings != null) {
            Box(Modifier.size(if (tv) 26.dp else 32.dp).clip(androidx.compose.foundation.shape.CircleShape).border(1.dp, Color(0x33FFFFFF), androidx.compose.foundation.shape.CircleShape).tvFocus(20.dp).clickable(onClick = onSettings), contentAlignment = Alignment.Center) {
                NeonIcon(Ic.SETTINGS, LocalPrefs.current.int("iconSet", 2), if (tv) 14.dp else 18.dp)
            }
            Spacer(Modifier.width(6.dp))
        }
        Avatar(profileName, if (tv) 26.dp else 32.dp, Modifier.tvFocus().clickable(onClick = onProfile), avatar)
    }
}

/** Neon çizgi: parlayan, nefes alan gradyan ayraç. */
@Composable
fun NeonLine(modifier: Modifier = Modifier) {
    val on = Power.animOn(LocalPrefs.current)
    val a: androidx.compose.runtime.State<Float> = if (on) androidx.compose.animation.core.rememberInfiniteTransition(label = "neon").animateFloat(
        0.5f, 1f,
        androidx.compose.animation.core.infiniteRepeatable(tween(1800, easing = androidx.compose.animation.core.LinearEasing), androidx.compose.animation.core.RepeatMode.Reverse),
        label = "neonA"
    ) else remember { mutableStateOf(0.85f) }
    val vi = Violet; val pk = Pink
    // Değer yalnızca çizim aşamasında okunur: animasyon ekranı baştan oluşturmaz, pil ve işlemci yükü düşer
    Box(modifier.fillMaxWidth().height(7.dp).drawBehind {
        val v = a.value; val h = size.height; val line = 2.dp.toPx()
        drawRect(Brush.horizontalGradient(listOf(Color.Transparent, vi.copy(alpha = 0.28f * v), pk.copy(alpha = 0.28f * v), Color.Transparent)), size = androidx.compose.ui.geometry.Size(size.width, h))
        drawRect(Brush.horizontalGradient(listOf(Color.Transparent, vi.copy(alpha = v), pk.copy(alpha = v), Color.Transparent)), topLeft = androidx.compose.ui.geometry.Offset(0f, (h - line) / 2), size = androidx.compose.ui.geometry.Size(size.width, line))
    })
}

/** Her sayfada sol üstte sabit duran geri düğmesi (kaydırınca yerinden oynamaz). */
@Composable
fun FloatingBack(onClick: () -> Unit, modifier: Modifier = Modifier) {
    val c = androidx.compose.foundation.shape.CircleShape
    Box(
        modifier.padding(12.dp).size(44.dp).clip(c).background(Color(0xDD0E0F1A)).border(1.dp, AkaiGradient, c).tvFocus(22.dp).clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) { Text("←", fontSize = 20.sp, color = Color.White) }
}

/** Yüzen, yuvarlak köşeli alt menü; seçili sekme gradyanla dolar. */
val BarStyleNames = listOf("Gökkuşağı neon (hareketli)", "Tema rengi neon", "Mavi-pembe neon", "Yeşil-sarı neon", "Kırmızı-turuncu neon", "Düz (çizgisiz)")
private val BarPalettes: List<List<Color>?> = listOf(
    listOf(Color(0xFFFF3B5C), Color(0xFFFFB400), Color(0xFF38E1C6), Color(0xFF3DA9FF), Color(0xFFB86BFF), Color(0xFFFF3B5C)),
    null,
    listOf(Color(0xFF3DA9FF), Color(0xFFFF4FD8), Color(0xFF3DA9FF)),
    listOf(Color(0xFF2ECC71), Color(0xFFFFE14D), Color(0xFF2ECC71)),
    listOf(Color(0xFFFF3B5C), Color(0xFFFF9A3D), Color(0xFFFF3B5C)),
    emptyList()
)

val BarAnimNames = listOf("Neon dalga", "Spot ışığı", "Baloncuk", "Sıvı geçiş", "Kayan hap", "Sırayla")

/** Seçili sekmenin arkasındaki kayan ışık. left/right sekme sırası cinsinden kenarlardır. */
private fun DrawScope.barIndicator(anim: Int, left: Float, right: Float, n: Int, colors: List<Color>) {
    val pad = 5.dp.toPx(); val cw = (size.width - 2 * pad) / n; val h = size.height
    val cx = pad + cw * (left + right) / 2f
    val c0 = colors.first(); val c1 = colors[colors.size / 2]
    val br = Brush.horizontalGradient(listOf(c0, c1), cx - cw / 2, cx + cw / 2)
    when (anim) {
        0 -> { // alt çizgide yükselen dalga
            val by = h - 4.dp.toPx(); val top = 4.dp.toPx()
            val p = Path().apply {
                moveTo(0f, by); lineTo(cx - cw * 0.8f, by)
                cubicTo(cx - cw * 0.4f, by, cx - cw * 0.42f, top, cx, top)
                cubicTo(cx + cw * 0.42f, top, cx + cw * 0.4f, by, cx + cw * 0.8f, by)
                lineTo(size.width, by)
            }
            drawPath(p, Brush.verticalGradient(listOf(c0.copy(alpha = 0.35f), Color.Transparent), top, by))
            drawPath(p, c0.copy(alpha = 0.25f), style = Stroke(7.dp.toPx()))
            drawPath(p, br, style = Stroke(2.5.dp.toPx()))
        }
        1 -> { // yukarıdan vuran ışık konisi
            val p = Path().apply { moveTo(cx - cw * 0.18f, 0f); lineTo(cx + cw * 0.18f, 0f); lineTo(cx + cw * 0.48f, h); lineTo(cx - cw * 0.48f, h); close() }
            drawPath(p, Brush.verticalGradient(listOf(c0.copy(alpha = 0.6f), Color.Transparent)))
            drawRoundRect(c0, Offset(cx - cw * 0.2f, 0f), Size(cw * 0.4f, 4.dp.toPx()), CornerRadius(2.dp.toPx()))
        }
        2 -> { // ikonun arkasında yaylanan cam baloncuk
            val r = minOf(cw * 0.42f, h * 0.42f); val stretch = (right - left - 1f).coerceIn(0f, 1.5f)
            val o = Offset(cx - r * (1f + stretch), h / 2 - r * (1f - stretch * 0.25f)); val sz = Size(2 * r * (1f + stretch), 2 * r * (1f - stretch * 0.25f))
            drawOval(Brush.radialGradient(listOf(c0.copy(alpha = 0.55f), c1.copy(alpha = 0.18f)), Offset(cx, h / 2), r * 1.4f), o, sz)
            drawOval(br, o, sz, style = Stroke(1.5.dp.toPx()))
        }
        else -> { // 3: uzayıp toplanan sıvı, 4: kayan hap
            val x0 = pad + cw * left; val x1 = pad + cw * right
            val squeeze = if (anim == 3) ((right - left - 1f).coerceIn(0f, 2f)) * h * 0.08f else 0f
            drawRoundRect(Brush.horizontalGradient(listOf(c0, c1), x0, x1), Offset(x0, pad + squeeze), Size(x1 - x0, h - 2 * (pad + squeeze)), CornerRadius(22.dp.toPx()))
        }
    }
}

@Composable
fun AkaiBottomBar(selected: Int, onSelect: (Int) -> Unit) {
    val tv = compactUi()
    val items = listOf("🏠" to "Ana Ekran", "📺" to "Canlı TV", "🎬" to "Filmler", "🎞" to "Diziler", "📻" to "Radyo", "🧩" to "Eklentiler")
    val iconStyle = LocalPrefs.current.int("iconSet", 2)
    val shape = RoundedCornerShape(28.dp)
    val style = LocalPrefs.current.int("barStyle", 0).coerceIn(0, BarPalettes.size - 1)
    val colors = BarPalettes[style] ?: listOf(Violet, Pink, Violet)
    val neon = colors.isNotEmpty()
    val animBar = Power.animOn(LocalPrefs.current)
    val shift: androidx.compose.runtime.State<Float> = if (animBar) androidx.compose.animation.core.rememberInfiniteTransition(label = "bar").animateFloat(
        0f, 1400f,
        androidx.compose.animation.core.infiniteRepeatable(tween(6000, easing = androidx.compose.animation.core.LinearEasing)),
        label = "barShift"
    ) else remember { mutableStateOf(0f) }
    val animPref = LocalPrefs.current.int("barAnim", 5).coerceIn(0, BarAnimNames.lastIndex)
    // "Sırayla": her sekme değişiminde farklı bir geçiş
    var turn by remember { mutableIntStateOf(0) }
    var last by remember { mutableIntStateOf(selected) }
    if (selected != last) { last = selected; turn++ }
    val anim = if (animPref == BarAnimNames.lastIndex) turn % (BarAnimNames.size - 1) else animPref
    val filled = anim >= 3
    val indColors = if (neon) colors else listOf(Violet, Pink, Violet)
    val target = selected.coerceAtLeast(0).toFloat()
    // iki kenar farklı yay hızıyla gider: sıvı gibi uzayıp toplanır
    var forward by remember { mutableStateOf(true) }
    var prevTarget by remember { mutableFloatStateOf(target) }
    if (target != prevTarget) { forward = target > prevTarget; prevTarget = target }
    val fast = spring<Float>(dampingRatio = 0.75f, stiffness = 600f)
    val slow = spring<Float>(dampingRatio = 0.75f, stiffness = if (anim == 4) 600f else 180f)
    val l by animateFloatAsState(target, if (!animBar) androidx.compose.animation.core.snap() else if (forward) slow else fast, label = "barL")
    val r by animateFloatAsState(target + 1f, if (!animBar) androidx.compose.animation.core.snap() else if (forward) fast else slow, label = "barR")
    Box(Modifier.fillMaxWidth().padding(horizontal = if (tvMode()) 48.dp else 12.dp, vertical = if (tv) 3.dp else 8.dp)) {
        Row(
            Modifier.fillMaxWidth().height(androidx.compose.foundation.layout.IntrinsicSize.Min)
                .then(if (neon) Modifier.shadow(14.dp, shape, ambientColor = colors[colors.size / 2], spotColor = colors.first()) else Modifier)
                .clip(shape).background(Color(0xD912121F))
                .drawBehind { if (selected >= 0) barIndicator(anim, l, r, items.size, indColors) }
                .drawWithContent {
                    drawContent()
                    val w = (if (neon) 4.dp else 2.dp).toPx()
                    val br = if (neon) Brush.linearGradient(colors, start = androidx.compose.ui.geometry.Offset(shift.value, 0f), end = androidx.compose.ui.geometry.Offset(shift.value + 1400f, 0f), tileMode = androidx.compose.ui.graphics.TileMode.Repeated)
                        else Brush.linearGradient(listOf(Color(0x22FFFFFF), Color(0x22FFFFFF)))
                    drawRoundRect(br, cornerRadius = androidx.compose.ui.geometry.CornerRadius(28.dp.toPx()), style = androidx.compose.ui.graphics.drawscope.Stroke(w))
                }.padding(5.dp),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            items.forEachIndexed { i, (icon, label) ->
                val sel = i == selected
                val fg by animateColorAsState(if (sel) (if (filled) Ink else Color.White) else Color.White.copy(alpha = 0.75f), label = "fg")
                Column(
                    Modifier.weight(1f).fillMaxHeight().clip(RoundedCornerShape(22.dp))
                        .tvFocus().clickable { onSelect(i) }.padding(vertical = if (tv) 2.dp else 7.dp),
                    horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center
                ) {
                    NeonIcon(if (i == 5) Ic.ADDON else i, iconStyle, if (tv) 14.dp else 24.dp, sel && filled)
                    Text(label, fontSize = if (tv) 8.sp else 9.sp, color = fg, fontWeight = if (sel) FontWeight.Bold else FontWeight.Normal, maxLines = 1)
                }
            }
        }
    }
}

// ---------- Ortak bileşenler ----------
val CardBg = Color(0xFF14152A)

val AvatarEmoji = listOf("🐱", "🐶", "🦊", "🐼", "🐯", "🦁", "🐸", "🐵", "🐰", "🐨", "🐧", "🦄", "🐙", "🦉", "🐢", "🐻", "🐹", "🦋", "🐳", "🚀")
val AvatarColors = listOf(0xFFFF8A65, 0xFF4FC3F7, 0xFFFFB74D, 0xFF90A4AE, 0xFFFFD54F, 0xFFE57373, 0xFF81C784, 0xFFA1887F, 0xFFF48FB1, 0xFF9FA8DA,
    0xFF4DD0E1, 0xFFCE93D8, 0xFFBA68C8, 0xFFFFCC80, 0xFFAED581, 0xFF8D6E63, 0xFFFFAB91, 0xFF80DEEA, 0xFF64B5F6, 0xFF7986CB)

/** avatar 1..20: hazır şirin avatar; 0: baş harf. */
@Composable
fun Avatar(name: String, size: androidx.compose.ui.unit.Dp, modifier: Modifier = Modifier, avatar: Int = 0) {
    val a = avatar - 1
    if (a in AvatarEmoji.indices) {
        Box(modifier.size(size).clip(androidx.compose.foundation.shape.CircleShape).background(Color(AvatarColors[a])), contentAlignment = Alignment.Center) {
            Text(AvatarEmoji[a], fontSize = (size.value * 0.55f).sp)
        }
    } else Box(modifier.size(size).clip(androidx.compose.foundation.shape.CircleShape).background(AkaiGradient), contentAlignment = Alignment.Center) {
        Text(name.trim().take(1).uppercase().ifEmpty { "?" }, color = Ink, fontWeight = FontWeight.Black, fontSize = (size.value * 0.46f).sp)
    }
}

/** Arayüz kipi: Ayarlar/ilk ekranda seçilir; seçilmediyse cihaz TV ise TV kipi. */
fun isTvMode(pf: Prefs, ctx: android.content.Context): Boolean {
    val v = pf.str("uiMode", "")
    if (v == "tv") return true
    if (v == "mobile") return false
    if (!ctx.packageManager.hasSystemFeature("android.hardware.touchscreen")) return true
    return try { (ctx.getSystemService(android.content.Context.UI_MODE_SERVICE) as android.app.UiModeManager).currentModeType == android.content.res.Configuration.UI_MODE_TYPE_TELEVISION } catch (e: Exception) { false }
}
/** TV ya da geniş ekran (tablet): çubuklar ve kategoriler daha ince çizilir. */
@Composable
fun compactUi(): Boolean = tvMode() || androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp >= 600

@Composable
fun tvMode(): Boolean { val pf = LocalPrefs.current; return isTvMode(pf, androidx.compose.ui.platform.LocalContext.current) }

/** Sağ üstte renkli tarih ve saat. */
@Composable
fun ClockText(small: Boolean, showDate: Boolean = true) {
    val now by produceState(System.currentTimeMillis()) { while (true) { value = System.currentTimeMillis(); delay(15_000) } }
    val d = remember(now / 60000) { java.text.SimpleDateFormat("d MMM EEE", java.util.Locale("tr")).format(java.util.Date(now)) }
    val t = remember(now / 60000) { java.text.SimpleDateFormat("HH:mm", java.util.Locale("tr")).format(java.util.Date(now)) }
    Row(verticalAlignment = Alignment.CenterVertically) {
        if (showDate) { Text(d, color = Color(0xFFFFC857), fontSize = if (small) 11.sp else 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1); Spacer(Modifier.width(8.dp)) }
        Text(t, style = androidx.compose.ui.text.TextStyle(brush = AkaiGradient, fontSize = if (small) 15.sp else 18.sp, fontWeight = FontWeight.Black))
    }
}

@Composable
fun GradButton(text: String, modifier: Modifier = Modifier, enabled: Boolean = true, onClick: () -> Unit) {
    Box(
        modifier.alpha(if (enabled) 1f else 0.4f).clip(RoundedCornerShape(14.dp)).background(AkaiGradient)
            .tvFocus().clickable(enabled = enabled, onClick = onClick).padding(horizontal = 20.dp, vertical = 12.dp),
        contentAlignment = Alignment.Center
    ) { Text(text, color = Ink, fontWeight = FontWeight.Bold) }
}

@Composable
fun GhostButton(text: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Box(
        modifier.clip(RoundedCornerShape(14.dp)).border(1.dp, Color(0x33FFFFFF), RoundedCornerShape(14.dp))
            .tvFocus().clickable(onClick = onClick).padding(horizontal = 18.dp, vertical = 11.dp),
        contentAlignment = Alignment.Center
    ) { Text(text, color = Color.White, fontWeight = FontWeight.Medium) }
}

@Composable
fun SectionTitle(text: String, modifier: Modifier = Modifier) {
    Text(text, modifier, fontSize = 18.sp, fontWeight = FontWeight.Bold, color = Color.White)
}

@Composable
fun AkayCard(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(modifier.fillMaxWidth().frame(18.dp).padding(16.dp), content = content)
}

/** Kumanda odağı: odaktaki öğenin çevresinde kalın beyaz halka. */
@Composable
fun Modifier.tvFocus(radius: androidx.compose.ui.unit.Dp = 12.dp): Modifier {
    var f by remember { mutableStateOf(false) }
    val m = this.onFocusChanged { f = it.isFocused || it.hasFocus }
    return if (f) m.border(3.dp, Color.White, RoundedCornerShape(radius)) else m
}

/** Kart çerçevesi: 0 neon, 1 cam, 2 düz (Ayarlar › Görünüm). Kumanda odağında beyaz halka. */
@Composable
fun Modifier.panel(radius: androidx.compose.ui.unit.Dp = 20.dp): Modifier {
    val sh = RoundedCornerShape(radius)
    return when (LocalPrefs.current.int("cardStyle", 0)) {
        0 -> this.shadow(10.dp, sh, ambientColor = Violet, spotColor = Pink).clip(sh).background(CardBg).border(1.2.dp, AkaiGradient, sh)
        1 -> this.clip(sh).background(Color(0x1AFFFFFF)).border(1.dp, androidx.compose.ui.graphics.SolidColor(Color(0x33FFFFFF)), sh)
        else -> this.clip(sh).background(CardBg)
    }
}

/** Odak halkası ve büyüme efekti olan kart çerçevesi. */
@Composable
fun Modifier.frame(radius: androidx.compose.ui.unit.Dp = 16.dp): Modifier {
    val sh = RoundedCornerShape(radius)
    var f by remember { mutableStateOf(false) }
    val m = this.onFocusChanged { f = it.isFocused || it.hasFocus }
    val ring = if (f) m.graphicsLayer(scaleX = 1.04f, scaleY = 1.04f) else m
    val edge = if (f) androidx.compose.ui.graphics.SolidColor(Color.White) else AkaiGradient
    val w = if (f) 3.dp else 1.2.dp
    return when (LocalPrefs.current.int("cardStyle", 0)) {
        0 -> ring.shadow(10.dp, sh, ambientColor = Violet, spotColor = Pink).clip(sh).background(CardBg).border(w, edge, sh)
        1 -> ring.clip(sh).background(Color(0x1AFFFFFF)).border(if (f) 3.dp else 1.dp, if (f) androidx.compose.ui.graphics.SolidColor(Color.White) else androidx.compose.ui.graphics.SolidColor(Color(0x33FFFFFF)), sh)
        else -> ring.clip(sh).background(CardBg).border(if (f) 3.dp else 0.dp, androidx.compose.ui.graphics.SolidColor(if (f) Color.White else Color.Transparent), sh)
    }
}

fun fmtExp(s: String): String = s.toLongOrNull()?.let {
    java.text.SimpleDateFormat("dd.MM.yyyy", java.util.Locale.getDefault()).format(java.util.Date(it * 1000))
} ?: "Belirsiz"
