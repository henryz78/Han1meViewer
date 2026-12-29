package androidx.core.text

/** 本应用只用到带颜色 / 粗体等内联标签的短文本；AnnotatedString 由 androidx.compose.ui.text.fromHtml 负责。 */
class Spanned(val html: String) : CharSequence {
    private val plain = com.fleeksoft.ksoup.Ksoup.parseBodyFragment(html).body().wholeText()
    override val length get() = plain.length
    override fun get(index: Int) = plain[index]
    override fun subSequence(startIndex: Int, endIndex: Int) = plain.subSequence(startIndex, endIndex)
    override fun toString() = plain
}
fun String.parseAsHtml(flags: Int = 0) = Spanned(this)
