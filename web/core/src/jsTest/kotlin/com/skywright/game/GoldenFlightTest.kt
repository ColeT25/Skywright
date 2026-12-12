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
 * Visual-only state (sparks, the aim guide's fade, a wall's open and miss
 * animation timers) is left out on purpose, so moving it out of the simulation
 * does not disturb these values.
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
                // A crash and a restart, so a new run must start exactly like the first one.
                Flight(
                    "level 1-3 restart",
                    6_000,
                    { GameCore(GameMode.Level(checkNotNull(Campaign.level("1-3"))), Random(19)) },
                    ::crashAndRestart,
                ),
                Flight("endless restart", 6_000, { GameCore(random = Random(19)) }, ::crashAndRestart),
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
            hash.add(fingerprint(game))
            game.events.clear()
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
    private fun fingerprint(game: GameCore): String =
        buildString {
            with(game) {
                append("$phase|$birdY,$birdVy|$score,$best,$bossesDefeated|$elapsed,$distanceTravelled,$nextBossAt")
                append("|$gliding,$shotCooldown,$glideBoost,$lastCutY|e${events.joinToString(",")}")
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
                "level 1-1" to listOf("8f42f6ed", "69da2087", "ec7a4039@1303:WON"),
                "level 1-2" to listOf("f6de55ff", "5e1fc75d", "f4d37f46@1348:WON"),
                "level 1-3" to listOf("34d155d7", "8acd8db6", "f0a2b471@1488:WON"),
                "level 1-4" to listOf("70aea8a5", "09d8bca7", "69dd3bf4@1444:WON"),
                "level 1-5" to listOf("30ebe61b", "17a3ec22@625:WON"),
                "level 2-1" to listOf("ac0f52d1", "dc834ebc", "19b80c5c@1398:WON"),
                "level 2-2" to listOf("320cc193", "0aca6de0", "3f5a859f@1542:WON"),
                "level 2-3" to listOf("e39d85d3", "8502c98e", "f1d24885@1564:WON"),
                "level 2-4" to listOf("16eaff85", "9f6c7fda", "6ddf03c6@1708:WON"),
                "level 2-5" to listOf("84a12e2b", "a838abd7@1183:WON"),
                "level 3-1" to listOf("98021a66", "654f713d@1147:WON"),
                "level 3-2" to listOf("eac41689", "21848491", "d0a9e273@1248:WON"),
                "level 3-3" to listOf("9c2a6d20", "706cd605", "8b6293db@1487:WON"),
                "level 3-4" to listOf("9e24d3f9", "d160c687", "d41088ab@1556:WON"),
                "level 3-5" to
                    listOf(
                        "0192e203",
                        "f113c676",
                        "b980ce31",
                        "4f757784",
                        "acea3c24",
                        "3c1ea8fa",
                        "82a923e4",
                        "bad8e9ce",
                        "01078b83@5003:WON",
                    ),
                "endless" to
                    listOf(
                        "be812721",
                        "884682cb",
                        "48003628",
                        "5ad7bd44",
                        "a3a342d4",
                        "4876bc9a",
                        "997f5059",
                        "af27ae90",
                        "23cb198b",
                        "3b5fca97",
                        "3a5a4b1c",
                        "bf5a3d43",
                        "f3388015",
                        "a9aa22a6",
                        "36801a29",
                        "e9224ad6",
                        "61561130",
                        "a7e6386e",
                        "768dfd62",
                        "983e11bc",
                        "6d413e17",
                        "d5b7edb5",
                        "d1994e3d",
                        "fd1de18c",
                        "8ac614aa",
                        "37e386b1",
                        "72dd5b2d",
                        "8eaedc1a",
                        "d0bdd62b",
                        "3770a9e3",
                        "740a2e18",
                        "c67731bd",
                        "2d855afe",
                        "2d855afe@19800:PLAYING",
                    ),
                "endless sunrise 60" to
                    listOf(
                        "0adb113c",
                        "f54caca1",
                        "7fe4351a",
                        "d1616b55",
                        "bdd6893b",
                        "2056ff7d",
                        "af6aaa18",
                        "c0043de7",
                        "6baf91eb",
                        "0a0ee311",
                        "0a0ee311@6000:PLAYING",
                    ),
                "endless owl" to listOf("0a397362", "41c045f9", "9ef626cd", "89d2379a", "8d84dcd7", "8d84dcd7@3000:PLAYING"),
                "endless enraged kestrel" to listOf("ac9c1376", "226c3b5a", "e6f4c439", "4f3bb561", "c0f61006", "c0f61006@3000:PLAYING"),
                "endless enraged raven" to listOf("bfec31a2", "a6685374", "27b8080d", "dd26baf1@2057:OVER"),
                "boss rush" to listOf("6ff76f84", "74aa7d26", "b57010e7", "98d692d9", "e0f55987", "3dcda4ab", "97d57feb@3781:WON"),
                "level 1-3 restart" to listOf("34d155d7", "8acd8db6", "f0a2b471@1488:WON"),
                "endless restart" to
                    listOf(
                        "246a44a7",
                        "2f9d712e",
                        "530e8379",
                        "fcace6f3",
                        "1c570b0e",
                        "98c52f17",
                        "9edadb83",
                        "dbbcf203",
                        "5129230e",
                        "ce59a624",
                        "ce59a624@6000:PLAYING",
                    ),
                "endless long glides" to
                    listOf("d1ccca56", "c0df93a2", "1062f602", "7d7cc86f", "18e0d054", "47ac189f", "47ac189f@3600:PLAYING"),
            )
    }
}
