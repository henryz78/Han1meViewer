package androidx.core.content

import android.content.Context
import android.content.ContentValues
import android.content.SharedPreferences
import android.net.Uri
import java.util.concurrent.Executor

object ContextCompat {
    fun checkSelfPermission(c: Context, p: String): Int = if (web.Permissions.granted(p)) 0 else -1
    fun getMainExecutor(c: Context) = Executor { it.run() }
    fun startActivity(c: Context, i: android.content.Intent, b: android.os.Bundle?) = c.startActivity(i)
    fun getColor(c: Context, id: Int) = 0
}
object FileProvider { fun getUriForFile(c: Context, authority: String, f: java.io.File): Uri = web.vfsUri(f.absolutePath) }
fun contentValuesOf(vararg p: Pair<String, Any?>) = ContentValues().apply { p.forEach { put(it.first, it.second) } }
inline fun SharedPreferences.edit(commit: Boolean = false, a: SharedPreferences.Editor.() -> Unit) { edit().apply(a).commit() }
inline fun <reified T : Any> Context.getSystemService(): T? = getSystemService(jvmshim.Class(T::class))
