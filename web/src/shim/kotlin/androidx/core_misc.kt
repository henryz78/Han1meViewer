package androidx.core.net

import android.net.Uri

fun String.toUri(): Uri = Uri.parse(this)
fun java.io.File.toUri(): Uri = Uri.fromFile(this)
fun Uri.toFile(): java.io.File { require(scheme == "file") { "Uri lacks 'file' scheme: $this" }; return java.io.File(path!!) }
