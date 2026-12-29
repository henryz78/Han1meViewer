import com.ibm.icu.text.Transliterator
import org.gradle.api.DefaultTask
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.tasks.*

/**
 * Android 的繁简转换来自系统 ICU（android.icu.text.Transliterator），浏览器没有这个 API。
 * 这里在构建期把同一份 ICU 规则表导出成文本，运行时由 web.ChineseTable 执行。
 */
@CacheableTask
abstract class GenerateChineseTable : DefaultTask() {
    @get:OutputDirectory abstract val outputDir: DirectoryProperty

    @TaskAction
    fun run() = mapOf("t2s" to "Traditional-Simplified", "s2t" to "Simplified-Traditional").forEach { (file, id) ->
        val rules = Transliterator.getInstance(id).toRules(false).lines().filter { " > " in it }.map { it.trim().removeSuffix(";") }
        outputDir.file("chinese-$file.txt").get().asFile.writeText(rules.joinToString("\n"))
    }
}
