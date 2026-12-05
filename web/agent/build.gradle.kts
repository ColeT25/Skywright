import org.jetbrains.kotlin.gradle.dsl.JsSourceMapEmbedMode
import org.jetbrains.kotlin.gradle.tasks.Kotlin2JsCompile

// The command-line version agents play, run by Node.
plugins {
    kotlin("multiplatform")
}

kotlin {
    js {
        moduleName = "skywright"
        nodejs {
            testTask { useMocha() }
        }
        binaries.executable()
    }

    sourceSets {
        jsMain {
            dependencies { implementation(project(":core")) }
        }
        jsTest {
            dependencies { implementation(kotlin("test")) }
        }
    }
}

tasks.named<Kotlin2JsCompile>("compileTestDevelopmentExecutableKotlinJs") {
    compilerOptions.sourceMapEmbedSources.set(JsSourceMapEmbedMode.SOURCE_MAP_SOURCE_CONTENT_ALWAYS)
}

// Packages the CLI into web/build/agent. Its own package.json keeps
// web/package.json's "type": "module" from making Node load it as an ES module.
val agentDistribution by tasks.registering(Sync::class) {
    group = "distribution"
    description = "Packages the agent CLI; run it with `node web/build/agent/skywright.js help`."
    from(tasks.named("jsProductionExecutableCompileSync"))
    include("*.js", "*.js.map")
    into(rootProject.layout.buildDirectory.dir("agent"))
    doLast { destinationDir.resolve("package.json").writeText("{ \"type\": \"commonjs\" }\n") }
}
