package androidx.activity.result.contract

import android.content.Intent
import android.net.Uri
import androidx.activity.result.ActivityResult
import java.awt.FileDialog
import java.awt.Frame
import java.io.File
import javax.swing.SwingUtilities

abstract class ActivityResultContract<I, O> { abstract fun run(input: I, done: (O) -> Unit) }

object ActivityResultContracts {
    class OpenDocument : ActivityResultContract<Array<String>, Uri?>() {
        override fun run(input: Array<String>, done: (Uri?) -> Unit) {
            SwingUtilities.invokeLater {
                val d = FileDialog(null as Frame?, "Dosya seç", FileDialog.LOAD)
                d.isVisible = true
                val f = d.file?.let { File(d.directory, it) }
                done(f?.let { Uri.fromFile(it) })
            }
        }
    }

    /** Yalnızca sesli arama kullanır; Windows'ta yoktur, çağıran taraf yakalayıp uyarır / yazı alanını açar. */
    class StartActivityForResult : ActivityResultContract<Intent, ActivityResult>() {
        override fun run(input: Intent, done: (ActivityResult) -> Unit) = throw UnsupportedOperationException("Sesli arama yok")
    }
}
