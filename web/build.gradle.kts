@file:OptIn(org.jetbrains.kotlin.gradle.ExperimentalWasmDsl::class)

import org.jetbrains.kotlin.gradle.tasks.KotlinCompileTool

plugins {
    kotlin("multiplatform") version "2.5.0"
    kotlin("jvm") version "2.5.0" apply false
    kotlin("plugin.serialization") version "2.5.0"
    kotlin("plugin.compose") version "2.5.0"
    id("org.jetbrains.compose") version "1.13.0"
    id("com.google.devtools.ksp") version "2.3.15"
    id("com.mikepenz.aboutlibraries.plugin") version "15.3.0"
}

// ------------------------------------------------------------------ 从 Android 工程同步源码与资源

val app = file("../app")
val gen = layout.buildDirectory.dir("generated/web")

val syncAppSources = tasks.register<SyncAppSources>("syncAppSources") {
    sourceDir = app.resolve("src/main/java")
    outputDir = gen.map { it.dir("app") }
    replaced = WebPort.replaced
    patches = WebPort.patches
}

val generateAndroidRes = tasks.register<GenerateAndroidRes>("generateAndroidRes") {
    resDir = app.resolve("src/main/res")
    assetsDir = app.resolve("src/main/assets")
    kotlinDir = gen.map { it.dir("r") }
    resourcesDir = gen.map { it.dir("res") }
}

val generateBuildConfig = tasks.register<GenerateBuildConfig>("generateBuildConfig") {
    val script = app.resolve("build.gradle.kts").readText()
    val (major, minor, patch) = Regex("""createVersion\(major = (\d+), minor = (\d+), patch = (\d+)\)""").find(script)!!.destructured
    fun git(vararg a: String) = providers.exec { commandLine("git", *a) }.standardOutput.asText.map { it.trim() }
    versionPrefix = "$major.$minor.$patch"
    versionCode = git("log", "-1", "--format=%cd", "--date=format-local:%y%m%d%H").map { it.toInt() }
    commitSha = git("rev-parse", "--short=7", "HEAD")
    outputDir = gen.map { it.dir("buildconfig") }
}

val generateChineseTable = tasks.register<GenerateChineseTable>("generateChineseTable") { outputDir = gen.map { it.dir("chinese") } }

// 头像裁剪库没有 wasm 产物，直接编译它发布的公共源码
val cropperSources = configurations.create("cropperSources") { isTransitive = false }
dependencies { cropperSources("cn.mucute:compose-avatar-cropper-android:1.0.0:sources") }
val unpackCropper = tasks.register<Sync>("unpackCropper") {
    from({ zipTree(cropperSources.singleFile) }) { include("commonMain/**/ImageCropper.kt") }
    into(gen.map { it.dir("cropper") })
}

// ------------------------------------------------------------------ Kotlin/Wasm

kotlin {
    wasmJs {
        outputModuleName = "han1meviewer"
        browser { commonWebpackConfig { outputFileName = "han1meviewer.js" } }
        binaries.executable()
    }
    compilerOptions {
        freeCompilerArgs.addAll("-Xexpect-actual-classes", "-Xallow-kotlin-package", "-Xwarning-level=UNUSED_EXPRESSION:disabled")
        optIn.addAll(
            "kotlin.js.ExperimentalWasmJsInterop", "kotlin.time.ExperimentalTime",
            "androidx.compose.ui.ExperimentalComposeUiApi",
        )
    }
    sourceSets {
        wasmJsMain {
            kotlin.srcDir("src/shim/kotlin")
            kotlin.srcDir(syncAppSources)
            kotlin.srcDir(generateAndroidRes.flatMap { it.kotlinDir })
            kotlin.srcDir(generateBuildConfig)
            kotlin.srcDir(unpackCropper)
            resources.srcDir(generateAndroidRes.flatMap { it.resourcesDir })
            resources.srcDir(generateChineseTable)
            dependencies {
                // 与 app/gradle/libs.versions.toml 对应的多平台版本
                implementation("org.jetbrains.compose.runtime:runtime:1.13.0")
                implementation("org.jetbrains.compose.foundation:foundation:1.13.0")
                implementation("org.jetbrains.compose.ui:ui:1.13.0")
                implementation("org.jetbrains.compose.ui:ui-tooling-preview:1.13.0")
                implementation("org.jetbrains.compose.components:components-resources:1.13.0")
                implementation("org.jetbrains.compose.material3:material3:1.13.0")
                implementation("org.jetbrains.compose.material3:material3-adaptive-navigation-suite:1.13.0")
                implementation("org.jetbrains.compose.material3.adaptive:adaptive:1.3.0")
                implementation("org.jetbrains.compose.material3.adaptive:adaptive-layout:1.3.0")
                implementation("org.jetbrains.compose.material3.adaptive:adaptive-navigation:1.3.0")
                implementation("org.jetbrains.compose.material:material-icons-core:1.7.3")
                implementation("org.jetbrains.compose.material:material-icons-extended:1.7.3")
                implementation("androidx.navigation3:navigation3-runtime:1.2.2")
                implementation("org.jetbrains.androidx.navigation3:navigation3-ui:1.2.0")
                implementation("org.jetbrains.androidx.lifecycle:lifecycle-viewmodel-compose:2.11.0")
                implementation("org.jetbrains.androidx.lifecycle:lifecycle-runtime-compose:2.11.0")
                implementation("org.jetbrains.androidx.lifecycle:lifecycle-viewmodel-navigation3:2.11.0")
                implementation("org.jetbrains.androidx.savedstate:savedstate-compose:1.4.0")
                implementation("org.jetbrains.androidx.navigationevent:navigationevent-compose:1.1.0")
                implementation("org.jetbrains.androidx.window:window-core:1.5.1")
                implementation("androidx.room3:room3-runtime:3.0.3")
                implementation("androidx.sqlite:sqlite-web:2.7.1")
                implementation("io.coil-kt.coil3:coil-compose:3.6.3")
                implementation("io.coil-kt.coil3:coil-network-core:3.6.3")
                implementation("com.fleeksoft.ksoup:ksoup:0.2.6")
                implementation("com.mikepenz:aboutlibraries-core:15.3.0")
                implementation("com.mikepenz:aboutlibraries-compose-m3:15.3.0")
                implementation("org.jetbrains.kotlinx:kotlinx-coroutines-core:1.11.0")
                implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.13.0")
                implementation("org.jetbrains.kotlinx:kotlinx-datetime:0.8.0")
                implementation("org.jetbrains.kotlinx:kotlinx-browser:0.5.0")
                implementation(npm("hls.js", "1.7.5"))
                implementation(npm("@sqlite.org/sqlite-wasm", "3.55.0-build1"))
            }
        }
    }
}

dependencies {
    add("kspWasmJs", "androidx.room3:room3-compiler:3.0.3")
    add("kspWasmJs", project(":processor"))
}

// Room 的 @ConstructedBy 要求 expect object，而 expect/actual 不能同在一个模块：
// RoomCtors.kt 只给 KSP 看，编译时排除；KSP 产物则去掉 actual。
tasks.matching { it.name == "kspKotlinWasmJs" }.configureEach {
    val out = layout.buildDirectory.dir("generated/ksp/wasmJs")
    doLast {
        out.get().asFile.walk().filter { it.name.endsWith("Ctor.kt") }.forEach { f ->
            f.writeText(f.readText().replace("actual ", ""))
        }
    }
}
tasks.withType<KotlinCompileTool>().configureEach { exclude("**/RoomCtors.kt") }
