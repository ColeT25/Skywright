package com.skywright.game.web

import com.skywright.game.BossKind
import com.skywright.game.GameCore
import com.skywright.game.GameMode
import com.skywright.game.GamePhase
import kotlinx.browser.window
import org.w3c.dom.HTMLButtonElement
import org.w3c.dom.HTMLElement
import org.w3c.dom.url.URL
import org.w3c.fetch.RequestInit
import kotlin.js.Promise

/** The local viewer owns its own flight and never attaches the player controls or save handlers. */
internal class BrowserReplay(
    path: String,
) {
    private val root = element<HTMLElement>("game")
    private val panel = element<HTMLElement>("replay-panel")
    private val heading = element<HTMLElement>("replay-title")
    private val message = element<HTMLElement>("replay-message")
    private val again = element<HTMLButtonElement>("replay-again")
    private val menu = element<HTMLButtonElement>("replay-menu")
    private var playback: ReplayPlayback? = null
    val core: GameCore? get() = playback?.core
    val playing: Boolean get() = playback?.complete == false

    init {
        element<HTMLElement>("panel").hidden = true
        element<HTMLElement>("sky").setAttribute("aria-describedby", "replay-message")
        root.setAttribute("data-replay", "loading")
        panel.hidden = false
        again.addEventListener("click", { window.location.reload() })
        menu.addEventListener("click", {
            val page = URL(window.location.href)
            page.search = ""
            window.location.assign(page.href)
        })
        try {
            fetchSession(path)
                .then { text -> start(ReplayPlayback(parseReplay(text))) }
                .catch { error -> fail(error.message ?: "Could not load the replay session.") }
        } catch (error: IllegalArgumentException) {
            fail(error.message ?: "Could not open the replay session.")
        }
    }

    fun step() {
        val run = playback ?: return
        try {
            run.step()
            if (run.complete) finish(run)
        } catch (error: IllegalArgumentException) {
            fail(error.message ?: "The replay session is corrupt.")
        }
    }

    private fun start(run: ReplayPlayback) {
        playback = run
        if (run.complete) {
            finish(run)
        } else {
            root.setAttribute("data-replay", "playing")
            root.setAttribute("data-phase", "playing")
            panel.hidden = true
            element<HTMLElement>("sky").focus()
        }
    }

    private fun finish(run: ReplayPlayback) {
        val core = run.core
        val outcome =
            when (core.phase) {
                GamePhase.OVER -> "Crashed"
                GamePhase.WON -> "Won"
                else -> "Flight in progress"
            }
        val score =
            when (val mode = core.mode) {
                GameMode.BossRush -> "${core.bossesDefeated}/${BossKind.entries.size} bosses"
                is GameMode.Level -> "${core.score}/${mode.level.wallCount} walls"
                is GameMode.Endless -> "${core.score} walls"
            }
        root.setAttribute("data-replay", "complete")
        root.setAttribute("data-phase", if (core.phase == GamePhase.PLAYING) "ready" else core.phase.name.lowercase())
        heading.textContent = "Replay complete"
        message.textContent = "$outcome · $score · ${formatTime(run.tick * TIME_STEP.toFloat())}"
        again.hidden = false
        panel.hidden = false
        heading.focus()
    }

    private fun fail(reason: String) {
        playback = null
        root.setAttribute("data-replay", "error")
        root.setAttribute("data-phase", "ready")
        heading.textContent = "Replay unavailable"
        message.textContent = reason
        panel.hidden = false
        heading.focus()
    }
}

private fun fetchSession(path: String): Promise<String> {
    require(path.isNotBlank()) { "Add a session file path after ?replay=." }
    val location = window.location
    val url =
        try {
            URL(path, location.href)
        } catch (_: Throwable) {
            throw IllegalArgumentException("Use a valid session file path on this local server.")
        }
    require(url.protocol == location.protocol && url.origin == location.origin) {
        "The session file must be on this local server."
    }
    val options = js("({ mode: 'same-origin', redirect: 'error', cache: 'no-store', credentials: 'omit' })").unsafeCast<RequestInit>()
    // JavaScript's Promise chain resolves to the text once the body has been read.
    return window
        .fetch(url.href, options)
        .then { response ->
            require(response.ok) { "Could not load the session file (HTTP ${response.status})." }
            response.text()
        }.unsafeCast<Promise<String>>()
}
