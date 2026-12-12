package com.skywright.game

import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.fail

/**
 * Pins the simulation's exact behavior in every mode, so a refactor that is
 * meant to change nothing can prove it. Each flight is played with a fixed
 * seed by [TestPilot], or by a short script for moves the pilot never makes.
 * Only behavior a flight exercises is pinned, so cover new mechanics here too. Every frame's gameplay state feeds a running hash, and a
 * checkpoint is recorded every [CHECKPOINT_FRAMES] frames, so a divergence
 * points to the ten seconds in which it happened.
 *
 * Only state that decides how a flight plays out is hashed. Visual-only state
 * (sparks, the aim guide's fade, a wall's open and miss animation timers) and
 * values the game itself never reads (such as the last doorway's height) are
 * left out on purpose, so moving or removing them does not disturb these values.
 *
 * A failure means gameplay changed. If that was intended, or [TestPilot] was
 * changed, paste the printed values over [EXPECTED].
 */
class GoldenFlightTest {
    private class Flight(
        val name: String,
        val frames: Int,
        val make: () -> GameCore,
        /** Runs after start and before the first frame. */
        val prepare: (GameCore) -> Unit = {},
        /** Plays one frame, as [TestPilot.guide] does. */
        val controller: (game: GameCore, frame: Int, held: Int) -> Int = TestPilot::guide,
    )

    private val flights =
        Campaign.levels.map { level -> Flight("level ${level.code}", 6_000, { GameCore(GameMode.Level(level), Random(19)) }) } +
            listOf(
                Flight("endless", 19_800, { GameCore(random = Random(19)) }),
                Flight("endless sunrise 60", 6_000, { GameCore(GameMode.Endless(sunrise = 60), Random(2)) }),
                Flight("endless owl", 3_000, { GameCore(GameMode.Endless(opener = OpeningBoss.Calm(CalmBoss.GREY_OWL)), Random(3)) }),
                Flight(
                    "endless enraged kestrel",
                    3_000,
                    { GameCore(GameMode.Endless(opener = OpeningBoss.Enraged(EnrageableBoss.KESTREL)), Random(4)) },
                ),
                Flight(
                    "endless enraged raven",
                    3_000,
                    { GameCore(GameMode.Endless(opener = OpeningBoss.Enraged(EnrageableBoss.NIGHT_RAVEN)), Random(5)) },
                ),
                Flight("boss rush", 12_000, { GameCore(GameMode.BossRush, Random(19)) }),
                // A crash and a restart. A level restarts exactly like a fresh flight; Endless keeps
                // drawing from the same random stream today, so its restart gets new walls.
                Flight(
                    "level 1-3 restart",
                    6_000,
                    { GameCore(GameMode.Level(checkNotNull(Campaign.level("1-3"))), Random(19)) },
                    ::crashAndRestart,
                ),
                Flight("endless restart", 6_000, { GameCore(random = Random(19)) }, ::crashAndRestart),
                // The tutorial's three lesson layouts: open sky, a wall to aim at, and an opened wall.
                Flight("practice open sky", 1_200, { GameCore(GameMode.Practice(emptyList()), Random(19)) }),
                Flight("practice aim", 1_200, { GameCore(GameMode.Practice(listOf(PracticeWall(260f, 350f, 246f))), Random(19)) }),
                Flight(
                    "practice clear",
                    1_200,
                    { GameCore(GameMode.Practice(listOf(PracticeWall(260f, 350f, 246f, opened = true))), Random(19)) },
                ),
                // The pilot only taps and makes short holds, so cover long glides and the glide boost separately.
                Flight("endless long glides", 3_600, { GameCore(random = Random(7)) }, { it.invincible = true }, ::longGlides),
            )

    @Test fun everyModePlaysExactlyAsRecorded() {
        val actual = flights.associate { it.name to fly(it) }
        val changed = flights.filter { actual[it.name] != EXPECTED[it.name] }
        if (changed.isEmpty()) return
        val details =
            changed.joinToString("\n") { flight ->
                val expected = EXPECTED[flight.name].orEmpty()
                val got = actual.getValue(flight.name)
                val at = got.indices.firstOrNull { got[it] != expected.getOrNull(it) } ?: got.size
                "  ${flight.name}: first differs at checkpoint $at (about ${at * CHECKPOINT_FRAMES / 60} s)"
            }
        val replacement =
            flights.joinToString("\n") { flight ->
                "            \"${flight.name}\" to listOf(${actual.getValue(flight.name).joinToString { "\"$it\"" }}),"
            }
        fail("Gameplay changed in ${changed.size} flight(s):\n$details\n\nIf intended, replace EXPECTED's entries with:\n$replacement")
    }

    private fun fly(flight: Flight): List<String> {
        val game = flight.make()
        game.start()
        flight.prepare(game)
        val hash = Fnv1a()
        val checkpoints = mutableListOf<String>()
        var held = 0
        var frame = 0
        while (frame < flight.frames && game.phase == GamePhase.PLAYING) {
            held = flight.controller(game, frame, held)
            game.update(1f / 60f)
            hash.add(fingerprint(game, game.takeEvents()))
            frame++
            if (frame % CHECKPOINT_FRAMES == 0) checkpoints += hash.hex()
        }
        // The last entry also records where and how the flight ended.
        checkpoints += "${hash.hex()}@$frame:${game.phase}"
        return checkpoints
    }

    /** Holds 2 s out of every 3 s, so the glide outlasts the 1.33 s the boost needs to reach its cap. */
    private fun longGlides(
        game: GameCore,
        frame: Int,
        held: Int,
    ): Int {
        when (val beat = frame % 180) {
            0 -> game.beginPress()
            120 -> game.endPress(beat / 60f)
            else -> if (beat > 120 && game.birdY > 380f && game.birdVy > 0f) game.flap()
        }
        return held
    }

    private fun crashAndRestart(game: GameCore) {
        while (game.phase == GamePhase.PLAYING) game.update(1f / 60f)
        game.restart()
    }

    /** Everything that decides how the flight plays out, as text. */
    private fun fingerprint(
        game: GameCore,
        events: List<GameEvent>,
    ): String =
        buildString {
            with(game) {
                append("$phase|$birdY,$birdVy|$score,$bossesDefeated|$elapsed,$distanceTravelled,$nextBossAt")
                append("|$gliding,$shotCooldown,$glideBoost|e${events.joinToString(",")}")
                walls.forEach {
                    append("|w${it.id},${it.x},${it.gapCenter},${it.pulsePending},${it.scored},${it.baseCenter}")
                    append(",${it.weakHalfHeight},${it.openingHeight},${it.driftAmplitude},${it.driftPhase}")
                }
                gusts.forEach { append("|g${it.x},${it.width},${it.direction},${it.strength},${it.dispersing}") }
                pulses.forEach { append("|p${it.targetId},${it.x},${it.y}") }
            }
            game.boss?.let { boss ->
                with(boss) {
                    append("|b$kind,$state,$x,$y,$stateTime,$health,$targetY,$enraged,$fury,$charging,$chargeSeconds,$volleyGap")
                    shots.forEach { append("|s${it.x},${it.y},${it.vx},${it.vy},${it.laneY}") }
                }
            }
        }

    /** 32-bit FNV-1a: small, stable, and identical on every run. */
    private class Fnv1a {
        private var hash = 0x811c9dc5.toInt()

        fun add(text: String) {
            for (char in text) {
                hash = (hash xor char.code) * 16777619
            }
        }

        fun hex(): String = hash.toUInt().toString(16).padStart(8, '0')
    }

    private companion object {
        /** Ten seconds of game time. */
        const val CHECKPOINT_FRAMES = 600

        val EXPECTED: Map<String, List<String>> =
            mapOf(
                "level 1-1" to listOf("52fce649", "ebb05327", "2e6b92a9@1303:WON"),
                "level 1-2" to listOf("e784920b", "a1960b41", "df89c8ae@1348:WON"),
                "level 1-3" to listOf("583acf27", "ed80c6ea", "2e9b862b@1488:WON"),
                "level 1-4" to listOf("e41634b9", "d9cfed78", "55671940@1444:WON"),
                "level 1-5" to listOf("c1e97201", "bf1741ce@625:WON"),
                "level 2-1" to listOf("ccf96229", "91b1048c", "a870dc16@1398:WON"),
                "level 2-2" to listOf("1bdd7305", "06d0760f", "4be2e108@1542:WON"),
                "level 2-3" to listOf("85b9b5c3", "c4a801c4", "323b334a@1564:WON"),
                "level 2-4" to listOf("f0716129", "54c6b666", "8fa6ccc3@1708:WON"),
                "level 2-5" to listOf("a3a8fd02", "60fbf8b4@1183:WON"),
                "level 3-1" to listOf("467a3ed1", "e294aaf6@1147:WON"),
                "level 3-2" to listOf("f7b87d00", "e40edaa9", "c3459d81@1248:WON"),
                "level 3-3" to listOf("3596255a", "2b2393a0", "c2a112ce@1487:WON"),
                "level 3-4" to listOf("3d9e2a98", "fabd2e30", "56553045@1556:WON"),
                "level 3-5" to
                    listOf(
                        "7dd975b3",
                        "e7dbc0f4",
                        "6ccdbe4b",
                        "102227d0",
                        "5ea5ffb4",
                        "184cad50",
                        "ea23f83e",
                        "e4764672",
                        "4f884614@5003:WON",
                    ),
                "endless" to
                    listOf(
                        "305c7ee5",
                        "24c04e98",
                        "c2928258",
                        "e75fe164",
                        "ff820bcf",
                        "aadc0d76",
                        "9a3d630b",
                        "1f416560",
                        "b9da3a57",
                        "43c2d004",
                        "0108e3f3",
                        "543e8cae",
                        "37e87e76",
                        "c07f43b1",
                        "9122a3d9",
                        "19761b67",
                        "2e60369d",
                        "3df12069",
                        "de711f00",
                        "5d753ea1",
                        "a1f4e0f6",
                        "02e62c4e",
                        "c6ee8b8e",
                        "ead8907f",
                        "36bd280c",
                        "1242bc84",
                        "ce6bacfe",
                        "9975ab51",
                        "9d3882d5",
                        "0db30657",
                        "007728d1",
                        "3f7515cd",
                        "c66a8f63",
                        "c66a8f63@19800:PLAYING",
                    ),
                "endless sunrise 60" to
                    listOf(
                        "69b77fca",
                        "921fea98",
                        "57ee3dec",
                        "73a65e19",
                        "55f2807e",
                        "989c19ab",
                        "1d1b269e",
                        "3f8db5ba",
                        "93fb6166",
                        "df5ee413",
                        "df5ee413@6000:PLAYING",
                    ),
                "endless owl" to listOf("15a89c4c", "e4959367", "386bb525", "45664391", "98a4470e", "98a4470e@3000:PLAYING"),
                "endless enraged kestrel" to listOf("4b2fbdf4", "cc5a206f", "bc3aec08", "d9b001c0", "85b1aa50", "85b1aa50@3000:PLAYING"),
                "endless enraged raven" to listOf("35778c3e", "7dae8d54", "88810bd1", "890dd625@2057:OVER"),
                "boss rush" to listOf("e4762b64", "f3033366", "5bd9b1cf", "00a3531d", "0a6c70ef", "37690ff3", "e9ef9037@3781:WON"),
                "level 1-3 restart" to listOf("583acf27", "ed80c6ea", "2e9b862b@1488:WON"),
                "endless restart" to
                    listOf(
                        "7b9bd171",
                        "02505023",
                        "ba91bffe",
                        "162457e3",
                        "0ac400db",
                        "a6224451",
                        "1c5f37ab",
                        "2be8956a",
                        "1e7010f7",
                        "ffd04d38",
                        "ffd04d38@6000:PLAYING",
                    ),
                "endless long glides" to
                    listOf("bf82d3d2", "bcc58748", "b7f6327f", "96b3a07c", "8ca62e2b", "ffdc01c5", "ffdc01c5@3600:PLAYING"),
                "practice open sky" to listOf("3f5f965e", "f1edc53f", "f1edc53f@1200:PLAYING"),
                "practice aim" to listOf("824cd296", "9888e52e", "9888e52e@1200:PLAYING"),
                "practice clear" to listOf("e552ae95", "33d06752", "33d06752@1200:PLAYING"),
            )
    }
}
