import org.jetbrains.kotlin.gradle.dsl.JsSourceMapEmbedMode
import org.jetbrains.kotlin.gradle.tasks.Kotlin2JsCompile

// The simulation: no DOM and no Node APIs, so both programs can share it.
plugins {
    kotlin("multiplatform")
}

kotlin {
    explicitApi()

    js {
        nodejs {
            // Scripted flights over many seeds outlast Mocha's 2 s default under CI coverage.
            testTask { useMocha { timeout = "30s" } }
        }
    }

    sourceSets {
        jsTest {
            dependencies { implementation(kotlin("test")) }
        }
    }
}

tasks.named<Kotlin2JsCompile>("compileTestDevelopmentExecutableKotlinJs") {
    compilerOptions.sourceMapEmbedSources.set(JsSourceMapEmbedMode.SOURCE_MAP_SOURCE_CONTENT_ALWAYS)
}
