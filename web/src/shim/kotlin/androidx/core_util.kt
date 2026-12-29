package androidx.core.util

import android.util.DisplayMetrics
import android.util.SparseArray

fun <T> SparseArray<T>.isNotEmpty() = size() > 0
fun <T> SparseArray<T>.isEmpty() = size() == 0
val <T> SparseArray<T>.size: Int get() = size()
fun <T> SparseArray<T>.valueIterator(): Iterator<T> = m.keys.sorted().map { m.getValue(it) }.iterator()
fun <T> SparseArray<T>.forEach(a: (Int, T) -> Unit) = m.keys.sorted().forEach { a(it, m.getValue(it)) }
object TypedValueCompat { fun dpToPx(v: Float, m: DisplayMetrics) = v * m.density; fun spToPx(v: Float, m: DisplayMetrics) = v * m.scaledDensity }
