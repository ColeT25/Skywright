import org.jetbrains.kotlin.gradle.dsl.JsSourceMapEmbedMode
import org.jetbrains.kotlin.gradle.targets.js.dsl.ExperimentalDistributionDsl
import org.jetbrains.kotlin.gradle.tasks.Kotlin2JsCompile

// The browser game.
plugins {
    kotlin("multiplatform")
}

@OptIn(ExperimentalDistributionDsl::class)
kotlin {
    js {
        browser {
            commonWebpackConfig {
                outputFileName = "skywright.js"
            }
            distribution {
                // web/build/site, where Cloudflare, Playwright, and the README expect it.
                outputDirectory.set(rootProject.layout.buildDirectory.dir("site"))
            }
        }
        nodejs {
            testTask { useMocha() }
        }
        binaries.executable()
    }

    sourceSets {
        jsMain {
            dependencies {
                implementation(project(":core"))
                implementation("org.jetbrains.kotlin:kotlin-dom-api-compat:2.0.21")
            }
        }
        jsTest {
            dependencies { implementation(kotlin("test")) }
        }
    }
}

tasks.named<Kotlin2JsCompile>("compileTestDevelopmentExecutableKotlinJs") {
    compilerOptions.sourceMapEmbedSources.set(JsSourceMapEmbedMode.SOURCE_MAP_SOURCE_CONTENT_ALWAYS)
}
