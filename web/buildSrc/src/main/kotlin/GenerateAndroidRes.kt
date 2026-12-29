import groovy.json.JsonOutput
import org.gradle.api.DefaultTask
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.tasks.*
import org.w3c.dom.Element
import org.w3c.dom.Node
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

/**
 * 把 Android `res/` 转成 web 可用的形式：
 * - `R.kt`：与 aapt 同形的 `R.string.xxx` 常量，原代码无需改动；
 * - `android-res.json`：各语言字符串 / 复数 / 数组与矢量图 XML，启动时一次加载；
 * - `res/`：位图与 raw 原样拷贝，`assets/` 拷贝全部 assets。
 *
 * id 编码：0x7f000000 | 类型序号 << 16 | 该类型内的下标。运行时（androidx.compose.ui.res 垫片）按同一规则反查。
 */
@CacheableTask
abstract class GenerateAndroidRes : DefaultTask() {
    @get:InputDirectory @get:PathSensitive(PathSensitivity.RELATIVE) abstract val resDir: DirectoryProperty
    @get:InputDirectory @get:PathSensitive(PathSensitivity.RELATIVE) abstract val assetsDir: DirectoryProperty
    @get:OutputDirectory abstract val kotlinDir: DirectoryProperty
    @get:OutputDirectory abstract val resourcesDir: DirectoryProperty

    @TaskAction
    fun run() {
        val res = resDir.get().asFile
        val out = resourcesDir.get().asFile.apply { deleteRecursively(); mkdirs() }
        val names = TYPES.associateWith { sortedSetOf<String>() }
        val colors = mutableMapOf<String, String>()
        val dimens = mutableMapOf<String, String>()
        val locales = linkedMapOf<String, MutableMap<String, MutableMap<String, Any>>>()

        res.listFiles()!!.filter { it.name == "values" || it.name in LOCALES }.sorted().forEach { dir ->
            val table = locales.getOrPut(LOCALES[dir.name] ?: "") {
                mutableMapOf("string" to mutableMapOf(), "plurals" to mutableMapOf(), "array" to mutableMapOf())
            }
            dir.listFiles()!!.filter { it.extension == "xml" }.forEach { f ->
                parse(f).children().forEach { e ->
                    val name = e.getAttribute("name")
                    when (e.tagName) {
                        "string" -> table["string"]!![name] = text(e).also { names["string"]!! += name }
                        "plurals" -> table["plurals"]!![name] =
                            e.children().associate { it.getAttribute("quantity") to text(it) }.also { names["plurals"]!! += name }
                        "string-array" -> table["array"]!![name] =
                            e.children().map(::text).also { names["array"]!! += name }
                        "color" -> { colors[name] = e.textContent.trim(); names["color"]!! += name }
                        "dimen" -> { dimens[name] = e.textContent.trim(); names["dimen"]!! += name }
                    }
                }
            }
        }

        val vectors = sortedMapOf<String, String>()
        val files = sortedMapOf<String, String>()
        fun resolve(xml: String) = xml
            .replace("\"?attr/colorPrimary\"", "\"${colors.getValue("md_theme_primary")}\"")
            .replace("\"@android:color/white\"", "\"#FFFFFFFF\"").replace("\"@android:color/black\"", "\"#FF000000\"")
            .replace("\"@android:color/transparent\"", "\"#00000000\"")
            .replace(Regex("\"@color/(\\w+)\"")) { "\"${colors[it.groupValues[1]] ?: "#FF000000"}\"" }
        listOf("drawable", "drawable-nodpi", "raw", "mipmap-anydpi", "mipmap-xxxhdpi").forEach { dirName ->
            val type = dirName.substringBefore('-')
            File(res, dirName).listFiles().orEmpty().sorted().forEach { f ->
                val name = f.name.substringBefore('.')
                names[type]!! += name
                if (f.extension == "xml") {
                    val xml = f.readText()
                    if ("<vector" in xml) vectors["$type/$name"] = resolve(xml)
                } else {
                    files["$type/$name"] = "res/$type/${f.name}"
                    f.copyTo(File(out, "res/$type/${f.name}"), overwrite = true)
                }
            }
        }
        // aboutlibraries 插件在 Android 侧生成的 raw 资源，web 工程由同名插件任务另行生成
        names["raw"]!! += "aboutlibraries"
        files["raw/aboutlibraries"] = "res/raw/aboutlibraries.json"
        assetsDir.get().asFile.copyRecursively(File(out, "assets"), overwrite = true)
        val assets = assetsDir.get().asFile.let { root ->
            root.walk().filter { it.isFile }.map { it.relativeTo(root).invariantSeparatorsPath }.sorted().toList()
        }

        File(out, "android-res.json").writeText(
            JsonOutput.toJson(
                mapOf(
                    "types" to TYPES, "names" to names.mapValues { it.value.toList() }, "locales" to locales,
                    "vectors" to vectors, "files" to files, "assets" to assets, "dimens" to dimens,
                )
            )
        )
        File(kotlinDir.get().asFile.apply { deleteRecursively(); mkdirs() }, "R.kt").writeText(buildString {
            appendLine("package com.yenaly.han1meviewer\n\nobject R {")
            TYPES.forEachIndexed { t, type ->
                appendLine("    object $type {")
                names[type]!!.forEachIndexed { i, n -> appendLine("        const val `$n`: Int = ${0x7f000000 or (t shl 16) or i}") }
                appendLine("    }")
            }
            appendLine("}")
        })
    }

    private fun parse(f: File): Element =
        DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(f).documentElement

    private fun Element.children(): List<Element> =
        (0 until childNodes.length).map(childNodes::item).filterIsInstance<Element>()

    /** 取资源文本：保留 HTML 标签（getText / parseAsHtml 用），按 aapt 规则折叠空白与反转义。CDATA 视作普通文本。 */
    private fun text(e: Element): String {
        fun Node.inner(): String = (0 until childNodes.length).joinToString("") {
            val n = childNodes.item(it)
            if (n is Element) "<${n.tagName}>${n.inner()}</${n.tagName}>" else if (n.nodeType == Node.COMMENT_NODE) "" else n.nodeValue.orEmpty()
        }
        val raw = e.inner()
        val sb = StringBuilder()
        var quoted = false
        var i = 0
        while (i < raw.length) {
            val c = raw[i]
            when {
                c == '\\' && i + 1 < raw.length -> {
                    i++
                    when (val n = raw[i]) {
                        'n' -> sb.append('\n')
                        't' -> sb.append('\t')
                        'u' -> { sb.append(raw.substring(i + 1, i + 5).toInt(16).toChar()); i += 4 }
                        else -> sb.append(n)
                    }
                }
                c == '"' -> quoted = !quoted
                !quoted && c.isWhitespace() -> if (sb.isEmpty() || sb.last() != ' ') sb.append(' ')
                else -> sb.append(c)
            }
            i++
        }
        return if (raw.trim().startsWith('"')) sb.toString() else sb.toString().trim(' ')
    }

    private companion object {
        val TYPES = listOf("string", "plurals", "array", "drawable", "raw", "mipmap", "color", "dimen")
        val LOCALES = mapOf("values-en" to "en", "values-ja" to "ja", "values-zh-rCN" to "zh-CN")
    }
}
