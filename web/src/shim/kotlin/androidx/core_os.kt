package androidx.core.os

import java.util.Locale

class LocaleListCompat private constructor(private val l: List<Locale>) {
    val isEmpty get() = l.isEmpty()
    fun get(i: Int): Locale? = l.getOrNull(i)
    override fun equals(other: Any?) = other is LocaleListCompat && other.l == l
    override fun hashCode() = l.hashCode()
    companion object { fun getEmptyLocaleList() = LocaleListCompat(emptyList()); fun forLanguageTags(t: String?) = LocaleListCompat(t.orEmpty().split(',').filter { it.isNotBlank() }.map { Locale.forLanguageTag(it.trim()) }) }
}
