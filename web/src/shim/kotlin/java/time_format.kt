package java.time.format

import java.time.*
import java.util.Locale

enum class FormatStyle { FULL, LONG, MEDIUM, SHORT }
enum class TextStyle { FULL, SHORT, NARROW }

/** 只支持 app 用到的数字字段与 EEEE；本地化文本交给浏览器 Intl。 */
class DateTimeFormatter private constructor(
    private val pattern: String?, private val style: FormatStyle?, private val locale: Locale?, private val zone: ZoneId?,
) {
    fun withLocale(l: Locale) = DateTimeFormatter(pattern, style, l, zone)
    fun withZone(z: ZoneId) = DateTimeFormatter(pattern, style, locale, z)
    fun format(i: Instant) = format(i.atZone(zone ?: ZoneId.systemDefault()))
    fun format(t: TemporalAccessor): String {
        val tag = (locale ?: Locale.getDefault()).toLanguageTag()
        if (pattern == null) return t.date!!.let { intl(it.year, it.monthValue, it.dayOfMonth, tag, style!!.name.lowercase(), "") }
        return formatPattern(pattern, t, tag)
    }
    internal fun parseDate(s: String): LocalDate {
        if (pattern == null || pattern == ISO) return LocalDate.parse(s)
        fun field(f: String) = pattern.indexOf(f).takeIf { it >= 0 }?.let { s.substring(it, it + f.length).toIntOrNull() }
        return runCatching { LocalDate.of(field("yyyy")!!, field("MM")!!, field("dd")!!) }
            .getOrElse { throw DateTimeException("Text '$s' could not be parsed", it) }
    }
    companion object {
        private const val ISO = "yyyy-MM-dd"
        val ISO_LOCAL_DATE = DateTimeFormatter(ISO, null, null, null)
        fun ofPattern(p: String) = DateTimeFormatter(p, null, null, null)
        fun ofPattern(p: String, l: Locale) = DateTimeFormatter(p, null, l, null)
        fun ofLocalizedDate(s: FormatStyle) = DateTimeFormatter(null, s, null, null)
    }
}

internal fun formatPattern(pattern: String, t: TemporalAccessor, tag: String): String {
    val sb = StringBuilder()
    var i = 0
    while (i < pattern.length) {
        val c = pattern[i]
        if (c == '\'') {
            val end = pattern.indexOf('\'', i + 1).let { if (it < 0) pattern.length else it }
            sb.append(if (end == i + 1) "'" else pattern.substring(i + 1, end)); i = end + 1; continue
        }
        if (c !in 'a'..'z' && c !in 'A'..'Z') { sb.append(c); i++; continue }
        var n = 1
        while (i + n < pattern.length && pattern[i + n] == c) n++
        i += n
        fun num(v: Int) = v.toString().padStart(n, '0')
        when (c) {
            'y', 'u' -> t.yearMonth!!.year.let { sb.append(if (n == 2) (it % 100).toString().padStart(2, '0') else num(it)) }
            'M', 'L' -> if (n < 3) sb.append(num(t.yearMonth!!.monthValue)) else
                sb.append(t.yearMonth!!.let { intl(it.year, it.monthValue, 1, tag, "", if (n == 3) "M-short" else "M-long") })
            'd' -> sb.append(num(t.date!!.dayOfMonth))
            'H' -> sb.append(num(t.time!!.hour))
            'h' -> sb.append(num((t.time!!.hour + 11) % 12 + 1))
            'm' -> sb.append(num(t.time!!.minute))
            's' -> sb.append(num(t.time!!.second))
            'S' -> sb.append("0".repeat(n))
            'E' -> sb.append(t.date!!.let { intl(it.year, it.monthValue, it.dayOfMonth, tag, "", if (n < 4) "E-short" else "E-long") })
            else -> error("Unsupported pattern letter $c")
        }
    }
    return sb.toString()
}

private fun intl(y: Int, m: Int, d: Int, tag: String, dateStyle: String, field: String): String = js(
    """{
    const date = new Date(y, m - 1, d);
    const [k, w] = field.split('-');
    const o = dateStyle ? { dateStyle } : k === 'E' ? { weekday: w } : { month: w };
    return new Intl.DateTimeFormat(tag, o).format(date);
    }"""
)
