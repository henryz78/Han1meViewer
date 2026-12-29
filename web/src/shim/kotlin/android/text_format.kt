package android.text.format

import android.content.Context

object Formatter {
    private fun fmt(n: Long, short: Boolean): String {
        var v = n.toDouble(); var u = "B"
        for (x in listOf("kB", "MB", "GB", "TB", "PB")) { if (v <= 900) break; v /= 1000; u = x }
        val digits = when { u == "B" || v >= 100 -> 0; v < 1 -> 2; v < 10 -> if (short) 1 else 2; else -> if (short) 0 else 2 }
        return jvmshim.fixed(v, digits) + " " + u
    }
    fun formatFileSize(c: Context?, n: Long) = fmt(n, false)
    fun formatShortFileSize(c: Context?, n: Long) = fmt(n, true)
}
