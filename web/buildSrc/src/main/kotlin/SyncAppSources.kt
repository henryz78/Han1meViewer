import org.gradle.api.DefaultTask
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.provider.ListProperty
import org.gradle.api.provider.MapProperty
import org.gradle.api.tasks.*
import java.io.File

/**
 * 把 `app/src/main/java` 原样搬进 web 工程，仅做机械改写：
 * - 每个文件注入 `import jvmshim.*`（补上 JVM 默认导入的 java.lang 等；与 package 同行，行号不变）；
 * - Room 2（androidx.room）→ Room 3（androidx.room3），后者才支持 wasm；TypeConverter 随之改名为 ColumnTypeConverter。
 *
 * [replaced] 里列出的文件不搬，由 `src/wasmJsMain` 提供同包同名的 web 实现。
 * [patches] 是「文件 → 若干 (原文, 替换)」，原文找不到时直接让构建失败，避免上游改动后悄悄失效。
 */
@CacheableTask
abstract class SyncAppSources : DefaultTask() {
    @get:InputDirectory @get:PathSensitive(PathSensitivity.RELATIVE) abstract val sourceDir: DirectoryProperty
    @get:Input abstract val replaced: ListProperty<String>
    @get:Input abstract val patches: MapProperty<String, List<Pair<String, String>>>
    @get:OutputDirectory abstract val outputDir: DirectoryProperty

    @TaskAction
    fun run() {
        val src = sourceDir.get().asFile
        val out = outputDir.get().asFile.apply { deleteRecursively(); mkdirs() }
        val skip = replaced.get()
        val unused = skip.toMutableSet()
        val pendingPatches = patches.get().toMutableMap()
        src.walk().filter { it.isFile && it.extension == "kt" }.forEach { f ->
            val rel = f.relativeTo(src).invariantSeparatorsPath.removePrefix(ROOT)
            val hit = skip.firstOrNull { rel == it || (it.endsWith("/") && rel.startsWith(it)) }
            if (hit != null) { unused -= hit; return@forEach }
            var text = f.readText()
            pendingPatches.remove(rel)?.forEach { (from, to) ->
                check(text.contains(from)) { "web 补丁失效，上游已改动：$rel\n找不到：$from" }
                text = text.replace(from, to)
            }
            text = text.replace(PACKAGE) { "${it.value}; import jvmshim.*" }
                .replace("import androidx.room.", "import androidx.room3.")
                .replace(Regex("""@RequiresApi\([^)]*\)"""), "")
                .replace("import coil3.toBitmap", "import androidx.core.graphics.drawable.toBitmap")
                .replace("import coil3.imageLoader\n", "")
            if ("import coil3." in text) text = text
                .replace("ImageRequest.Builder(", "coil3.request.imageRequestBuilder(")
                .replace(" ImageLoader(context)", " coil3.request.imageLoaderOf(context)")
                .replace("ImageLoader.Builder(", "coil3.request.imageLoaderBuilder(")
                .replace(".imageLoader\n", ".let { c -> coil3.request.imageLoaderOf(c) }\n")
                .replace("SingletonImageLoader.get(", "coil3.request.imageLoaderOf(")
            if ("androidx.room3." in text) text = text.replace(TYPE_CONVERTER, "ColumnTypeConverter")
            File(out, ROOT + rel).apply { parentFile.mkdirs(); writeText(text) }
        }
        check(unused.isEmpty()) { "replaced 列表里有已不存在的文件：$unused" }
        check(pendingPatches.isEmpty()) { "patches 列表里有已不存在的文件：${pendingPatches.keys}" }
    }

    private companion object {
        const val ROOT = "com/yenaly/han1meviewer/"
        val TYPE_CONVERTER = Regex("""\bTypeConverter(?=s?\b)""")
        val PACKAGE = Regex("^package [\\w.]+", RegexOption.MULTILINE)
    }
}
