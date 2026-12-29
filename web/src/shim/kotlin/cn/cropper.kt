package cn.mucute.compose.avatar.cropper

import android.graphics.Bitmap
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.unit.IntRect

/** 该库没有发布 wasm 产物：公共源码在构建时从 sources.jar 取出编译，这里补平台实现（app 只用方形裁剪）。 */
fun cropImage(imageBitmap: ImageBitmap, cropRect: IntRect, outputSize: Int, isCircle: Boolean): ImageBitmap {
    val src = imageBitmap.asAndroidBitmap()
    val l = cropRect.left.coerceAtLeast(0); val t = cropRect.top.coerceAtLeast(0)
    val w = cropRect.right.coerceAtMost(src.width) - l; val h = cropRect.bottom.coerceAtMost(src.height) - t
    return if (w <= 0 || h <= 0) Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888).asImageBitmap() else Bitmap.createBitmap(src, l, t, w, h).asImageBitmap()
}
