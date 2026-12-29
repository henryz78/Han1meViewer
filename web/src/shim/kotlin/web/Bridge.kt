package web

import kotlinx.coroutines.await
import org.khronos.webgl.Int8Array
import org.khronos.webgl.toByteArray
import org.khronos.webgl.toInt8Array
import org.w3c.files.Blob
import org.w3c.files.File as JsFile
import kotlin.js.Promise

/** bridge.js 暴露的对象。 */
@JsName("hweb")
external object Hweb {
    val fs: JsFs
    val net: JsNet
    val files: JsFiles
    val saf: JsSaf
    val ui: JsUi
    val player: JsPlayers
}

external interface JsFs : JsAny {
    fun init(): Promise<JsArray<JsMeta>>
    fun putMeta(id: String, path: String, dir: Boolean, length: Double, mtime: Double, big: Boolean, external: Boolean)
    fun putSmall(id: String, path: String, bytes: Int8Array, mtime: Double)
    fun writeAt(id: String, pos: Double, bytes: Int8Array, onDurable: (Double) -> Unit)
    fun remove(id: String)
    fun dropData(id: String)
    fun pressure(): Promise<JsString?>?
    fun blob(id: String, length: Double, mime: String): Promise<Blob>
    fun writeBig(id: String, blob: Blob, onProgress: (Double) -> Unit): Promise<JsAny?>
    fun flush(): Promise<JsString?>
    fun estimate(): Promise<JsNumber>
}

external interface JsMeta : JsAny {
    val id: String; val path: String; val dir: Boolean; val length: Double; val mtime: Double
    val big: Boolean; val durable: Double; val bytes: Int8Array?; val external: Boolean?
}

external interface JsNet : JsAny {
    fun proxied(url: String, referer: String?): String
    fun fetch(url: String, meta: String, body: JsAny?): Promise<JsResponse>
    fun api(path: String): Promise<JsString>
}

external interface JsResponse : JsAny {
    val status: Int; val message: String; val headers: JsArray<JsString>
    fun read(): Promise<Int8Array?>
    fun cancel()
}

external interface JsFiles : JsAny {
    fun pick(accept: String, dir: Boolean): Promise<JsArray<JsFile>>
    fun bytes(f: Blob): Promise<Int8Array>
    fun save(blob: Blob, name: String)
    fun toBlob(bytes: Int8Array, mime: String): Blob
    fun url(b: Blob): String
    fun revoke(url: String)
    fun inflater(): JsInflater
}
external interface JsInflater : JsAny { fun push(b: Int8Array?); fun pull(): Promise<JsAny?> }

external interface JsSaf : JsAny {
    fun supported(): Boolean
    fun pick(): Promise<JsString?>
    fun restore(): Promise<JsSafRoot?>
    fun request(): Promise<JsBoolean>
    fun scan(): Promise<JsArray<JsMeta>>
    fun mkdir(path: String)
    fun file(path: String): Promise<Blob>
    fun write(path: String, b: Blob): Promise<JsAny?>
    fun remove(path: String)
}
external interface JsSafRoot : JsAny { val name: String; val granted: Boolean }

external interface JsUi : JsAny {
    fun openTab(url: String)
    fun share(title: String?, text: String?, blob: Blob?, name: String?): Promise<JsBoolean>
    fun copy(text: String)
    fun clipText(): String?
    fun refreshClip(): Promise<JsAny?>
    fun askClip(): Promise<JsAny?>
    fun vibrate(ms: Int)
    fun wakeLock(on: Boolean)
    fun enterFullscreen()
    fun exitFullscreen()
    fun lockOrientation(o: String?)
    fun background(css: String)
    fun brightness(v: Double)
    fun notifyState(): String
    fun askNotify(): Promise<JsBoolean>
    fun notify(id: Int, title: String, body: String, icon: String?, ongoing: Boolean, onClick: () -> Unit)
    fun cancelNotify(id: Int, onlyOngoing: Boolean)
    fun identity(title: String, icon: String)
    fun lockSupported(): Boolean
    fun unlock(title: String, saved: String?): Promise<JsString>
    fun reload()
    fun guardBack(onBack: () -> Boolean)
    fun leave()
}

fun Iterable<String>.toJsStrings(): JsArray<JsString> = JsArray<JsString>().also { a -> forEachIndexed { i, s -> a[i] = s.toJsString() } }
fun <T : JsAny?> JsArray<T>.toKList(): List<T> = List(length) { @Suppress("UNCHECKED_CAST") (this[it] as T) }

suspend fun Blob.readBytes(): ByteArray = Hweb.files.bytes(this).await<Int8Array>().toByteArray()
fun ByteArray.toBlob(mime: String): Blob = Hweb.files.toBlob(toInt8Array(), mime)

/** 站外图片 / 视频地址 → 同源代理地址（代理负责带上 Referer）。 */
fun proxied(url: String, referer: String? = null): String = Hweb.net.proxied(url, referer)

external interface JsPlayers : JsAny {
    fun create(emit: (String, Double, Double, String) -> Unit): JsPlayer
    fun host(fit: String): JsVideoHost
    fun volume(v: Double)
    fun autoPip(on: Boolean): Boolean
    fun exitPip()
}
external interface JsVideoHost : JsAny { fun place(x: Double, y: Double, w: Double, h: Double, visible: Boolean); fun dispose() }
external interface JsPlayer : JsAny {
    var referer: String?
    var route: String
    fun load(url: String, isHls: Boolean, start: Double, speed: Double, loop: Boolean, paused: Boolean)
    fun play(); fun pause(); fun seek(t: Double); fun speed(s: Double); fun loop(b: Boolean); fun wants(): Boolean
    fun position(): Double; fun duration(): Double; fun cached(): Double
    fun mount(h: JsVideoHost?); fun shaders(s: JsArray<JsString>?); fun pip(): Boolean; fun release()
}
