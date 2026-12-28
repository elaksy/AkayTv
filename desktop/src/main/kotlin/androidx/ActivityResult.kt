package androidx.activity.result

import android.content.Intent

class ActivityResultLauncher<I>(private val go: (I) -> Unit) { fun launch(input: I) = go(input) }
class ActivityResult(val resultCode: Int, val data: Intent?)
