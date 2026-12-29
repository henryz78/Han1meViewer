package android.graphics

import android.net.Uri
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.Image
import java.io.OutputStream

class Bitmap(val skia: org.jetbrains.skia.Bitmap) {
    enum class Config { ARGB_8888, RGB_565, HARDWARE }
    enum class CompressFormat { PNG, JPEG, WEBP }
    val width get() = skia.width
    val height get() = skia.height
    fun copy(c: Config, mutable: Boolean) = this
    companion object {
        fun createBitmap(w: Int, h: Int, c: Config) = Bitmap(org.jetbrains.skia.Bitmap().apply { allocN32Pixels(w, h); erase(0) })
        fun createBitmap(src: Bitmap, x: Int, y: Int, w: Int, h: Int): Bitmap {
            val out = createBitmap(w, h, Config.ARGB_8888)
            org.jetbrains.skia.Canvas(out.skia).drawImage(Image.makeFromBitmap(src.skia), -x.toFloat(), -y.toFloat())
            return out
        }
    }
    fun recycle() {}
    fun compress(f: CompressFormat, q: Int, out: OutputStream): Boolean {
        val fmt = when (f) { CompressFormat.PNG -> EncodedImageFormat.PNG; CompressFormat.JPEG -> EncodedImageFormat.JPEG; CompressFormat.WEBP -> EncodedImageFormat.WEBP }
        val data = Image.makeFromBitmap(skia).encodeToData(fmt, q) ?: return false
        out.write(data.bytes)
        return true
    }
}
object BitmapFactory { fun decodeByteArray(b: ByteArray, o: Int, n: Int): Bitmap? = runCatching { Bitmap(org.jetbrains.skia.Bitmap.makeFromImage(Image.makeFromEncoded(b))) }.getOrNull() }

object ImageDecoder {
    class Source(internal val bytes: ByteArray)
    fun createSource(r: android.content.ContentResolver, u: Uri) = Source(r.openInputStream(u)!!.readBytes())
    fun decodeBitmap(s: Source): Bitmap = BitmapFactory.decodeByteArray(s.bytes, 0, s.bytes.size) ?: throw java.io.IOException("Failed to create image decoder")
}

object Color { const val TRANSPARENT = 0; const val BLACK = -0x1000000; const val WHITE = -1 }
class Rect(val left: Int = 0, val top: Int = 0, val right: Int = 0, val bottom: Int = 0) { fun width() = right - left; fun height() = bottom - top }

/** 视频输出：对应页面里的 <video> / <canvas> 宿主元素。 */
class SurfaceTexture(val host: web.VideoHost)
