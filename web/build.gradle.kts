import org.jetbrains.kotlin.gradle.targets.js.nodejs.NodeJsRootExtension
import org.jetbrains.kotlin.gradle.targets.js.nodejs.NodeJsRootPlugin
import org.jetbrains.kotlin.gradle.tasks.KotlinCompilationTask
import org.jetbrains.kotlin.lexer.KotlinLexer
import org.jetbrains.kotlin.lexer.KtTokens

// core holds the simulation; site (the browser game) and agent (the
// command-line version) each build their own program on top of it.
plugins {
    kotlin("multiplatform") version "2.0.21" apply false
    id("com.diffplug.spotless") version "7.2.1"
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

val checkCoreDependencies =
    tasks.register("checkCoreDependencies") {
        group = "verification"
        description = "Checks that production simulation code is independent of GameCore."
        val webDir = projectDir
        val sources =
            fileTree("core/src") {
                include("*Main/kotlin/**/*.kt")
                exclude("*Main/kotlin/com/skywright/game/GameCore.kt")
            }
        inputs.files(sources)
        doLast {
            val violations =
                sources.files.sortedBy { it.path }.flatMap { file ->
                    val source = file.readText()
                    val lexer = KotlinLexer()
                    lexer.start(source)
                    buildList {
                        while (lexer.tokenType != null) {
                            if (lexer.tokenType == KtTokens.IDENTIFIER && lexer.tokenText.trim('`') == "GameCore") {
                                val line = source.take(lexer.tokenStart).count { it == '\n' } + 1
                                add("${file.relativeTo(webDir).invariantSeparatorsPath}:$line")
                            }
                            lexer.advance()
                        }
                    }
                }
            check(violations.isEmpty()) {
                "Production core code must not depend on GameCore.\n${violations.distinct().joinToString("\n")}"
            }
        }
    }

tasks.named("spotlessCheck") {
    dependsOn(checkCoreDependencies)
}
