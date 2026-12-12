import org.jetbrains.kotlin.gradle.targets.js.nodejs.NodeJsRootExtension
import org.jetbrains.kotlin.gradle.targets.js.nodejs.NodeJsRootPlugin
import org.jetbrains.kotlin.gradle.tasks.KotlinCompilationTask

// core holds the simulation; site (the browser game) and agent (the
// command-line version) each build their own program on top of it.
plugins {
    kotlin("multiplatform") version "2.0.21" apply false
    id("com.diffplug.spotless") version "8.12.0"
}

subprojects {
    tasks.withType<KotlinCompilationTask<*>>().configureEach {
        compilerOptions {
            allWarningsAsErrors.set(true)
            progressiveMode.set(true)
        }
    }
}

plugins.withType<NodeJsRootPlugin> {
    extensions.getByType<NodeJsRootExtension>().download = false
}

// Kotlin writes Windows path separators into the generated lock, so local
// Windows builds skip storing it. CI and Cloudflare build on Linux.
if (System.getProperty("os.name").startsWith("Windows")) {
    tasks.matching { it.name == "kotlinStorePackageLock" }.configureEach { enabled = false }
}

spotless {
    kotlin {
        target("*/src/**/*.kt")
        ktlint("1.7.1")
    }
    kotlinGradle {
        target("*.gradle.kts", "*/*.gradle.kts")
        ktlint("1.7.1")
    }
}
