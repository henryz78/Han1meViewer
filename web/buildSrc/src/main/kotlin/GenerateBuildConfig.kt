import org.gradle.api.DefaultTask
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.provider.Property
import org.gradle.api.tasks.*
import java.io.File
import java.time.LocalDateTime
import java.time.ZoneId

/** 与 AGP 生成的 BuildConfig 同形。版本号取自 app/build.gradle.kts。 */
abstract class GenerateBuildConfig : DefaultTask() {
    @get:Input abstract val versionPrefix: Property<String>
    @get:Input abstract val versionCode: Property<Int>
    @get:Input abstract val commitSha: Property<String>
    @get:OutputDirectory abstract val outputDir: DirectoryProperty

    @TaskAction
    fun run() {
        val year = LocalDateTime.now(ZoneId.of("UTC+8")).year
        File(outputDir.get().asFile, "BuildConfig.kt").writeText(
            """
            package com.yenaly.han1meviewer

            object BuildConfig {
                const val APPLICATION_ID = "com.yenaly.han1meviewer"
                const val BUILD_TYPE = "release"
                const val DEBUG = false
                const val COMMIT_SHA = "${commitSha.get()}"
                const val VERSION_CODE = ${versionCode.get()}
                const val VERSION_NAME = "${versionPrefix.get()}-release+${versionCode.get()}"
                const val VERSION_SOURCE = "release"
                const val HA_GITHUB_TOKEN = ""
                const val SEARCH_YEAR_RANGE_END = $year
            }
            """.trimIndent()
        )
    }
}
