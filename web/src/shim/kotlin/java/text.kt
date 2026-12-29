package java.text

import java.util.Date
import java.util.Locale

open class DateFormat internal constructor(private val pattern: String?, private val style: Pair<Int, Int>?, private val locale: Locale) {
    fun format(d: Date): String =
        if (pattern != null) java.time.format.formatPattern(pattern, d.local(), locale.toLanguageTag())
        else intlDateTime(d.time.toDouble(), locale.toLanguageTag(), STYLES[style!!.first], STYLES[style.second])
    companion object {
        const val FULL = 0; const val LONG = 1; const val MEDIUM = 2; const val SHORT = 3; const val DEFAULT = MEDIUM
        private val STYLES = listOf("full", "long", "medium", "short")
        fun getDateTimeInstance(date: Int = DEFAULT, time: Int = DEFAULT, l: Locale = Locale.getDefault()): DateFormat = DateFormat(null, date to time, l)
    }
}
class SimpleDateFormat(p: String, l: Locale = Locale.getDefault()) : DateFormat(p, null, l)

private fun intlDateTime(ms: Double, tag: String, dateStyle: String, timeStyle: String): String =
    js("new Intl.DateTimeFormat(tag, { dateStyle, timeStyle }).format(new Date(ms))")

class Collator private constructor(private val tag: String) : Comparator<String> {
    var strength = TERTIARY
    override fun compare(a: String, b: String) = collate(a, b, tag, if (strength == PRIMARY) "base" else "variant")
    companion object {
        const val PRIMARY = 0; const val SECONDARY = 1; const val TERTIARY = 2
        fun getInstance(l: Locale) = Collator(l.toLanguageTag())
    }
}
private fun collate(a: String, b: String, tag: String, sensitivity: String): Int = js("a.localeCompare(b, tag, { sensitivity })")

object Normalizer {
    enum class Form { NFC, NFD, NFKC, NFKD }
    fun normalize(s: CharSequence, f: Form): String = jsNormalize(s.toString(), f.name)
}
private fun jsNormalize(s: String, f: String): String = js("s.normalize(f)")
