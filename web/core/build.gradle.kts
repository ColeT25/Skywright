import org.jetbrains.kotlin.gradle.dsl.JsSourceMapEmbedMode
import org.jetbrains.kotlin.gradle.tasks.Kotlin2JsCompile

// The simulation: no DOM and no Node APIs, so both programs can share it.
plugins {
    kotlin("multiplatform")
}

kotlin {
    js {
        nodejs {
            testTask { useMocha() }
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
