package androidx.activity.result.contract

import android.content.ContentResolver
import android.content.Intent
import android.net.Uri
import androidx.activity.ComponentActivity
import androidx.activity.result.ActivityResult
import androidx.activity.result.PickVisualMediaRequest

abstract class ActivityResultContract<I, O> { internal abstract fun run(a: ComponentActivity, input: I, cb: (O) -> Unit) }

object ActivityResultContracts {
    class StartActivityForResult : ActivityResultContract<Intent, ActivityResult>() {
        override fun run(a: ComponentActivity, input: Intent, cb: (ActivityResult) -> Unit) {
            when (input.action) {
                Intent.ACTION_OPEN_DOCUMENT_TREE -> web.Saf.pickDirectory { uri -> cb(ActivityResult(if (uri != null) -1 else 0, uri?.let { Intent(null, it) })) }
                else -> web.Activities.start(a, input, 0) { code, data -> cb(ActivityResult(code, data)) }
            }
        }
    }
    class RequestPermission : ActivityResultContract<String, Boolean>() {
        override fun run(a: ComponentActivity, input: String, cb: (Boolean) -> Unit) = web.Permissions.request(input, cb)
    }
    class PickVisualMedia : ActivityResultContract<PickVisualMediaRequest, Uri?>() {
        interface VisualMediaType
        object ImageOnly : VisualMediaType
        object VideoOnly : VisualMediaType
        object ImageAndVideo : VisualMediaType
        override fun run(a: ComponentActivity, input: PickVisualMediaRequest, cb: (Uri?) -> Unit) =
            web.pickFile(when (input.mediaType) { ImageOnly -> "image/*"; VideoOnly -> "video/*"; else -> "image/*,video/*" }, cb)
    }
    class OpenDocument : ActivityResultContract<Array<String>, Uri?>() {
        override fun run(a: ComponentActivity, input: Array<String>, cb: (Uri?) -> Unit) =
            web.pickFile(input.joinToString(",").let { if ("*/*" in it) "" else if ("json" in it) "$it,.json" else it }, cb)
    }
    class CreateDocument(private val mime: String) : ActivityResultContract<String, Uri?>() {
        override fun run(a: ComponentActivity, input: String, cb: (Uri?) -> Unit) = cb(Uri.parse(ContentResolver.SAVE + Uri.encode(input)))
    }
}
