package web

import android.content.ContentResolver
import android.net.Uri
import coil3.ImageLoader
import coil3.decode.DataSource
import coil3.decode.ImageSource
import coil3.fetch.FetchResult
import coil3.fetch.Fetcher
import coil3.fetch.SourceFetchResult
import coil3.request.Options
import okio.Buffer

/** 让 Coil 读虚拟文件系统：本地封面（file:// content://）与 java.io.File。 */
class VfsFetcher(private val path: String, private val options: Options) : Fetcher {
    override suspend fun fetch(): FetchResult? {
        val bytes = Vfs.blob(path, mimeOf(path))?.readBytes() ?: throw java.io.FileNotFoundException(path)
        return SourceFetchResult(ImageSource(Buffer().write(bytes), options.fileSystem), mimeOf(path), DataSource.DISK)
    }
    object Factory : Fetcher.Factory<Any> {
        override fun create(data: Any, options: Options, imageLoader: ImageLoader): Fetcher? = pathOf(data)?.let { VfsFetcher(it, options) }
        fun pathOf(d: Any): String? = when (d) {
            is java.io.File -> d.absolutePath
            is Uri -> ContentResolver.pathOf(d)
            is coil3.Uri -> ContentResolver.pathOf(Uri.parse(d.toString()))
            else -> null
        }
    }
}
