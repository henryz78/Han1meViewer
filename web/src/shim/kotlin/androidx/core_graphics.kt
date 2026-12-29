package androidx.core.graphics.drawable

import android.graphics.Bitmap
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Drawable

fun Int.toDrawable() = ColorDrawable(this)
fun Drawable.toBitmapOrNull(): Bitmap? = bitmap
/** 对应 coil3.toBitmap（Android 上返回 android.graphics.Bitmap）；同步任务把 import 改到这里。 */
fun coil3.Image.toBitmap(): Bitmap = Bitmap(when (this) { is coil3.BitmapImage -> bitmap; else -> org.jetbrains.skia.Bitmap().also { b ->
    b.allocN32Pixels(width, height); draw(org.jetbrains.skia.Canvas(b)) } })
