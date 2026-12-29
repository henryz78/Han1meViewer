package webport

import com.google.devtools.ksp.getConstructors
import com.google.devtools.ksp.getDeclaredFunctions
import com.google.devtools.ksp.processing.*
import com.google.devtools.ksp.symbol.*

/**
 * wasm 没有反射，Retrofit 动态代理与 Hilt 都跑不了，这里在编译期生成等价代码：
 * - 每个带 retrofit2.http 注解的接口 → `Xxx_Impl`，并登记到 `installRetrofitServices()`；
 * - `@HiltViewModel` / `@Singleton` / `@Provides` → `WebGraph`，供 hiltViewModel() 垫片取实例。
 */
class WebPortProcessorProvider : SymbolProcessorProvider {
    override fun create(environment: SymbolProcessorEnvironment) = WebPortProcessor(environment.codeGenerator, environment.logger)
}

class WebPortProcessor(private val gen: CodeGenerator, private val log: KSPLogger) : SymbolProcessor {
    private var done = false

    override fun process(resolver: Resolver): List<KSAnnotated> {
        if (done) return emptyList()
        done = true
        val files = resolver.getAllFiles().toList()
        val classes = files.flatMap { it.declarations.filterIsInstance<KSClassDeclaration>() }
        val deps = Dependencies(true, *files.toTypedArray())
        retrofit(classes.filter { c -> c.classKind == ClassKind.INTERFACE && c.getDeclaredFunctions().any { it.httpAnnotation() != null } }, deps)
        graph(classes, deps)
        return emptyList()
    }

    // region Retrofit

    private fun KSAnnotated.anno(name: String) = annotations.firstOrNull { it.shortName.asString() == name }
    private fun KSAnnotation.arg(name: String) = arguments.firstOrNull { it.name?.asString() == name }?.value
    private fun KSFunctionDeclaration.httpAnnotation() =
        annotations.firstOrNull { it.shortName.asString() in setOf("GET", "POST", "PUT", "DELETE", "PATCH", "HTTP") }

    private fun lit(s: Any?) = "\"" + s.toString().replace("\\", "\\\\").replace("\"", "\\\"").replace("$", "\\$") + "\""

    private fun retrofit(services: List<KSClassDeclaration>, deps: Dependencies) {
        val body = StringBuilder()
        services.forEach { s ->
            val name = s.simpleName.asString()
            body.appendLine("class ${name}_Impl(private val retrofit: retrofit2.Retrofit) : ${s.qualifiedName!!.asString()} {")
            s.getDeclaredFunctions().forEach { f -> body.appendLine(method(f)) }
            body.appendLine("}\n")
        }
        body.appendLine("fun installRetrofitServices() {")
        services.forEach { body.appendLine("    retrofit2.Retrofit.register(${it.qualifiedName!!.asString()}::class) { ${it.simpleName.asString()}_Impl(it) }") }
        body.appendLine("}")
        write("RetrofitServices", body, deps)
    }

    private fun method(f: KSFunctionDeclaration): String {
        val http = f.httpAnnotation()!!
        val kind = http.shortName.asString()
        val verb = if (kind == "HTTP") http.arg("method") else kind
        val path = http.arg(if (kind == "HTTP") "path" else "value")
        val sb = StringBuilder("    override suspend fun ${f.simpleName.asString()}(")
        sb.append(f.parameters.joinToString { "${it.name!!.asString()}: ${type(it.type.resolve())}" })
        val ret = f.returnType!!.resolve()
        sb.appendLine("): ${type(ret)} {")
        sb.appendLine("        val b = retrofit2.RequestFactory(retrofit, ${lit(verb)}, ${lit(path)})")
        if (f.anno("FormUrlEncoded") != null) sb.appendLine("        b.formEncoded()")
        if (f.anno("Multipart") != null) sb.appendLine("        b.multipart()")
        (f.anno("Headers")?.arg("value") as? List<*>)?.forEach { sb.appendLine("        b.headerLine(${lit(it)})") }
        f.parameters.forEach { p ->
            val n = p.name!!.asString()
            val a = p.annotations.first { it.shortName.asString() in setOf("Path", "Query", "Field", "Header", "Part", "Url", "Body") }
            val key = a.arguments.firstOrNull { it.name?.asString() == "value" }?.value ?: ""
            val encoded = a.arg("encoded") == true
            sb.appendLine(
                when (val k = a.shortName.asString()) {
                    "Path", "Query", "Field" -> "        b.${k.lowercase()}(${lit(key)}, $n, $encoded)"
                    "Header", "Part" -> "        b.${k.lowercase()}(${lit(key)}, $n)"
                    else -> "        b.${k.lowercase()}($n)"
                }
            )
        }
        val inner = ret.arguments.first().type!!.resolve()
        val call = if (inner.declaration.qualifiedName?.asString() == "okhttp3.ResponseBody") "b.executeRaw(${f.anno("Streaming") != null})"
        else "b.execute(kotlinx.serialization.serializer<${type(inner)}>())"
        return sb.append("        return $call\n    }").toString()
    }

    private fun type(t: KSType): String {
        val args = if (t.arguments.isEmpty()) "" else t.arguments.joinToString(", ", "<", ">") { a -> a.type?.let { type(it.resolve()) } ?: "*" }
        return t.declaration.qualifiedName!!.asString() + args + if (t.isMarkedNullable) "?" else ""
    }

    // endregion

    // region Hilt

    private fun graph(classes: List<KSClassDeclaration>, deps: Dependencies) {
        val body = StringBuilder("object WebGraph {\n")
        fun KSAnnotated.qualifier() = annotations.map { it.shortName.asString() }.firstOrNull { it == "ApplicationScope" } ?: ""
        fun key(t: KSType, q: String) = q + t.declaration.simpleName.asString()
        val known = mutableSetOf<String>()

        fun arg(p: KSValueParameter): String {
            val t = p.type.resolve()
            val n = t.declaration.simpleName.asString()
            return when {
                n == "Context" || n == "Application" -> "com.yenaly.han1meviewer.util.ext.applicationContext"
                n == "SavedStateHandle" -> "androidx.lifecycle.SavedStateHandle()"
                else -> "`${key(t, p.qualifier())}`"
            }
        }

        fun construct(c: KSClassDeclaration): String {
            val ctor = c.getConstructors().first { it.anno("Inject") != null }
            return c.qualifiedName!!.asString() + ctor.parameters.joinToString(", ", "(", ")") { arg(it) }
        }

        classes.filter { it.anno("Module") != null }.forEach { m ->
            m.getDeclaredFunctions().filter { it.anno("Provides") != null }.forEach { f ->
                val t = f.returnType!!.resolve()
                val k = key(t, f.qualifier())
                known += k
                body.appendLine("    val `$k` by lazy { ${m.qualifiedName!!.asString()}.${f.simpleName.asString()}${f.parameters.joinToString(", ", "(", ")") { arg(it) }} }")
            }
        }
        classes.filter { it.anno("Singleton") != null }.forEach { c ->
            known += c.simpleName.asString()
            body.appendLine("    val `${c.simpleName.asString()}`: ${c.qualifiedName!!.asString()} by lazy { ${construct(c)} }")
        }
        body.appendLine("\n    fun install() {")
        classes.filter { it.anno("HiltViewModel") != null }.forEach { c ->
            body.appendLine("        androidx.hilt.lifecycle.viewmodel.compose.HiltViewModels.register(${c.qualifiedName!!.asString()}::class) { ${construct(c)} }")
        }
        body.appendLine("    }\n}")
        log.info("WebGraph singletons: $known")
        write("WebGraph", body, deps)
    }

    // endregion

    private fun write(name: String, body: CharSequence, deps: Dependencies) {
        gen.createNewFile(deps, "webport.generated", name).bufferedWriter().use {
            it.write("package webport.generated\n\n$body")
        }
    }
}
