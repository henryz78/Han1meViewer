pluginManagement {
    repositories {
        gradlePluginPortal()
        google()
        mavenCentral()
    }
}
dependencyResolutionManagement {
    repositories {
        google()
        mavenCentral()
        // Kotlin/Wasm 工具链
        exclusiveContent {
            forRepository { ivy("https://nodejs.org/dist/") { name = "Node"; patternLayout { artifact("v[revision]/[artifact](-v[revision]-[classifier]).[ext]") }; metadataSources { artifact() } } }
            filter { includeModule("org.nodejs", "node") }
        }
        exclusiveContent {
            forRepository { ivy("https://github.com/yarnpkg/yarn/releases/download/") { name = "Yarn"; patternLayout { artifact("v[revision]/[artifact](-v[revision]).[ext]") }; metadataSources { artifact() } } }
            filter { includeModule("com.yarnpkg", "yarn") }
        }
        exclusiveContent {
            forRepository { ivy("https://github.com/WebAssembly/binaryen/releases/download/") { name = "Binaryen"; patternLayout { artifact("version_[revision]/[module]-version_[revision]-[classifier].[ext]") }; metadataSources { artifact() } } }
            filter { includeModule("com.github.webassembly", "binaryen") }
        }
    }
}
rootProject.name = "Han1meViewerWeb"
include(":processor")
