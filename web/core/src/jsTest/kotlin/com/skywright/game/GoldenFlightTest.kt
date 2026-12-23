package com.skywright.game

import kotlin.test.Test
import kotlin.test.assertEquals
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
 * The clocks are left out too: their effects show in what spawns and when bosses
 * arrive, and how they are kept can change without changing play.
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
        /** Makes a fresh player for each flight; it plays one frame per call, as [TestPilot.guide] does. */
        val controller: () -> (game: GameCore, frame: Int, held: Int) -> Int = { TestPilot()::guide },
    )

    private val flights =
        Campaign.levels.map { level -> Flight("level ${level.code}", 6_000, { GameCore(GameMode.Level(level), 19) }) } +
            listOf(
                Flight("endless", 19_800, { GameCore(seed = 19) }),
                Flight("endless sunrise 60", 6_000, { GameCore(GameMode.Endless(sunrise = 60), 2) }),
                Flight("endless owl", 3_000, { GameCore(GameMode.Endless(opener = OpeningBoss.Calm(CalmBoss.GREY_OWL)), 3) }),
                Flight(
                    "endless enraged kestrel",
                    3_000,
                    { GameCore(GameMode.Endless(opener = OpeningBoss.Enraged(EnrageableBoss.KESTREL)), 4) },
                ),
                Flight(
                    "endless enraged raven",
                    3_000,
                    { GameCore(GameMode.Endless(opener = OpeningBoss.Enraged(EnrageableBoss.NIGHT_RAVEN)), 5) },
                ),
                Flight("boss rush", 12_000, { GameCore(GameMode.BossRush, 19) }),
                // The tutorial's three lesson layouts: open sky, a wall to aim at, and an opened wall.
                Flight("practice open sky", 1_200, { GameCore(GameMode.Practice(emptyList()), 19) }),
                Flight("practice aim", 1_200, { GameCore(GameMode.Practice(listOf(PracticeWall(260f, 350f, 246f))), 19) }),
                Flight(
                    "practice clear",
                    1_200,
                    { GameCore(GameMode.Practice(listOf(PracticeWall(260f, 350f, 246f, opened = true))), 19) },
                ),
                // The pilot only taps and makes short holds, so cover long glides and the glide boost separately.
                Flight("endless long glides", 3_600, { GameCore(seed = 7) }, { it.invincible = true }, { ::longGlides }),
            )

    /** Two games of the same mode and seed are two runs of the same flight: nothing else may change them. */
    @Test fun theSameModeAndSeedPlayTheSameFlight() {
        for (flight in flights.filter { it.name in listOf("endless", "level 3-5", "boss rush") }) {
            assertEquals(fly(flight), fly(flight), flight.name)
        }
    }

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
        val play = flight.controller()
        var held = 0
        var frame = 0
        while (frame < flight.frames && game.world.phase == GamePhase.PLAYING) {
            held = play(game, frame, held)
            game.update(1f / 60f)
            hash.add(fingerprint(game, game.takeEvents()))
            frame++
            if (frame % CHECKPOINT_FRAMES == 0) checkpoints += hash.hex()
        }
        // The last entry also records where and how the flight ended.
        checkpoints += "${hash.hex()}@$frame:${game.world.phase}"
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
            else -> if (beat > 120 && game.world.moth.y > 380f && game.world.moth.vy > 0f) game.flap()
        }
        return held
    }

    /** Everything that decides how the flight plays out, as text. */
    private fun fingerprint(
        game: GameCore,
        events: List<GameEvent>,
    ): String =
        buildString {
            val nextBossAt = (game.rules as? EndlessRules)?.nextBossAt ?: 0f
            with(game.world) {
                append("$phase|${moth.y},${moth.vy}|$score,$bossesDefeated|$distanceTravelled,$nextBossAt")
                append("|${moth.gliding},${moth.shotCooldown},${moth.glideBoost}|e${events.joinToString(",")}")
                walls.forEach {
                    append("|w${it.id},${it.x},${it.gapCenter},${it.pulsePending},${it.scored},${it.baseCenter}")
                    append(",${it.weakHalfHeight},${it.openingHeight},${it.driftAmplitude},${it.driftPhase}")
                }
                gusts.forEach { append("|g${it.x},${it.width},${it.direction},${it.strength},${it.dispersing}") }
                pulses.forEach { append("|p${it.targetId},${it.x},${it.y}") }
            }
            game.world.boss?.let { boss ->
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
                "level 1-1" to listOf("63674241", "2cf8f4a8", "3030d59d@1303:WON"),
                "level 1-2" to listOf("c2b00b2b", "9315f9b4", "d181855f@1348:WON"),
                "level 1-3" to listOf("b028629b", "c3c793ad", "7b0d90c5@1488:WON"),
                "level 1-4" to listOf("c430e3d5", "a6880c1d", "4679d22e@1444:WON"),
                "level 1-5" to listOf("67eba52a", "f4696d88@625:WON"),
                "level 2-1" to listOf("ff604ad5", "7fe6ec81", "5636ff9c@1398:WON"),
                "level 2-2" to listOf("ccc8cfdb", "394f9110", "a784c536@1542:WON"),
                "level 2-3" to listOf("b113331b", "4341228d", "7e1659b9@1564:WON"),
                "level 2-4" to listOf("490e3a89", "694f293f", "4b260191@1708:WON"),
                "level 2-5" to listOf("2974ad42", "cd0028c6@1183:WON"),
                "level 3-1" to listOf("066deaab", "be03cde1@1147:WON"),
                "level 3-2" to listOf("2ec45cb6", "e33ef68c", "7ea43f45@1248:WON"),
                "level 3-3" to listOf("fcd814a2", "e2644209", "8e107630@1487:WON"),
                "level 3-4" to listOf("2207edd0", "c62de091", "76db1aba@1556:WON"),
                "level 3-5" to
                    listOf(
                        "e4b05694",
                        "aa91fd09",
                        "6bfe7902",
                        "01625c53",
                        "6cefabe1",
                        "f1fafeef",
                        "8a1e1183",
                        "a12ae45d",
                        "72acbec8@5003:WON",
                    ),
                "level 4-1" to listOf("ccd811f6", "d9ceab9c@894:WON"),
                "level 4-2" to listOf("bafc3c1a", "95251877", "aaf2bb87@1310:WON"),
                "level 4-3" to listOf("fb9acec1", "c8d9e7ca", "3031de5f@1490:WON"),
                "level 4-4" to listOf("a91f4a6a", "7bd44d40", "775ffb3e@1569:WON"),
                "level 4-5" to listOf("72b261e7", "bc2bc61a", "9e287ab0", "86b885eb@1881:WON"),
                "endless" to
                    listOf(
                        "f7166995",
                        "65d37227",
                        "de48ce4d",
                        "88f7618a",
                        "c133a804",
                        "dffac5ee",
                        "ac550692",
                        "50825f09",
                        "2a4cff25",
                        "167c13c5",
                        "330c1fcf",
                        "69a300af",
                        "9322ecb3",
                        "61c1ebe9",
                        "a8e4b259",
                        "0f2b1230",
                        "fbc2ee62",
                        "068d60c5",
                        "27b9bee1",
                        "89e15b35",
                        "a67e060f",
                        "293d5cde",
                        "a4b221c1",
                        "550a308d",
                        "3939011a",
                        "3c371175",
                        "c037144f",
                        "f0ed3a69",
                        "1725fb5a",
                        "ec74d76d",
                        "1830ead8",
                        "32c4cd2d",
                        "426051d1",
                        "426051d1@19800:PLAYING",
                    ),
                "endless sunrise 60" to
                    listOf(
                        "0c04d59e",
                        "2f216b42",
                        "ff1ef210",
                        "7d68cec9",
                        "5454a6a6",
                        "197e6865",
                        "dcb69c6e",
                        "0611f47f",
                        "2ebc4964",
                        "310ccd6b",
                        "310ccd6b@6000:PLAYING",
                    ),
                "endless owl" to listOf("06ab303a", "aad231c9", "c0798139", "df272e8e", "4a3dc391", "4a3dc391@3000:PLAYING"),
                "endless enraged kestrel" to listOf("15736dc9", "669a4911", "bd7cc84d", "7d3dcddc", "85e0a1aa", "85e0a1aa@3000:PLAYING"),
                "endless enraged raven" to listOf("22c5be66", "0039db14", "3579a6e1", "ca07fca9@2057:OVER"),
                "boss rush" to
                    listOf(
                        "37c2defa",
                        "98ecadaf",
                        "c539a7f0",
                        "87e98189",
                        "c7f3d92a",
                        "9a56fd75",
                        "f8b92eb1",
                        "6acb999b",
                        "6d449066",
                        "4a24e06f@5472:WON",
                    ),
                "practice open sky" to listOf("61b6f4b0", "13693e9c", "13693e9c@1200:PLAYING"),
                "practice aim" to listOf("9724f6f2", "fbedc707", "fbedc707@1200:PLAYING"),
                "practice clear" to listOf("20f14f25", "eae447b9", "eae447b9@1200:PLAYING"),
                "endless long glides" to
                    listOf("b25119dc", "89e1f757", "daf36938", "196386b0", "d76b2c9c", "2ecef031", "2ecef031@3600:PLAYING"),
            )
    }
}
