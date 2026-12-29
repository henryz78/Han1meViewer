package androidx.compose.ui.text

import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import com.fleeksoft.ksoup.Ksoup
import com.fleeksoft.ksoup.nodes.Element
import com.fleeksoft.ksoup.nodes.Node
import com.fleeksoft.ksoup.nodes.TextNode

/** Android 专有的 AnnotatedString.fromHtml：支持 br / b / i / u / a / p。 */
fun AnnotatedString.Companion.fromHtml(htmlString: String, linkStyles: TextLinkStyles? = null): AnnotatedString = buildAnnotatedString {
    fun walk(n: Node) {
        when (n) {
            is TextNode -> append(n.getWholeText())
            is Element -> {
                val kids = { n.childNodes().forEach(::walk) }
                when (n.tagName()) {
                    "br" -> append("\n")
                    "b", "strong" -> withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { kids() }
                    "i", "em" -> withStyle(SpanStyle(fontStyle = FontStyle.Italic)) { kids() }
                    "u" -> withStyle(SpanStyle(textDecoration = TextDecoration.Underline)) { kids() }
                    "a" -> withLink(LinkAnnotation.Url(n.attr("href"), linkStyles)) { kids() }
                    "p", "div" -> { if (length > 0) append("\n\n"); kids() }
                    else -> kids()
                }
            }
        }
    }
    Ksoup.parseBodyFragment(htmlString).body().childNodes().forEach(::walk)
}
