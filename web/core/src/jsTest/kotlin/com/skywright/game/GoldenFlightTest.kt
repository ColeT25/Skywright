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
 * arrive, and how they are kept can change without changing play. A closing
 * doorway's size is hashed in place of the open timer that shrinks it.
 *
 * A failure means gameplay changed. If that was intended, or [TestPilot] was
 * changed, paste the printed values over [EXPECTED].
 */
class GoldenFlightTest {
    private class Flight(
        val name: String,
        val frames: Int,
        val make: () -> GameCore,
        /** Makes a fresh player for each flight; it plays one frame per call, as [TestPilot.guide] does. */
        val controller: () -> (game: GameCore, frame: Int, held: Int) -> Int = { TestPilot()::guide },
    )

    private val flights =
        Campaign.levels.map { level -> Flight("level ${level.code}", 9_000, { GameCore(GameMode.Level(level), 19) }) } +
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
                Flight(
                    "endless enraged shrike",
                    3_000,
                    { GameCore(GameMode.Endless(opener = OpeningBoss.Enraged(EnrageableBoss.SHRIKE)), 6) },
                ),
                Flight("endless nightjar", 3_000, { GameCore(GameMode.Endless(opener = OpeningBoss.Calm(EnrageableBoss.NIGHTJAR)), 7) }),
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
                Flight("endless long glides", 3_600, { GameCore(seed = 7, invincible = true) }, { ::longGlides }),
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
        val hash = Fnv1a()
        val checkpoints = mutableListOf<String>()
        val play = flight.controller()
        var held = 0
        var frame = 0
        while (frame < flight.frames && game.world.phase == GamePhase.PLAYING) {
            held = play(game, frame, held)
            game.step()
            game.world.assertInvariants("in ${flight.name} at frame $frame")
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
                    append("|w${it.x},${it.gapCenter},${isPulseTarget(it)},${it.scored},${it.baseCenter}")
                    append(",${it.weakHalfHeight},${it.openingHeight},${it.driftAmplitude},${it.driftPhase}")
                    // Only closing walls add their doorway's current size, so other flights keep their values.
                    it.closing?.let { closing -> append(",c${closing.rate},${closing.floor},${it.doorwayHeight}") }
                }
                gusts.forEach { append("|g${it.x},${it.width},${it.direction},${it.strength},${it.dispersing}") }
                pulse?.let { append("|p${it.x},${it.y}") }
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
                "level 1-1" to listOf("dc8a7a77", "6b15aa8f", "384dd57b@1303:WON"),
                "level 1-2" to listOf("9bd7b25c", "404b2457", "912f9d6f@1348:WON"),
                "level 1-3" to listOf("60e32bc7", "4d17fc30", "f043b220@1488:WON"),
                "level 1-4" to listOf("79da87dc", "deb45278", "a12708c9@1444:WON"),
                "level 1-5" to listOf("1065fe9e", "13f0e2c4@625:WON"),
                "level 2-1" to listOf("8052f657", "c5760d2e", "a94f3942@1398:WON"),
                "level 2-2" to listOf("4c496583", "acc3bdeb", "5060c585@1542:WON"),
                "level 2-3" to listOf("8ddcc2ab", "516d42f8", "44642ffb@1564:WON"),
                "level 2-4" to listOf("c95a5806", "1f0dd147", "9918f6c9@1708:WON"),
                "level 2-5" to listOf("f350816c", "d1df00b6@1183:WON"),
                "level 3-1" to listOf("c5ee6fdc", "64942c2e@1147:WON"),
                "level 3-2" to listOf("deaf7489", "6d0d8c90", "05e5fbed@1248:WON"),
                "level 3-3" to listOf("1688be2c", "bb9ab5ea", "6fa0df1d@1487:WON"),
                "level 3-4" to listOf("18c4a9c6", "39f1447f", "d81fc377@1556:WON"),
                "level 3-5" to
                    listOf(
                        "5acdc240",
                        "7f4d04cf",
                        "481338c8",
                        "4cecf055",
                        "6656167f",
                        "0d42aedf",
                        "f78b18bd",
                        "62accef3",
                        "a11e5c86@5003:WON",
                    ),
                "level 4-1" to listOf("b0af8b48", "cf9014e9@894:WON"),
                "level 4-2" to listOf("3d814d23", "f8855494", "96b2838e@1310:WON"),
                "level 4-3" to listOf("e29bb75f", "8c2f52ff", "03db7554@1490:WON"),
                "level 4-4" to listOf("78b9757d", "ddef6401", "ce39a590@1569:WON"),
                "level 4-5" to listOf("83038289", "6328998e", "4e8c6176", "f1ef6401@1881:WON"),
                "level 5-1" to listOf("8ade0e07", "5ec5514c@1195:WON"),
                "level 5-2" to listOf("e53a1e84", "08411864", "1f30a3e0@1260:WON"),
                "level 5-3" to listOf("df506b9a", "fe1e7f53", "1591de06@1640:WON"),
                "level 5-4" to listOf("e06bbbbd", "9594d675", "71fbdce7@1336:WON"),
                "level 5-5" to listOf("f6fd7d38", "255cacee", "2231d782", "2e6d6916@2228:WON"),
                "level 6-1" to listOf("587cd655", "af346900", "d6d7b7d0@1447:WON"),
                "level 6-2" to listOf("c4836ce3", "6dd2d162", "b0f80403@1540:WON"),
                "level 6-3" to listOf("088954ea", "93092af8", "3bdd9613@1322:WON"),
                "level 6-4" to listOf("1f26a31c", "704522da", "e2cb8dca", "1f338169@1895:WON"),
                "level 6-5" to
                    listOf(
                        "3204d7d4",
                        "95c11e3f",
                        "8fdc34ed",
                        "52560901",
                        "d791d9d7",
                        "7c05998d",
                        "f6dfd926",
                        "49850b7f",
                        "ff5f0314",
                        "392f7884",
                        "cb525625",
                        "d731cc60",
                        "5d96fa8c",
                        "e8fbe41c@8293:WON",
                    ),
                "endless" to
                    listOf(
                        "0a671dfe",
                        "bb710ca4",
                        "e9dacb94",
                        "0d834c3d",
                        "dfb93e26",
                        "2fc257b9",
                        "80635f3b",
                        "7c8c4ae0",
                        "17f0e2a2",
                        "e617c003",
                        "f3e6e87b",
                        "9d40b59d",
                        "d4236892",
                        "b5d21162",
                        "3117d6c2",
                        "85a08546",
                        "3425f76a",
                        "eb3708de",
                        "6a1b7b3b",
                        "20e3721e",
                        "515949f7",
                        "cc09a8a4",
                        "b7143786",
                        "6fa67e23",
                        "f467af84",
                        "f09fc37c",
                        "8c170402",
                        "419adddc",
                        "f19122f0",
                        "967e7f71",
                        "f8e82b6c",
                        "d5eb6f2b",
                        "0cb6401e",
                        "0cb6401e@19800:PLAYING",
                    ),
                "endless sunrise 60" to
                    listOf(
                        "3c9efce8",
                        "e3f0e768",
                        "defeddc5",
                        "050daf11",
                        "627aa3d4",
                        "6965d820",
                        "12a6ab02",
                        "f5a83baf",
                        "123c1723",
                        "17fbebea",
                        "17fbebea@6000:PLAYING",
                    ),
                "endless owl" to listOf("d402e90c", "be2d5bc8", "0cbf7167", "ea961888", "a49536ad", "a49536ad@3000:PLAYING"),
                "endless enraged kestrel" to listOf("ca84d8ac", "68c562ba", "a0535f5e", "75607bab", "8389f4f4", "8389f4f4@3000:PLAYING"),
                "endless enraged raven" to listOf("5f0b04fc", "89c89b6e", "5596b285", "0caa27b5@2057:OVER"),
                "endless enraged shrike" to listOf("79ab8094", "8ddaf25b", "78798ab9", "8821224a", "48f9f8e3", "48f9f8e3@3000:PLAYING"),
                "endless nightjar" to listOf("c1b61aca", "cbe5a512", "1c3c9473", "e3850929", "2a5eec1b", "2a5eec1b@3000:PLAYING"),
                "boss rush" to
                    listOf(
                        "1522c182",
                        "1ae1999b",
                        "caca7330",
                        "76d3ca57",
                        "ad4b1dd8",
                        "0e2c2ae7",
                        "e9769c09",
                        "88d74e8b",
                        "4ca73f42",
                        "0e45ff37",
                        "394f97c4",
                        "bdb93233",
                        "2a98f9f6",
                        "ead6555c",
                        "a2a47a12",
                        "107ec120",
                        "6da02351",
                        "3835d1b4",
                        "6964ee73",
                        "79464878@11725:WON",
                    ),
                "practice open sky" to listOf("61b6f4b0", "13693e9c", "13693e9c@1200:PLAYING"),
                "practice aim" to listOf("779f9cee", "a16292b3", "a16292b3@1200:PLAYING"),
                "practice clear" to listOf("00459d29", "e4489f5d", "e4489f5d@1200:PLAYING"),
                "endless long glides" to
                    listOf("aac78fd0", "da2bca9b", "e2ad4a49", "5755a66a", "98e88fc4", "8daaca8e", "8daaca8e@3600:PLAYING"),
            )
    }
}
