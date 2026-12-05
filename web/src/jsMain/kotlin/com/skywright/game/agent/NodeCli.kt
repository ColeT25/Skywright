package com.skywright.game.agent

/** True when the compiled game is running under Node rather than in a page. */
internal fun runningInNode(): Boolean =
    js("typeof process !== 'undefined' && process.release != null && process.release.name === 'node'") as Boolean

/** Runs the agent CLI with the process's arguments and the real file system. */
internal fun runNodeCli() {
    val process: dynamic = js("process")
    val fs: dynamic = process.getBuiltinModule("node:fs")
    val store =
        object : SessionStore {
            override fun load(path: String): String? = if (fs.existsSync(path) as Boolean) fs.readFileSync(path, "utf8") as String else null

            override fun save(
                path: String,
                text: String,
            ) {
                fs.writeFileSync(path, text)
            }
        }
    val result = runCommand((process.argv as Array<String>).drop(2), store)
    if (result.exitCode == 0) console.log(result.output) else console.error(result.output)
    process.exitCode = result.exitCode
}
