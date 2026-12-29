package androidx.compose.ui.graphics

import android.graphics.Bitmap

fun Bitmap.asImageBitmap(): ImageBitmap = skia.asComposeImageBitmap()
fun ImageBitmap.asAndroidBitmap(): Bitmap = Bitmap(asSkiaBitmap())
/** coil3 的 BitmapImage.bitmap 在 web 上是 skia Bitmap。 */
fun org.jetbrains.skia.Bitmap.asImageBitmap(): ImageBitmap = asComposeImageBitmap()
