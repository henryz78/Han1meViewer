import org.gradle.api.DefaultTask
import org.gradle.api.file.ArchiveOperations
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.file.FileSystemOperations
import org.gradle.api.provider.ListProperty
import org.gradle.api.tasks.*
import java.net.URI
import java.security.MessageDigest
import javax.inject.Inject

/** 从 npm 仓库取静态文件（字体、hls.js、sqlite-wasm）。每条：「包名@版本 | 包内路径 | 输出路径 | sha256」。 */
@CacheableTask
abstract class NpmAssets : DefaultTask() {
    @get:Input abstract val assets: ListProperty<String>
    @get:Input abstract val registry: org.gradle.api.provider.Property<String>
    @get:OutputDirectory abstract val outputDir: DirectoryProperty
    @get:Inject abstract val archives: ArchiveOperations

    @TaskAction
    fun run() {
        val out = outputDir.get().asFile.apply { deleteRecursively(); mkdirs() }
        assets.get().map { it.split("|").map(String::trim) }.groupBy { it[0] }.forEach { (pkg, files) ->
            val name = pkg.substringBeforeLast('@'); val version = pkg.substringAfterLast('@')
            val tgz = temporaryDir.resolve("pkg.tgz")
            URI("${registry.get()}/$name/-/${name.substringAfterLast('/')}-$version.tgz").toURL().openStream().use { i -> tgz.outputStream().use { i.copyTo(it) } }
            val tree = archives.tarTree(archives.gzip(tgz))
            files.forEach { (_, from, to, sha) ->
                val bytes = tree.matching { include("package/$from") }.singleFile.readBytes()
                val got = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
                check(got == sha) { "$pkg $from 校验失败：$got" }
                out.resolve(to).apply { parentFile.mkdirs(); writeBytes(bytes) }
            }
            tgz.delete()
        }
    }
}
