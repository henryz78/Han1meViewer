package androidx.documentfile.provider

import android.content.ContentResolver
import android.content.Context
import android.net.Uri
import java.io.File

/** SAF 文档：落在虚拟文件系统的 /saf 挂载点下，由 web.Saf 与用户选中的真实目录同步。 */
class DocumentFile private constructor(private val f: File) {
    val uri: Uri get() = web.vfsUri(f.absolutePath)
    val name: String? get() = f.name
    val type: String? get() = if (f.isDirectory) null else web.mimeOf(f.name)
    val isDirectory get() = f.isDirectory
    val isFile get() = f.isFile
    fun exists() = f.exists()
    fun length() = f.length()
    fun lastModified() = f.lastModified()
    fun canWrite() = web.Saf.writable(f)
    fun canRead() = exists()
    fun delete() = f.deleteRecursively()
    fun findFile(n: String) = File(f, n).takeIf { it.exists() }?.let(::DocumentFile)
    fun listFiles(): Array<DocumentFile> = f.listFiles().orEmpty().map(::DocumentFile).toTypedArray()
    fun createDirectory(n: String): DocumentFile? { val d = File(f, n); return if (canWrite() && (d.isDirectory || d.mkdirs())) DocumentFile(d) else null }
    fun createFile(mime: String, n: String): DocumentFile? { val x = File(f, n); return if (canWrite() && (x.exists() || x.createNewFile())) DocumentFile(x) else null }
    fun renameTo(n: String) = f.renameTo(File(f.parentFile, n))
    companion object {
        fun fromTreeUri(c: Context, u: Uri): DocumentFile? = ContentResolver.pathOf(u)?.let { DocumentFile(File(it)) }
        fun fromSingleUri(c: Context, u: Uri): DocumentFile? = fromTreeUri(c, u)
        fun fromFile(f: File) = DocumentFile(f)
    }
}
