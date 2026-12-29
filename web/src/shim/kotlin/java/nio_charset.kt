package java.nio.charset

class Charset internal constructor(private val label: String) {
    fun name() = label
    companion object { fun forName(n: String) = Charset(n) }
}
object StandardCharsets { val UTF_8 = Charset("UTF-8") }
