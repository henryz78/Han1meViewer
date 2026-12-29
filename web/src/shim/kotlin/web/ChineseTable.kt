package web

/** 执行 ICU 繁简规则：每条形如 `前文{原文}后文 > 译文`，按表内顺序取第一条命中的。 */
object ChineseTable {
    private class Rule(val before: Set<Char>?, val from: String, val after: Array<Set<Char>>, val to: String)
    private var t2s: Map<Char, List<Rule>> = emptyMap()
    private var s2t: Map<Char, List<Rule>> = emptyMap()

    suspend fun load() { t2s = parse(AndroidRes.fetch("chinese-t2s.txt").decodeToString()); s2t = parse(AndroidRes.fetch("chinese-s2t.txt").decodeToString()) }

    private fun parse(text: String): Map<Char, List<Rule>> = text.lineSequence().filter { it.isNotEmpty() }.map { line ->
        val (left, to) = line.split(" > ")
        if ('{' !in left) Rule(null, left, emptyArray(), to)
        else Rule(sets(left.substringBefore('{')).firstOrNull(), left.substringAfter('{').substringBefore('}'), sets(left.substringAfter('}')).toTypedArray(), to)
    }.groupBy { it.from[0] }
    /** "[甲乙]丙" → [{甲,乙},{丙}] */
    private fun sets(s: String): List<Set<Char>> = buildList {
        var i = 0
        while (i < s.length) if (s[i] == '[') { val e = s.indexOf(']', i); add(s.substring(i + 1, e).toSet()); i = e + 1 } else add(setOf(s[i++]))
    }

    fun convert(s: String, toSimplified: Boolean): String {
        val table = if (toSimplified) t2s else s2t
        if (s.none { it in table }) return s
        val out = StringBuilder(s.length)
        var i = 0
        while (i < s.length) {
            val r = table[s[i]]?.firstOrNull { r ->
                s.startsWith(r.from, i) && (r.before == null || i > 0 && s[i - 1] in r.before) &&
                    r.after.indices.all { k -> s.getOrNull(i + r.from.length + k)?.let { it in r.after[k] } == true }
            }
            if (r == null) out.append(s[i++]) else { out.append(r.to); i += r.from.length }
        }
        return out.toString()
    }
}
