import org.jetbrains.kotlin.cli.jvm.compiler.EnvironmentConfigFiles
import org.jetbrains.kotlin.cli.jvm.compiler.KotlinCoreEnvironment
import org.jetbrains.kotlin.com.intellij.openapi.util.Disposer
import org.jetbrains.kotlin.com.intellij.psi.PsiElement
import org.jetbrains.kotlin.config.CompilerConfiguration
import org.jetbrains.kotlin.gradle.targets.js.nodejs.NodeJsRootExtension
import org.jetbrains.kotlin.gradle.targets.js.nodejs.NodeJsRootPlugin
import org.jetbrains.kotlin.gradle.tasks.KotlinCompilationTask
import org.jetbrains.kotlin.lexer.KtTokens
import org.jetbrains.kotlin.psi.KtCallExpression
import org.jetbrains.kotlin.psi.KtClassLiteralExpression
import org.jetbrains.kotlin.psi.KtDotQualifiedExpression
import org.jetbrains.kotlin.psi.KtDynamicType
import org.jetbrains.kotlin.psi.KtExpression
import org.jetbrains.kotlin.psi.KtFile
import org.jetbrains.kotlin.psi.KtImportDirective
import org.jetbrains.kotlin.psi.KtModifierList
import org.jetbrains.kotlin.psi.KtNameReferenceExpression
import org.jetbrains.kotlin.psi.KtPsiFactory
import org.jetbrains.kotlin.psi.KtSimpleNameExpression
import org.jetbrains.kotlin.psi.KtTreeVisitorVoid
import org.jetbrains.kotlin.psi.KtUserType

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

val platformPaths =
    setOf(
        "kotlinx.browser",
        "org.w3c",
        "org.khronos.webgl",
        "node",
        "kotlin.js.Date",
        "kotlin.js.JsModule",
        "kotlin.js.JsNonModule",
        "kotlin.js.js",
        "kotlin.system",
        "kotlin.time.Clock",
        "kotlin.time.TimeSource",
        "kotlin.time.measureTime",
        "kotlin.time.measureTimedValue",
        "kotlinx.datetime.Clock",
        "java.lang.System",
        "System.currentTimeMillis",
        "System.nanoTime",
    )
val platformNames = setOf("Date", "JsModule", "JsNonModule")
val randomType = "kotlin.random.Random"
val randomOperations = setOf("random", "randomOrNull", "shuffle", "shuffled")

fun isPlatformPath(name: String): Boolean = platformPaths.any { name == it || name.startsWith("$it.") }

fun KtExpression.qualifiedName(): String? =
    when (this) {
        is KtNameReferenceExpression -> getReferencedName()
        is KtDotQualifiedExpression -> {
            val receiver = receiverExpression.qualifiedName()
            val selector = selectorExpression?.qualifiedName()
            if (receiver != null && selector != null) "$receiver.$selector" else null
        }
        is KtCallExpression -> calleeExpression?.qualifiedName()
        else -> null
    }

fun KtUserType.qualifiedName(): String? {
    val name = referencedName ?: return null
    return qualifier?.qualifiedName()?.let { "$it.$name" } ?: name
}

fun inspectCoreSource(
    file: KtFile,
    isGameCoreFile: Boolean,
    report: (PsiElement, String) -> Unit,
) {
    val randomTypes = mutableSetOf("Random")
    val randomCalls = randomOperations.toMutableSet()
    for (directive in file.importDirectives) {
        val path = directive.importedFqName?.asString() ?: continue
        val alias = directive.aliasName ?: continue
        if (path == randomType) randomTypes += alias
        if (path.startsWith("kotlin.") && path.substringAfterLast('.') in randomOperations) randomCalls += alias
    }

    file.accept(
        object : KtTreeVisitorVoid() {
            override fun visitImportDirective(importDirective: KtImportDirective) {
                val path = importDirective.importedFqName?.asString() ?: return
                when {
                    !isGameCoreFile && "GameCore" in path.split('.') -> report(importDirective, "Use core types independent of GameCore.")
                    isPlatformPath(path) -> report(importDirective, "Keep platform APIs in the browser or CLI adapter.")
                    path.startsWith("$randomType.") -> report(importDirective, "Use a seeded random source.")
                }
            }

            override fun visitDotQualifiedExpression(expression: KtDotQualifiedExpression) {
                if (expression.qualifiedName()?.let(::isPlatformPath) == true) {
                    report(expression, "Keep platform APIs in the browser or CLI adapter.")
                }
                super.visitDotQualifiedExpression(expression)
            }

            override fun visitUserType(type: KtUserType) {
                if (type.qualifiedName()?.let(::isPlatformPath) == true) {
                    report(type, "Keep platform APIs in the browser or CLI adapter.")
                }
                super.visitUserType(type)
            }

            override fun visitDynamicType(type: KtDynamicType) {
                report(type, "Keep JavaScript interop in the browser or CLI adapter.")
            }

            override fun visitModifierList(list: KtModifierList) {
                if (list.hasModifier(KtTokens.EXTERNAL_KEYWORD)) {
                    report(list, "Keep JavaScript interop in the browser or CLI adapter.")
                }
                super.visitModifierList(list)
            }

            override fun visitSimpleNameExpression(expression: KtSimpleNameExpression) {
                val name = expression.getReferencedName()
                val parent = expression.parent
                val call = (parent as? KtCallExpression)?.takeIf { it.calleeExpression == expression }
                when {
                    !isGameCoreFile && name == "GameCore" -> report(expression, "Use core types independent of GameCore.")
                    name in platformNames || (name == "js" && call != null) ->
                        report(expression, "Keep platform APIs in the browser or CLI adapter.")
                    name in randomTypes && parent !is KtUserType && parent !is KtClassLiteralExpression &&
                        call?.valueArguments.isNullOrEmpty() -> report(expression, "Use a seeded random source.")
                    name in randomCalls && call != null && call.valueArguments.isEmpty() ->
                        report(expression, "Pass a seeded random source to $name.")
                }
                super.visitSimpleNameExpression(expression)
            }
        },
    )
}

val checkCoreDependencies =
    tasks.register("checkCoreDependencies") {
        group = "verification"
        description = "Checks that production core code is platform-independent and uses seeded randomness."
        val webDir = projectDir
        val coreEntry = file("core/src/jsMain/kotlin/com/skywright/game/GameCore.kt")
        val sources = fileTree("core/src") { include("*Main/kotlin/**/*.kt") }
        inputs.files(sources)
        doLast {
            // Use the Kotlin parser bundled with Gradle's Kotlin DSL.
            val disposable = Disposer.newDisposable()
            try {
                val environment =
                    KotlinCoreEnvironment.createForProduction(disposable, CompilerConfiguration(), EnvironmentConfigFiles.JS_CONFIG_FILES)
                val factory = KtPsiFactory(environment.project)
                val violations =
                    sources.files
                        .sortedBy { it.path }
                        .flatMap { file ->
                            val source = file.readText()
                            val path = file.relativeTo(webDir).invariantSeparatorsPath
                            buildList {
                                inspectCoreSource(factory.createFile(file.name, source), file == coreEntry) { element, message ->
                                    val line = source.take(element.textOffset).count { it == '\n' } + 1
                                    add("$path:$line: $message")
                                }
                            }
                        }.distinct()
                check(violations.isEmpty()) { "Core dependency checks failed.\n${violations.joinToString("\n")}" }
            } finally {
                Disposer.dispose(disposable)
            }
        }
    }

tasks.named("spotlessCheck") {
    dependsOn(checkCoreDependencies)
}
