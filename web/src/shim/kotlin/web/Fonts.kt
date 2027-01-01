package web

import androidx.compose.runtime.InternalComposeApi
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.platform.Font
import androidx.compose.ui.text.platform.WebUnresolvedSymbolsRegistry
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope

/** Compose 画布用不了系统字体：随包带上 Android 的默认字体（Roboto + Noto Sans CJK），表情字体延后加载。 */
object Fonts {
    var ready by mutableStateOf(false); private set
    private var cjk = ByteArray(0)
    private var roboto = emptyList<Pair<FontWeight, ByteArray>>()

    suspend fun load() = coroutineScope {
        val c = async { AndroidRes.fetch("fonts/NotoSansSC-Regular.ttf") }
        roboto = listOf(FontWeight.Normal to "Regular", FontWeight.Medium to "Medium", FontWeight.Bold to "Bold").map { (w, n) -> async { w to AndroidRes.fetch("fonts/Roboto-$n.ttf") } }.awaitAll()
        cjk = c.await()
    }
    suspend fun install(r: FontFamily.Resolver) {
        r.preload(FontFamily(roboto.map { (w, b) -> Font("Roboto-${w.weight}", b, w) }))
        r.preload(FontFamily(Font("NotoSansSC", cjk)))
        ready = true
    }
    /** 表情优先，其后是 Android 同样带有的符号字体（颜文字用得到）。每装好一个，让之前缺字的文本重排。 */
    @OptIn(InternalComposeApi::class)
    suspend fun loadRest(r: FontFamily.Resolver) = listOf(
        "NotoColorEmoji", "NotoSansKR", "NotoSans", "NotoSansSymbols", "NotoSansSymbols2", "NotoSansMath", "NotoSansThai", "NotoSansKannada", "NotoSansCanadianAboriginal", "NotoSansArmenian", "NotoSansGeorgian",
    ).forEach { n -> runCatching { r.preload(FontFamily(Font(n, AndroidRes.fetch("fonts/$n.ttf")))); WebUnresolvedSymbolsRegistry.onNewFontInstalled() } }
}
