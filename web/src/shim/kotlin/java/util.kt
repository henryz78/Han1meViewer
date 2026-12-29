package java.util

import java.time.LocalDateTime
import java.time.ZoneId

class Locale(val language: String, val country: String = "", private val script: String = "") {
    fun toLanguageTag() = listOf(language, script, country).filter { it.isNotEmpty() }.joinToString("-").ifEmpty { "und" }
    fun getDisplayName(inLocale: Locale) = displayName(toLanguageTag(), inLocale.toLanguageTag())
    val displayName: String get() = getDisplayName(getDefault())
    override fun equals(other: Any?) = other is Locale && other.toLanguageTag() == toLanguageTag()
    override fun hashCode() = toLanguageTag().hashCode()
    override fun toString() = listOf(language, country).filter { it.isNotEmpty() }.joinToString("_")
    companion object {
        val US = Locale("en", "US")
        val UK = Locale("en", "GB")
        val ENGLISH = Locale("en")
        val CHINESE = Locale("zh")
        val CHINA = Locale("zh", "CN")
        val SIMPLIFIED_CHINESE = Locale("zh", "CN")
        val TRADITIONAL_CHINESE = Locale("zh", "TW")
        val TAIWAN = TRADITIONAL_CHINESE
        val JAPANESE = Locale("ja")
        val JAPAN = Locale("ja", "JP")
        val ROOT = Locale("")
        private var default: Locale? = null
        fun getDefault(): Locale = default ?: system
        fun setDefault(l: Locale) { default = l }
        /** 浏览器首选语言。 */
        val system: Locale by lazy { forLanguageTag(navigatorLanguage()) }
        fun forLanguageTag(tag: String): Locale {
            val p = tag.split('-', '_')
            return Locale(
                p[0].lowercase(), p.drop(1).firstOrNull { it.length == 2 || it.length == 3 && it.all(Char::isDigit) }?.uppercase().orEmpty(),
                p.drop(1).firstOrNull { it.length == 4 }.orEmpty(),
            )
        }
    }
}

private fun navigatorLanguage(): String = js("navigator.language || 'zh-TW'")
private fun displayName(tag: String, inTag: String): String = js("new Intl.DisplayNames([inTag], { type: 'language' }).of(tag)")

class Date(val time: Long = jvmshim.System.currentTimeMillis()) : Comparable<Date> {
    internal fun local(): LocalDateTime = java.time.Instant.ofEpochMilli(time).atZone(ZoneId.systemDefault()).toLocalDateTime()
    override fun compareTo(other: Date) = time.compareTo(other.time)
    override fun equals(other: Any?) = other is Date && other.time == time
    override fun hashCode() = time.hashCode()
}

class UUID private constructor(private val s: String) {
    override fun toString() = s
    override fun equals(other: Any?) = other is UUID && other.s == s
    override fun hashCode() = s.hashCode()
    companion object {
        @OptIn(kotlin.uuid.ExperimentalUuidApi::class) fun randomUUID() = UUID(kotlin.uuid.Uuid.random().toString())
        fun fromString(s: String) = UUID(s)
    }
}

object Collections {
    fun <T> synchronizedList(l: MutableList<T>) = l
    fun <K, V> synchronizedMap(m: MutableMap<K, V>) = m
}
