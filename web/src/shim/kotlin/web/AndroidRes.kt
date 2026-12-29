package web

import androidx.compose.runtime.MutableState
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.Density
import kotlinx.browser.window
import kotlinx.coroutines.DelicateCoroutinesApi
import kotlinx.coroutines.GlobalScope
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.decodeToImageBitmap
import org.jetbrains.compose.resources.decodeToImageVector
import kotlinx.coroutines.async
import kotlinx.coroutines.await
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.*
import org.khronos.webgl.ArrayBuffer
import org.khronos.webgl.Int8Array
import org.khronos.webgl.toByteArray
import org.w3c.fetch.Response
import java.util.Locale

/** 运行时资源表，数据由构建期的 GenerateAndroidRes 产出；启动时一次载入，之后全部同步读取。 */
object AndroidRes {
    @Serializable private class LocaleTable(val string: Map<String, String> = emptyMap(), val plurals: Map<String, Map<String, String>> = emptyMap(), val array: Map<String, List<String>> = emptyMap())
    @Serializable private class Table(
        val types: List<String>, val names: Map<String, List<String>>, val locales: Map<String, LocaleTable>,
        val vectors: Map<String, String>, val files: Map<String, String>, val assets: List<String>, val dimens: Map<String, String>,
    )

    private lateinit var table: Table
    val assets = HashMap<String, ByteArray>()
    private val raws = HashMap<String, ByteArray>()

    suspend fun load() = coroutineScope {
        table = Json { ignoreUnknownKeys = true }.decodeFromString<Table>(fetch("android-res.json").decodeToString())
        (table.assets.map { async { assets[it] = fetch("assets/$it") } } +
                table.files.filterKeys { it.startsWith("raw/") }.map { (k, v) -> async { raws[k] = fetch(v) } }).awaitAll()
        Unit
    }

    internal suspend fun fetch(path: String): ByteArray {
        val r = window.fetch(path).await<Response>()
        if (!r.ok) throw java.io.IOException("资源加载失败 $path: HTTP ${r.status}")
        return Int8Array(r.arrayBuffer().await<ArrayBuffer>()).toByteArray()
    }

    /** id → "type/name" */
    fun key(id: Int): String {
        val type = table.types[(id shr 16) and 0xff]
        return "$type/${table.names.getValue(type)[id and 0xffff]}"
    }

    private fun name(id: Int) = key(id).substringAfter('/')

    /** Android 资源回退链：zh-CN/zh-SG/zh-Hans → 简中；其余 zh → 默认（繁中）；en、ja；都不匹配 → 默认。 */
    private fun table(l: Locale): LocaleTable? = when (l.language) {
        "en", "ja" -> table.locales[l.language]
        "zh" -> if (l.toLanguageTag().let { "Hans" in it || it.endsWith("CN") || it.endsWith("SG") }) table.locales["zh-CN"] else null
        else -> null
    }
    private val fallback get() = table.locales.getValue("")

    fun string(id: Int, l: Locale): String = name(id).let { n -> table(l)?.string?.get(n) ?: fallback.string[n] ?: throw android.content.res.Resources.NotFoundException(n) }
    fun plural(id: Int, n: Int, l: Locale): String {
        val name = name(id)
        val t = table(l)?.plurals?.get(name)
        val items = t ?: fallback.plurals.getValue(name)
        return (if (l.language == "en" && t != null && n == 1) items["one"] else null) ?: items["other"] ?: items.values.first()
    }
    fun array(id: Int, l: Locale): List<String> = name(id).let { n -> table(l)?.array?.get(n) ?: fallback.array.getValue(n) }
    fun vector(id: Int): String? = table.vectors[key(id)]
    fun file(id: Int): String? = table.files[key(id)]
    fun raw(id: Int): ByteArray = raws.getValue(key(id))

    /** dp / sp 数值。 */
    fun dimen(id: Int): Float = if (id == 0) 0f else table.dimens.getValue(name(id)).trimEnd { it.isLetter() }.toFloat()

    private val vectorCache = HashMap<Int, ImageVector>()
    fun imageVector(id: Int): ImageVector? = vectorCache[id] ?: vector(id)?.let { x -> x.encodeToByteArray().decodeToImageVector(Density(1f)).also { vectorCache[id] = it } }

    private val bitmaps = HashMap<Int, MutableState<ImageBitmap?>>()
    fun url(id: Int) = file(id).orEmpty()

    /** 位图资源按需下载，解码后常驻。 */
    @OptIn(DelicateCoroutinesApi::class)
    fun bitmap(id: Int): State<ImageBitmap?> = bitmaps.getOrPut(id) {
        mutableStateOf<ImageBitmap?>(null).also { s -> GlobalScope.launch { runCatching { s.value = fetch(file(id) ?: throw android.content.res.Resources.NotFoundException(key(id))).decodeToImageBitmap() }.onFailure { android.util.Log.w("AndroidRes", key(id), it) } } }
    }
    /** 首屏之后预取，避免用到时闪一下。 */
    fun prefetchBitmaps() = table.files.keys.filter { it.startsWith("drawable/") || it.startsWith("mipmap/") }.forEach { k ->
        val (t, n) = k.split('/'); bitmap(0x7f000000 or (table.types.indexOf(t) shl 16) or table.names.getValue(t).indexOf(n))
    }

    /** getString 语义：去掉样式标签。 */
    fun plain(s: String): String = if ('<' in s) s.replace(Regex("</?(b|i|u|a|font|big|small|sup|sub|tt|strike|annotation|xliff:g)( [^>]*)?>"), "") else s
}
