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

val syncAppTests = tasks.register<Sync>("syncAppTests") {
    from(app.resolve("src/test/java"))
    into(gen.map { it.dir("test") })
    // 浏览器不能阻塞，协程测试改用 runTest
    filter { it.replace("kotlinx.coroutines.runBlocking", "kotlinx.coroutines.test.runTest").replace("= runBlocking {", "= runTest {") }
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

// 字体（Android 默认字体）与两个 JS 库，直接作为静态文件随包发布
val npmAssets = tasks.register<NpmAssets>("npmAssets") {
    registry = providers.gradleProperty("npmRegistry").orElse("https://registry.npmjs.org")
    outputDir = gen.map { it.dir("npm") }
    assets = listOf(
        "@expo-google-fonts/roboto@0.4.3 | 400Regular/Roboto_400Regular.ttf | fonts/Roboto-Regular.ttf | 15256405ecb0d880678833a582760efad538ab2932318b52c8105b267d159459",
        "@expo-google-fonts/roboto@0.4.3 | 500Medium/Roboto_500Medium.ttf | fonts/Roboto-Medium.ttf | 79343dc641a2e8d48a703a4667b71fc8dc6565cc8ce47dfc34fc52c12aadbf38",
        "@expo-google-fonts/roboto@0.4.3 | 700Bold/Roboto_700Bold.ttf | fonts/Roboto-Bold.ttf | 4aaf8c5b661a386998c2e70cf2b87e2440f5404e0b8fd81164f0413fb3435ec6",
        "@expo-google-fonts/noto-sans-sc@0.4.4 | 400Regular/NotoSansSC_400Regular.ttf | fonts/NotoSansSC-Regular.ttf | d45f67f0a7c0ca3f256950777ce6a61cc7ce5f9696d02900cbbaac25f8aa7d16",
        "@expo-google-fonts/noto-sans-sc@0.4.4 | 700Bold/NotoSansSC_700Bold.ttf | fonts/NotoSansSC-Bold.ttf | 9a38ae0ab28cd5a256f9ea8e00dedc688aac17f7915fcb000572990afa956b96",
        "@expo-google-fonts/noto-color-emoji@0.4.8 | 400Regular/NotoColorEmoji_400Regular.ttf | fonts/NotoColorEmoji.ttf | d8c8a5e2eaecf93bf46be895640139d344ace174e2cdb6b0d988f7e83fd97844",
        "@expo-google-fonts/noto-sans-kr@0.4.4 | 400Regular/NotoSansKR_400Regular.ttf | fonts/NotoSansKR.ttf | b4a747e78805bc25b610dcfc3003cb5fb2e2ec034763774b24216ed15889eef4",
        "@expo-google-fonts/noto-sans@0.4.2 | 400Regular/NotoSans_400Regular.ttf | fonts/NotoSans.ttf | fe8c022f48d8dd29f17b744d16f9346f4357e16f7d4f7be58b000ae7c291b614",
        "@expo-google-fonts/noto-sans-symbols@0.4.1 | 400Regular/NotoSansSymbols_400Regular.ttf | fonts/NotoSansSymbols.ttf | aedeec1cd0514930aeeafc4a88a6deff83cda1e6b58086f0b9bb9c7dd0157578",
        "@expo-google-fonts/noto-sans-symbols-2@0.4.1 | 400Regular/NotoSansSymbols2_400Regular.ttf | fonts/NotoSansSymbols2.ttf | f67f40c65f929f029827ab37cfdc4897dfd9ae3c28d9e98ba46e0d52e39eb97e",
        "@expo-google-fonts/noto-sans-math@0.4.2 | 400Regular/NotoSansMath_400Regular.ttf | fonts/NotoSansMath.ttf | b4a1dfdbfa13b4755e5eac20cb25c1d17ed5a745ceb89639595e8cf45a2b1e07",
        "@expo-google-fonts/noto-sans-thai@0.4.2 | 400Regular/NotoSansThai_400Regular.ttf | fonts/NotoSansThai.ttf | 9acb585d8662ca4ed1b1cf5889dfa1393f8555103b3986e1ea1e3af4faef70bd",
        "@expo-google-fonts/noto-sans-kannada@0.4.3 | 400Regular/NotoSansKannada_400Regular.ttf | fonts/NotoSansKannada.ttf | 40e8188c98e3913aae2241d570b179fdc29fd90ecb6b5dc4376298bcbe45c38b",
        "@expo-google-fonts/noto-sans-canadian-aboriginal@0.4.1 | 400Regular/NotoSansCanadianAboriginal_400Regular.ttf | fonts/NotoSansCanadianAboriginal.ttf | bd3898c6da2bb6c41199cbd8d0214c1825b0f6e2f07d8299a40170936fbbc879",
        "@expo-google-fonts/noto-sans-armenian@0.4.2 | 400Regular/NotoSansArmenian_400Regular.ttf | fonts/NotoSansArmenian.ttf | 678a89f5dafb25b71ba5c323b428a579e4e664e9dc8c35b9f1d327d82fc9e5ba",
        "@expo-google-fonts/noto-sans-georgian@0.4.4 | 400Regular/NotoSansGeorgian_400Regular.ttf | fonts/NotoSansGeorgian.ttf | 78783e9fe5330b28952ee2433340b3f0632974ba854fcbcf83efff1d9bad1574",
        "hls.js@1.7.5 | dist/hls.min.js | vendor/hls.min.js | 99a4302fc2142d36c221ab34a88a0804efe1f4670b4420da8e2a712f4f77d85a",
        "@sqlite.org/sqlite-wasm@3.55.0-build1 | dist/sqlite3-bundler-friendly-CKJF5XEn.mjs | vendor/sqlite3.mjs | 95029f9310456109eb7bc51e62ff1321ec712b35cd992b5322d0f543e978edd9",
        "@sqlite.org/sqlite-wasm@3.55.0-build1 | dist/sqlite3.wasm | vendor/sqlite3.wasm | 179b9ead9276152427a51ff88a9e670fb35a13ff432713f9fdf0a4788ecdb3b5",
    )
}

val appIcons = tasks.register<Sync>("appIcons") {
    from("../app/src/main/res/drawable-nodpi") { include("ic_launcher_preview_*.webp"); rename { it.removePrefix("ic_launcher_preview_").replace("new.", "default.") } ; into("icons") }
    into(gen.map { it.dir("icons") })
}

aboutLibraries { export { outputFile = layout.buildDirectory.file("generated/web/licenses/res/raw/aboutlibraries.json"); prettyPrint = false } }

// ------------------------------------------------------------------ Kotlin/Wasm

kotlin {
    wasmJs {
        outputModuleName = "han1meviewer"
        browser {
            commonWebpackConfig { outputFileName = "han1meviewer.js" }
            testTask { useKarma { useChromeHeadlessNoSandbox() } }
        }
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
        // 直接在浏览器里跑 app 自带的单元测试
        wasmJsTest {
            kotlin.srcDir(syncAppTests)
            dependencies {
                implementation(kotlin("test"))
                implementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.11.0")
            }
        }
        wasmJsMain {
            kotlin.srcDir("src/shim/kotlin")
            kotlin.srcDir(syncAppSources)
            kotlin.srcDir(generateAndroidRes.flatMap { it.kotlinDir })
            kotlin.srcDir(generateBuildConfig)
            kotlin.srcDir(unpackCropper)
            resources.srcDir(generateAndroidRes.flatMap { it.resourcesDir })
            resources.srcDir(generateChineseTable)
            resources.srcDir(npmAssets)
            resources.srcDir(appIcons)
            resources.srcDir(files(gen.map { it.dir("licenses") }).builtBy("exportLibraryDefinitions"))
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

// 可直接运行的发布包：解压后执行 start.sh / start.bat（只需要 Node.js）
tasks.register<Zip>("webZip") {
    dependsOn("wasmJsBrowserDistribution")
    archiveFileName = "Han1meViewer-web.zip"
    destinationDirectory = layout.buildDirectory.dir("dist")
    from("server") { eachFile { if (name == "start.sh") permissions { unix("755") } } }
    from(layout.buildDirectory.dir("dist/wasmJs/productionExecutable")) { into("public"); exclude("*.map") }
}
