package androidx.activity.result

import android.content.Intent
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContract
import androidx.activity.result.contract.ActivityResultContracts

class ActivityResult(val resultCode: Int, val data: Intent?)
interface ActivityResultCaller
class ActivityResultLauncher<I> internal constructor(private val go: (I) -> Unit) {
    fun launch(input: I) = go(input)
    fun unregister() {}
}
class ActivityResultRegistry internal constructor(private val activity: ComponentActivity) {
    fun <I, O> register(key: String, c: ActivityResultContract<I, O>, cb: (O) -> Unit) = ActivityResultLauncher<I> { c.run(activity, it, cb) }
}
class PickVisualMediaRequest(val mediaType: ActivityResultContracts.PickVisualMedia.VisualMediaType) {
    class Builder { private var t: ActivityResultContracts.PickVisualMedia.VisualMediaType = ActivityResultContracts.PickVisualMedia.ImageAndVideo
        fun setMediaType(x: ActivityResultContracts.PickVisualMedia.VisualMediaType) = apply { t = x }
        fun build() = PickVisualMediaRequest(t) }
}
