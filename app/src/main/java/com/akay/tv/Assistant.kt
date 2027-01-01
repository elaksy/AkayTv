package com.akay.tv

import android.content.Intent
import android.media.AudioManager
import android.speech.RecognizerIntent
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

const val ASSISTANT_KEY = "assistant"

/** Özgün maskot: TV kafalı küçük robot. Konuşurken ağzı oynar. */
@Composable
fun Mascot(size: Dp, talking: Boolean) {
    val mouth = if (talking && Power.animOn(LocalPrefs.current)) rememberInfiniteTransition(label = "talk")
        .animateFloat(0.03f, 0.13f, infiniteRepeatable(tween(220), RepeatMode.Reverse), label = "mouth").value else 0.04f
    val body = Violet; val accent = Pink
    Canvas(Modifier.size(size)) {
        val s = this.size.width
        fun box(x: Float, y: Float, w: Float, h: Float, r: Float, c: Color) =
            drawRoundRect(c, Offset(x * s, y * s), Size(w * s, h * s), CornerRadius(r * s))
        drawLine(accent, Offset(0.38f * s, 0.20f * s), Offset(0.28f * s, 0.05f * s), 0.035f * s)
        drawLine(accent, Offset(0.62f * s, 0.20f * s), Offset(0.72f * s, 0.05f * s), 0.035f * s)
        drawCircle(accent, 0.045f * s, Offset(0.28f * s, 0.06f * s))
        drawCircle(accent, 0.045f * s, Offset(0.72f * s, 0.06f * s))
        box(0.10f, 0.18f, 0.80f, 0.56f, 0.16f, body)                 // kafa (TV)
        box(0.17f, 0.25f, 0.66f, 0.42f, 0.10f, Color(0xFF14152A))    // ekran
        drawCircle(Color.White, 0.065f * s, Offset(0.36f * s, 0.41f * s))
        drawCircle(Color.White, 0.065f * s, Offset(0.64f * s, 0.41f * s))
        box(0.40f, 0.54f, 0.20f, mouth, 0.04f, accent)               // ağız
        box(0.30f, 0.76f, 0.40f, 0.18f, 0.08f, body)                 // gövde
    }
}

/** Sağ altta duran maskot; dokununca (ya da OK ile) sesli komut penceresi açılır. */
@Composable
fun AssistantOverlay(cat: Catalog?, onOpen: (Item) -> Unit, onNav: (Int) -> Unit, modifier: Modifier = Modifier, external: MutableState<Boolean>? = null) {
    val ctx = LocalContext.current
    val own = remember { mutableStateOf(false) }
    var show by external ?: own
    var said by remember { mutableStateOf("Merhaba! Mikrofona bas ve söyle: “TRT 1 aç”, “komedi film öner”, “sesi kıs”.") }
    var talking by remember { mutableStateOf(false) }
    var ready by remember { mutableStateOf(false) }
    val tts = remember { mutableStateOf<TextToSpeech?>(null) }
    DisposableEffect(Unit) {
        var engine: TextToSpeech? = null
        engine = TextToSpeech(ctx.applicationContext) { status ->
            if (status == TextToSpeech.SUCCESS) { engine?.language = java.util.Locale("tr", "TR"); ready = true }
        }
        engine.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(id: String?) { talking = true }
            override fun onDone(id: String?) { talking = false }
            @Deprecated("Deprecated in Java")
            override fun onError(id: String?) { talking = false }
        })
        tts.value = engine
        onDispose { engine.stop(); engine.shutdown() }
    }
    fun say(text: String) { said = text; if (ready) tts.value?.speak(text, TextToSpeech.QUEUE_FLUSH, null, "akay") }

    fun openItem(item: Item) { say("${item.title} açılıyor."); show = false; onOpen(item) }

    fun run(text: String) {
        val all = cat?.items?.values?.flatten().orEmpty()
        when (val c = CmdParser.parse(text)) {
            is Cmd.Nav -> { show = false; onNav(c.tab) }
            is Cmd.Volume -> {
                val am = ctx.getSystemService(android.content.Context.AUDIO_SERVICE) as AudioManager
                val dir = when (c.dir) { 1 -> AudioManager.ADJUST_RAISE; -1 -> AudioManager.ADJUST_LOWER; else -> AudioManager.ADJUST_MUTE }
                try { am.adjustStreamVolume(AudioManager.STREAM_MUSIC, dir, AudioManager.FLAG_SHOW_UI); say("Tamam.") }
                catch (e: Exception) { say("Bu cihazda sesi değiştiremiyorum.") }
            }
            is Cmd.Suggest -> {
                val kinds = when (c.series) { true -> listOf(Kind.SERIES); false -> listOf(Kind.MOVIE); null -> listOf(Kind.MOVIE, Kind.SERIES) }
                val pool = kinds.flatMap { k ->
                    val ids = cat?.cats?.get(k).orEmpty().filter { c.genre.isEmpty() || CmdParser.clean(it.name).contains(CmdParser.clean(c.genre)) }.map { it.id }.toSet()
                    cat?.items?.get(k).orEmpty().filter { c.genre.isEmpty() || it.catId in ids }
                }
                pool.randomOrNull()?.let { openItem(it) } ?: say("Listende buna uygun bir şey bulamadım.")
            }
            is Cmd.Open -> {
                val i = CmdParser.match(c.name, all.map { it.title })
                if (i >= 0) openItem(all[i]) else say("“${c.name}” bulamadım.")
            }
            Cmd.Unknown -> say("Anlayamadım, tekrar söyler misin?")
        }
    }

    val voice = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        r.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()?.let { run(it) }
    }
    fun listen() {
        tts.value?.stop(); talking = false
        try {
            voice.launch(Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE, "tr-TR"))
        } catch (e: Exception) { say("Bu cihazda sesli komut desteklenmiyor.") }
    }

    if (external == null) Box(modifier.padding(12.dp).size(52.dp).clip(CircleShape).background(Color(0xDD0E0F1A)).border(1.dp, AkaiGradient, CircleShape)
        .tvFocus(26.dp).clickable { show = true }, contentAlignment = Alignment.Center) { Mascot(40.dp, false) }

    if (show) AlertDialog(
        onDismissRequest = { tts.value?.stop(); talking = false; show = false },
        title = { Text("Akay Asistan") },
        text = {
            Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                Mascot(96.dp, talking)
                Spacer(Modifier.height(10.dp))
                Text(said, fontSize = 15.sp, textAlign = TextAlign.Center)
            }
        },
        confirmButton = { TextButton(onClick = { listen() }) { Text("🎤 Konuş") } },
        dismissButton = { TextButton(onClick = { tts.value?.stop(); talking = false; show = false }) { Text("Kapat") } }
    )
}
