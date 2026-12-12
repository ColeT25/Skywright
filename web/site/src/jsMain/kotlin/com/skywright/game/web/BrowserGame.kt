package com.skywright.game.web

import com.skywright.game.BossKind
import com.skywright.game.CalmBoss
import com.skywright.game.Campaign
import com.skywright.game.EnrageableBoss
import com.skywright.game.FlightLevel
import com.skywright.game.GameCore
import com.skywright.game.GameEvent
import com.skywright.game.GameMode
import com.skywright.game.GamePhase
import com.skywright.game.OpeningBoss
import com.skywright.game.ScreenLayout
import kotlinx.browser.document
import kotlinx.browser.window
import org.w3c.dom.CanvasRenderingContext2D
import org.w3c.dom.HTMLButtonElement
import org.w3c.dom.HTMLCanvasElement
import org.w3c.dom.HTMLElement
import org.w3c.dom.events.KeyboardEvent
import org.w3c.dom.pointerevents.PointerEvent
import org.w3c.dom.url.URLSearchParams
import kotlin.math.roundToInt

private const val TIME_STEP = 1.0 / 60
private const val MAX_FRAME_STEPS = 6
private val pageIsHidden: Boolean get() = document.asDynamic().hidden == true

fun main() {
    val canvas = element<HTMLCanvasElement>("sky")
    val context = canvas.getContext("2d") as? CanvasRenderingContext2D
    if (context == null) {
        element<HTMLElement>("flight-help").textContent = "Skywright needs a browser with Canvas 2D support."
        return
    }
    val devParams =
        if (window.location.hostname == "localhost" || window.location.hostname == "127.0.0.1") {
            URLSearchParams(window.location.search)
        } else {
            null
        }
    BrowserGame(canvas, BrowserRenderer(context), devParams)

    val workers = window.navigator.asDynamic().serviceWorker
    if (workers != null) workers.register("./service-worker.js").catch { _: dynamic -> Unit }
}

private class BrowserGame(
    private val canvas: HTMLCanvasElement,
    private val renderer: BrowserRenderer,
    private val devParams: URLSearchParams?,
) {
    private val root = element<HTMLElement>("game")
    private val topInset = element<HTMLElement>("safe-inset")
    private val action = element<HTMLButtonElement>("action")
    private val levelsButton = element<HTMLButtonElement>("levels")
    private val rushButton = element<HTMLButtonElement>("boss-rush")
    private val mainMenu = element<HTMLButtonElement>("main-menu")
    private val levelPicker = element<HTMLElement>("level-picker")
    private val levelHeading = element<HTMLElement>("level-heading")
    private val levelOptions = element<HTMLElement>("level-options")
    private val levelBack = element<HTMLButtonElement>("level-back")
    private val tutorialButton = element<HTMLButtonElement>("tutorial-start")
    private val tutorialExit = element<HTMLButtonElement>("tutorial-exit")
    private val tutorialGuide = element<HTMLElement>("tutorial-guide")
    private val tutorialHeading = element<HTMLElement>("tutorial-heading")
    private val tutorialInstructions = element<HTMLElement>("tutorial-instructions")
    private val tutorialPlay = element<HTMLButtonElement>("tutorial-play")
    private val pause = element<HTMLButtonElement>("pause")
    private val sound = element<HTMLButtonElement>("sound")
    private val vibration = element<HTMLButtonElement>("vibration")
    private val heading = element<HTMLElement>("title")
    private val eyebrow = element<HTMLElement>("eyebrow")
    private val introMark = element<HTMLElement>("intro-mark")
    private val help = element<HTMLElement>("flight-help")
    private val panel = element<HTMLElement>("panel")
    private val results = element<HTMLElement>("results")
    private val score = element<HTMLElement>("score")
    private val scoreCaption = element<HTMLElement>("score-caption")
    private val details = element<HTMLElement>("details")
    private val canVibrate = jsTypeOf(window.navigator.asDynamic().vibrate) == "function"

    private var savedBest = readSetting("best")?.toIntOrNull()?.coerceAtLeast(0) ?: 0
    private var unlockedLevels = readSetting("levels-unlocked")?.toIntOrNull()?.coerceIn(1, Campaign.levels.size) ?: 1
    private var rushUnlocked = readSetting("rush-unlocked") == "true"

    /** The fastest boss rush, in seconds. */
    private var rushBest = readSetting("rush-best")?.toFloatOrNull()?.takeIf { it > 0f }
    private var game = GameCore()

    /** The level being flown, for the parts of the flow that only levels have. */
    private val currentLevel: FlightLevel? get() = (game.mode as? GameMode.Level)?.level
    private val chapterTitle = element<HTMLElement>("chapter-title")
    private val chapterPrev = element<HTMLButtonElement>("chapter-prev")
    private val chapterNext = element<HTMLButtonElement>("chapter-next")
    private var shownChapter = 0
    private val levelButtons =
        List(Campaign.chapters.maxOf { it.levels.size }) { slot ->
            (document.createElement("button") as HTMLButtonElement).apply {
                type = "button"
                addEventListener("click", {
                    Campaign.chapters[shownChapter]
                        .levels
                        .getOrNull(slot)
                        ?.let { startLevel(it) }
                })
                levelOptions.appendChild(this)
            }
        }

    private var tutorial: FlightTutorial? = null
    private val core: GameCore get() = tutorial?.core ?: game
    private val audio = BrowserAudio()
    private var soundOn = readSetting("sound") != "false"
    private var vibrationOn = readSetting("vibration") != "false"
    private var displayedPhase: GamePhase? = null
    private var displayedTutorialCue: TutorialCue? = null
    private var activePointer: Int? = null
    private var spaceHeld = false
    private var pressStartedAt = 0.0
    private var ambient = 0f
    private var lastFrame: Double? = null
    private var accumulator = 0.0
    private var width = 1
    private var height = 1
    private var layout = ScreenLayout.forSize(width, height)

    init {
        installGameControls()
        window.addEventListener("resize", { resize() })
        resize()
        syncInterface()
        applyDevShortcuts()
        scheduleFrame()
    }

    private fun installGameControls() {
        action.disabled = false
        levelsButton.disabled = false
        tutorialButton.disabled = false
        sound.disabled = false
        vibration.hidden = !canVibrate
        updateSettingButton(sound, soundOn)
        updateSettingButton(vibration, vibrationOn)

        action.addEventListener("click", { runAction() })
        levelsButton.addEventListener("click", { showLevels() })
        rushButton.addEventListener("click", { startRush() })
        levelBack.addEventListener("click", { closeLevels() })
        chapterPrev.addEventListener("click", { showChapter(shownChapter - 1) })
        chapterNext.addEventListener("click", { showChapter(shownChapter + 1) })
        mainMenu.addEventListener("click", { showMainMenu() })
        tutorialButton.addEventListener("click", { startTutorial() })
        tutorialExit.addEventListener("click", { leaveTutorial() })
        tutorialPlay.addEventListener("click", {
            leaveTutorial()
            if (game.phase == GamePhase.READY) showLevels() else runAction()
        })
        pause.addEventListener("click", { pauseRun() })
        sound.addEventListener("click", {
            soundOn = !soundOn
            if (soundOn) audio.unlock()
            updateSettingButton(sound, soundOn)
            writeSetting("sound", soundOn.toString())
        })
        vibration.addEventListener("click", {
            vibrationOn = !vibrationOn
            updateSettingButton(vibration, vibrationOn)
            writeSetting("vibration", vibrationOn.toString())
        })
        canvas.addEventListener("pointerdown", { onPointerDown(it as PointerEvent) })
        canvas.addEventListener("pointerup", { onPointerUp(it as PointerEvent) })
        canvas.addEventListener("pointercancel", { onPointerCancel(it as PointerEvent) })
        canvas.addEventListener("lostpointercapture", { onPointerCancel(it as PointerEvent) })
        canvas.addEventListener("contextmenu", { it.preventDefault() })
        window.addEventListener("keydown", { onKeyDown(it as KeyboardEvent) })
        window.addEventListener("keyup", { onKeyUp(it as KeyboardEvent) })
        window.addEventListener("blur", { pauseRun() })
        window.addEventListener("pagehide", { pauseRun() })
        document.addEventListener("visibilitychange", {
            if (pageIsHidden) pauseRun()
        })
    }

    /** `?unlock`, `?level=2-5`, `?boss[=kestrel|raven]`, `?rush`, `?god`, and `?enraged` speed up local play-testing. */
    private fun applyDevShortcuts() {
        val params = devParams ?: return
        if (params.has("unlock")) {
            unlockedLevels = Campaign.levels.size
            rushUnlocked = true
            displayedPhase = null
            syncInterface()
        }
        val level = params.get("level")?.let(Campaign::level)
        when {
            level != null -> startLevel(level)
            params.has("rush") -> startRush()
            params.has("boss") -> {
                // `?boss` brings the owl; `?boss=kestrel` or `?boss=raven` picks a bird, and `&enraged` enrages it.
                val name = params.get("boss").orEmpty().lowercase()
                val kind =
                    BossKind.entries.firstOrNull { name.isNotEmpty() && shortcutName(it).contains(name) }
                        ?: BossKind.entries.first()
                val opener = if (params.has("enraged") && kind is EnrageableBoss) OpeningBoss.Enraged(kind) else OpeningBoss.Calm(kind)
                game = GameCore(GameMode.Endless(opener = opener))
                runAction()
            }
        }
        if (params.has("god")) game.invincible = true
    }

    private fun resize() {
        width = canvas.clientWidth.coerceAtLeast(1)
        height = canvas.clientHeight.coerceAtLeast(1)
        val density = window.devicePixelRatio.coerceIn(1.0, 3.0)
        val pixelWidth = (width * density).roundToInt()
        val pixelHeight = (height * density).roundToInt()
        if (canvas.width != pixelWidth) canvas.width = pixelWidth
        if (canvas.height != pixelHeight) canvas.height = pixelHeight
        val safeTop =
            window
                .getComputedStyle(topInset)
                .paddingTop
                .removeSuffix("px")
                .toDoubleOrNull()
                ?.roundToInt() ?: 0
        layout = ScreenLayout.forSize(width, height, safeTop)
        pause.style.left = "${layout.offsetX + 321.5f * layout.scale}px"
        val pauseY = layout.offsetY + (29f + layout.hudShift) * layout.scale
        pause.style.top = "${maxOf(pauseY, safeTop + 22f)}px"
    }

    private fun scheduleFrame() {
        window.requestAnimationFrame { now ->
            val elapsed = lastFrame?.let { ((now - it) / 1000).coerceIn(0.0, 0.1) } ?: 0.0
            lastFrame = now
            if (!pageIsHidden) {
                ambient += elapsed.toFloat()
                if (core.phase == GamePhase.PLAYING) {
                    accumulator += elapsed
                    var steps = 0
                    while (accumulator >= TIME_STEP && steps < MAX_FRAME_STEPS) {
                        core.update(TIME_STEP.toFloat())
                        accumulator -= TIME_STEP
                        steps++
                    }
                    if (steps == MAX_FRAME_STEPS) accumulator = 0.0
                }
                drainEvents()
                if (tutorial?.advance() == true) {
                    cancelInput()
                    resetClock()
                }
                syncInterface()
                renderer.draw(core, ambient, layout, width, height, showHud = tutorial == null)
            }
            scheduleFrame()
        }
    }

    private fun onPointerDown(event: PointerEvent) {
        if (!levelPicker.hidden) return
        if (!event.isPrimary || event.button.toInt() != 0 || activePointer != null || spaceHeld) return
        if (tutorial?.cue == TutorialCue.COMPLETE) return
        event.preventDefault()
        if (tutorial == null && (core.phase == GamePhase.PAUSED || core.phase == GamePhase.WON)) {
            runAction()
            return
        }
        activePointer = event.pointerId
        canvas.setPointerCapture(event.pointerId)
        beginPress(event.timeStamp.toDouble())
    }

    private fun onPointerUp(event: PointerEvent) {
        if (event.pointerId != activePointer) return
        releasePointer()
        endPress(event.timeStamp.toDouble())
    }

    private fun onPointerCancel(event: PointerEvent) {
        if (event.pointerId == activePointer) cancelInput()
    }

    private fun releasePointer() {
        val pointer = activePointer
        activePointer = null
        if (pointer != null && canvas.hasPointerCapture(pointer)) canvas.releasePointerCapture(pointer)
    }

    private fun onKeyDown(event: KeyboardEvent) {
        if (event.key == "Escape" && !event.repeat) {
            when {
                tutorial != null -> leaveTutorial()
                !levelPicker.hidden -> closeLevels()
                core.phase == GamePhase.PLAYING -> pauseRun()
                core.phase == GamePhase.PAUSED -> runAction()
                else -> return
            }
            event.preventDefault()
            return
        }
        if (!levelPicker.hidden) return
        if (event.code != "Space" || event.target is HTMLButtonElement || event.altKey || event.ctrlKey || event.metaKey) return
        event.preventDefault()
        if (event.repeat || activePointer != null || spaceHeld) return
        if (tutorial?.cue == TutorialCue.COMPLETE) return
        if (tutorial == null && (core.phase == GamePhase.PAUSED || core.phase == GamePhase.WON)) {
            runAction()
            return
        }
        spaceHeld = true
        beginPress(event.timeStamp.toDouble())
    }

    private fun onKeyUp(event: KeyboardEvent) {
        if (event.code != "Space" || !spaceHeld) return
        event.preventDefault()
        spaceHeld = false
        endPress(event.timeStamp.toDouble())
    }

    private fun beginPress(timestamp: Double) {
        if (soundOn) audio.unlock()
        if (core.phase != GamePhase.PLAYING) resetClock()
        if (tutorial != null && core.phase == GamePhase.PAUSED) core.resume()
        pressStartedAt = timestamp
        core.beginPress()
        canvas.focus()
        drainEvents()
        syncInterface()
    }

    private fun endPress(timestamp: Double) {
        val heldSeconds = ((timestamp - pressStartedAt) / 1000).coerceAtLeast(0.0).toFloat()
        val practice = tutorial
        if (practice == null) core.endPress(heldSeconds) else practice.endPress(heldSeconds)
        drainEvents()
    }

    private fun cancelInput() {
        core.cancelPress()
        spaceHeld = false
        releasePointer()
    }

    private fun showLevels() {
        cancelInput()
        showChapter(Campaign.levels[unlockedLevels - 1].chapter - 1)
        panel.hidden = true
        levelPicker.hidden = false
        levelHeading.focus()
    }

    private fun showChapter(index: Int) {
        shownChapter = index.coerceIn(0, Campaign.chapters.lastIndex)
        val chapter = Campaign.chapters[shownChapter]
        chapterTitle.textContent = "Chapter ${chapter.number} · ${chapter.title}"
        chapterPrev.disabled = shownChapter == 0
        chapterNext.disabled = shownChapter == Campaign.chapters.lastIndex
        levelButtons.forEachIndexed { slot, button ->
            val level = chapter.levels.getOrNull(slot)
            button.hidden = level == null
            if (level == null) return@forEachIndexed
            button.disabled = level.index >= unlockedLevels
            button.className = if (level.boss != null) "secondary boss-level" else "secondary"
            val name = "${level.code} ${level.title}"
            button.textContent = if (button.disabled) "$name (locked)" else name
        }
    }

    private fun closeLevels() {
        levelPicker.hidden = true
        panel.hidden = false
        levelsButton.focus()
    }

    private fun startRush() {
        game = GameCore(GameMode.BossRush)
        runAction()
    }

    private fun startLevel(level: FlightLevel) {
        levelPicker.hidden = true
        game = GameCore(GameMode.Level(level))
        runAction()
    }

    private fun showMainMenu() {
        cancelInput()
        game = GameCore()
        displayedPhase = null
        resetClock()
        syncInterface()
        levelsButton.focus()
    }

    private fun startTutorial() {
        cancelInput()
        tutorial = FlightTutorial()
        root.setAttribute("data-tutorial", "")
        panel.hidden = true
        tutorialGuide.hidden = false
        tutorialExit.hidden = false
        tutorialPlay.textContent = if (game.phase == GamePhase.READY) "Choose a level" else "Fly again"
        canvas.setAttribute("aria-describedby", "tutorial-instructions")
        resetClock()
        syncInterface()
        canvas.focus()
    }

    private fun leaveTutorial() {
        cancelInput()
        tutorial = null
        displayedTutorialCue = null
        root.removeAttribute("data-tutorial")
        tutorialGuide.hidden = true
        tutorialExit.hidden = true
        tutorialPlay.hidden = true
        canvas.setAttribute("aria-describedby", "flight-help")
        displayedPhase = null
        resetClock()
        syncInterface()
        tutorialButton.focus()
    }

    private fun runAction() {
        if (soundOn) audio.unlock()
        when (core.phase) {
            GamePhase.READY -> core.start()
            GamePhase.PAUSED -> core.resume()
            GamePhase.OVER -> core.restart()
            GamePhase.WON -> {
                val next = currentLevel?.next
                if (next == null) {
                    core.restart()
                } else {
                    game = GameCore(GameMode.Level(next))
                    game.start()
                }
            }
            GamePhase.PLAYING -> return
        }
        resetClock()
        canvas.focus()
        drainEvents()
        syncInterface()
    }

    private fun pauseRun() {
        if (core.phase != GamePhase.PLAYING) return
        core.pause()
        resetClock()
        if (tutorial != null) cancelInput()
        syncInterface()
    }

    private fun resetClock() {
        accumulator = 0.0
        lastFrame = null
    }

    private fun drainEvents() {
        // Take the frame's events once, from whichever flight is on screen. Only the
        // player's own flight, not tutorial practice, counts toward progress.
        val events = core.takeEvents()
        val flightWon = tutorial == null && GameEvent.WIN in events
        // The best score is the browser's to keep: the highest Endless score across flights.
        if (game.mode is GameMode.Endless && game.score > savedBest) {
            savedBest = game.score
            writeSetting("best", savedBest.toString())
        }
        val next = currentLevel?.next
        if (next != null && next.index >= unlockedLevels && flightWon) {
            unlockedLevels = next.index + 1
            writeSetting("levels-unlocked", unlockedLevels.toString())
        }
        if (flightWon) {
            if (currentLevel?.let { it.next == null } == true && !rushUnlocked) {
                rushUnlocked = true
                writeSetting("rush-unlocked", "true")
            }
            val best = rushBest
            if (game.mode == GameMode.BossRush && (best == null || game.elapsed < best)) {
                rushBest = game.elapsed
                writeSetting("rush-best", game.elapsed.toString())
            }
        }
        for (event in events) {
            if (soundOn) audio.play(event)
            if (canVibrate && vibrationOn) {
                when (event) {
                    GameEvent.FLAP, GameEvent.FIRE -> window.navigator.asDynamic().vibrate(12)
                    GameEvent.BOSS_HIT -> window.navigator.asDynamic().vibrate(30)
                    GameEvent.BOSS_PULSE -> window.navigator.asDynamic().vibrate(8)
                    GameEvent.BOSS_FIRE -> window.navigator.asDynamic().vibrate(20)
                    GameEvent.HIT, GameEvent.WIN, GameEvent.BOSS_DOWN, GameEvent.BOSS_ENRAGE ->
                        window.navigator.asDynamic().vibrate(55)
                    else -> Unit
                }
            }
        }
    }

    private fun syncInterface() {
        val cue = tutorial?.cue
        if (cue != null) {
            if (cue != displayedTutorialCue) {
                displayedTutorialCue = cue
                tutorialHeading.textContent = cue.heading
                tutorialInstructions.textContent = cue.instruction
                if (cue == TutorialCue.COMPLETE) {
                    tutorialPlay.hidden = false
                    tutorialPlay.focus()
                }
            }
            return
        }
        val phase = core.phase
        if (phase == displayedPhase) return
        val previous = displayedPhase
        displayedPhase = phase
        root.setAttribute("data-phase", phase.name.lowercase())
        panel.hidden = phase == GamePhase.PLAYING
        pause.hidden = phase != GamePhase.PLAYING
        levelsButton.hidden = phase != GamePhase.READY
        rushButton.hidden = phase != GamePhase.READY || !rushUnlocked
        mainMenu.hidden = phase == GamePhase.READY || phase == GamePhase.PLAYING
        tutorialButton.hidden = phase != GamePhase.READY && phase != GamePhase.OVER
        if (phase == GamePhase.PLAYING) return

        cancelInput()
        introMark.hidden = phase != GamePhase.READY
        help.hidden = phase != GamePhase.READY
        results.hidden = phase != GamePhase.OVER && phase != GamePhase.WON
        action.className = if (phase == GamePhase.READY) "secondary" else "action"
        when (phase) {
            GamePhase.READY -> {
                eyebrow.textContent = "Choose your flight"
                heading.textContent = "Skywright"
                action.textContent = "Endless"
                details.textContent = "Endless best $savedBest"
            }
            GamePhase.PAUSED -> {
                eyebrow.textContent = "Flight on hold"
                heading.textContent = "Paused"
                action.textContent = "Resume"
                details.textContent = "Press Esc to resume."
            }
            GamePhase.OVER, GamePhase.WON ->
                when (game.mode) {
                    GameMode.BossRush -> showRushResults(phase == GamePhase.WON)
                    is GameMode.Level, is GameMode.Endless -> showFlightResults(phase)
                }
            GamePhase.PLAYING -> Unit
        }
        if (previous != null) heading.focus()
    }

    private fun showRushResults(won: Boolean) {
        val total = BossKind.entries.size
        eyebrow.textContent = if (won) "Boss rush complete" else "Run ended"
        heading.textContent = if (won) "Rush clear" else "Sky closed"
        if (won) {
            score.textContent = formatTime(game.elapsed)
            scoreCaption.textContent = "Rush time"
        } else {
            score.textContent = "${game.bossesDefeated}"
            scoreCaption.textContent = "of $total bosses defeated"
        }
        action.textContent = "Fly again"
        details.textContent = rushBest?.let { "Best ${formatTime(it)}" } ?: "Defeat all $total birds to set a time."
    }

    private fun showFlightResults(phase: GamePhase) {
        val won = phase == GamePhase.WON
        val level = currentLevel
        val campaignDone = won && level?.next == null
        eyebrow.textContent = if (won) "Flight complete" else "Run ended"
        heading.textContent =
            when {
                campaignDone -> "Campaign clear"
                won && level?.boss != null -> "Boss defeated"
                won -> "Level clear"
                else -> "Sky closed"
            }
        score.textContent = core.score.toString()
        scoreCaption.textContent =
            if (level != null) {
                "of ${level.wallCount} walls cleared"
            } else if (core.score == 1) {
                "Wall cleared"
            } else {
                "Walls cleared"
            }
        action.textContent = if (won && level?.next != null) "Next level" else "Fly again"
        val bosses =
            when (core.bossesDefeated) {
                0 -> ""
                1 -> " · 1 boss"
                else -> " · ${core.bossesDefeated} bosses"
            }
        details.textContent =
            when {
                campaignDone -> "Boss rush unlocked on the main menu."
                level != null -> "${level.code} ${level.title}"
                else -> "Sunrise ${(core.dawnProgress() * 100).toInt()}% · Best $savedBest$bosses"
            }
    }

    private fun updateSettingButton(
        button: HTMLButtonElement,
        enabled: Boolean,
    ) {
        button.setAttribute("aria-pressed", enabled.toString())
        button.querySelector("span")?.textContent = if (enabled) "on" else "off"
    }
}

/** How the `?boss=` shortcut names a bird: "grey_owl", "kestrel", "night_raven"; any part of the name matches. */
private fun shortcutName(kind: BossKind): String =
    when (kind) {
        is CalmBoss -> kind.name
        is EnrageableBoss -> kind.name
    }.lowercase()

/** Formats seconds as m:ss.t, such as 1:07.4. */
private fun formatTime(seconds: Float): String {
    val tenths = (seconds * 10).toInt()
    val wholeSeconds = tenths / 10
    return "${wholeSeconds / 60}:${(wholeSeconds % 60).toString().padStart(2, '0')}.${tenths % 10}"
}

private inline fun <reified T : HTMLElement> element(id: String): T = document.getElementById(id) as T

private fun readSetting(key: String): String? =
    try {
        window.localStorage.getItem("skywright.$key")
    } catch (_: Throwable) {
        null
    }

private fun writeSetting(
    key: String,
    value: String,
) {
    try {
        window.localStorage.setItem("skywright.$key", value)
    } catch (_: Throwable) {
        // Play remains available when the browser blocks storage.
    }
}
