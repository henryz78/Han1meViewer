package android.graphics.drawable

open class Drawable(val bitmap: android.graphics.Bitmap? = null)
class ColorDrawable(val color: Int) : Drawable()
class Icon private constructor(val resId: Int) { companion object { fun createWithResource(c: android.content.Context, id: Int) = Icon(id) } }
