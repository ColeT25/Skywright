import org.jetbrains.kotlin.gradle.dsl.JsSourceMapEmbedMode
import org.jetbrains.kotlin.gradle.targets.js.dsl.ExperimentalDistributionDsl
import org.jetbrains.kotlin.gradle.targets.js.nodejs.NodeJsRootExtension
import org.jetbrains.kotlin.gradle.targets.js.nodejs.NodeJsRootPlugin
import org.jetbrains.kotlin.gradle.tasks.Kotlin2JsCompile
import org.jetbrains.kotlin.gradle.tasks.KotlinCompilationTask

plugins {
    kotlin("multiplatform") version "2.0.21"
    id("com.diffplug.spotless") version "7.2.1"
}

@OptIn(ExperimentalDistributionDsl::class)
kotlin {
    js {
        browser {
            commonWebpackConfig {
                outputFileName = "skywright.js"
            }
            distribution {
                outputDirectory.set(layout.buildDirectory.dir("site"))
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
                implementation("org.jetbrains.kotlin:kotlin-dom-api-compat:2.0.21")
            }
        }
        jsTest {
            dependencies { implementation(kotlin("test")) }
        }
    }
}

rootProject.plugins.withType<NodeJsRootPlugin> {
    rootProject.extensions.getByType<NodeJsRootExtension>().download = false
}

// Kotlin writes Windows path separators into the generated lock, so local
// Windows builds skip storing it. CI and Cloudflare build on Linux.
if (System.getProperty("os.name").startsWith("Windows")) {
    tasks.matching { it.name == "kotlinStorePackageLock" }.configureEach { enabled = false }
}

tasks.withType<KotlinCompilationTask<*>>().configureEach {
    compilerOptions {
        allWarningsAsErrors.set(true)
        progressiveMode.set(true)
    }
}

tasks.named<Kotlin2JsCompile>("compileTestDevelopmentExecutableKotlinJs") {
    compilerOptions.sourceMapEmbedSources.set(JsSourceMapEmbedMode.SOURCE_MAP_SOURCE_CONTENT_ALWAYS)
}

// The agent CLI is the production build run by Node. Its own package.json keeps
// web/package.json's "type": "module" from making Node load it as an ES module.
val agentDistribution by tasks.registering(Sync::class) {
    group = "distribution"
    description = "Packages the agent CLI into build/agent; run it with `node web/build/agent/skywright.js help`."
    from(tasks.named("jsProductionExecutableCompileSync"))
    include("*.js", "*.js.map")
    exclude("service-worker.js")
    rename("skywright-web\\.js$", "skywright.js")
    into(layout.buildDirectory.dir("agent"))
    doLast { destinationDir.resolve("package.json").writeText("{ \"type\": \"commonjs\" }\n") }
}

spotless {
    kotlin {
        target("src/**/*.kt")
        ktlint("1.7.1")
    }
    kotlinGradle {
        target("*.gradle.kts")
        ktlint("1.7.1")
    }
}
