package androidx.activity.compose

import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContract
import androidx.compose.runtime.*
import com.akay.tv.desktop.Back

/** Android'in Geri tuşu karşılığı: Esc. En son açılan ekran önce yakalar. */
@Composable
fun BackHandler(enabled: Boolean = true, onBack: () -> Unit) {
    val current by rememberUpdatedState(onBack)
    val entry = remember { Back.Entry { current() } }
    SideEffect { entry.enabled = enabled }
    DisposableEffect(entry) { Back.add(entry); onDispose { Back.remove(entry) } }
}

@Composable
fun <I, O> rememberLauncherForActivityResult(contract: ActivityResultContract<I, O>, onResult: (O) -> Unit): ActivityResultLauncher<I> {
    val current by rememberUpdatedState(onResult)
    return remember(contract) { ActivityResultLauncher<I> { input -> contract.run(input) { current(it) } } }
}
