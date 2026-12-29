package android.icu.text

/** ICU 的繁简转换：码表来自构建期打包的 ICU/OpenCC 字表（见 web.ChineseTable）。 */
class Transliterator private constructor(private val toSimplified: Boolean) {
    fun transliterate(s: String): String = web.ChineseTable.convert(s, toSimplified)
    companion object { fun getInstance(id: String) = Transliterator(id == "Traditional-Simplified") }
}
