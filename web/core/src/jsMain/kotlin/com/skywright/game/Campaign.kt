package com.skywright.game

public class Chapter internal constructor(
    public val number: Int,
    public val title: String,
    public val levels: List<FlightLevel>,
)

/** Four chapters of authored levels, each ending in a boss bird. */
public object Campaign {
    public val chapters: List<Chapter> =
        listOf(
            chapter(
                1,
                "Dusk",
                Plan(
                    "First Flight",
                    110f,
                    220f,
                    listOf(
                        LevelWall(320f, 350f),
                        LevelWall(740f, 365f),
                        LevelWall(1160f, 345f),
                        LevelWall(1580f, 355f),
                        LevelWall(2000f, 340f),
                        LevelWall(2420f, 350f),
                    ),
                ),
                Plan(
                    "Paper Maze",
                    125f,
                    172f,
                    listOf(
                        LevelWall(320f, 350f),
                        LevelWall(740f, 283f),
                        LevelWall(1160f, 383f),
                        LevelWall(1580f, 313f),
                        LevelWall(2000f, 397f),
                        LevelWall(2420f, 308f),
                        LevelWall(2840f, 365f),
                    ),
                ),
                Plan(
                    "Crosswinds",
                    135f,
                    184f,
                    listOf(
                        LevelWall(320f, 350f),
                        LevelWall(760f, 358f),
                        LevelWall(1380f, 310f, wind = -1),
                        LevelWall(1840f, 358f),
                        LevelWall(2460f, 402f, wind = 1),
                        LevelWall(2920f, 344f),
                        LevelWall(3380f, 355f),
                    ),
                ),
                Plan(
                    "Lantern Row",
                    140f,
                    176f,
                    listOf(
                        LevelWall(320f, 350f),
                        LevelWall(730f, 260f),
                        LevelWall(1140f, 420f),
                        LevelWall(1550f, 300f),
                        LevelWall(2170f, 360f, wind = 1),
                        LevelWall(2580f, 455f),
                        LevelWall(2990f, 330f),
                        LevelWall(3400f, 380f),
                    ),
                ),
                Plan(
                    "Grey Owl",
                    120f,
                    200f,
                    listOf(
                        LevelWall(320f, 350f),
                        LevelWall(740f, 330f),
                    ),
                    CalmBoss.GREY_OWL,
                ),
            ),
            chapter(
                2,
                "Windward",
                Plan(
                    "Updraft Alley",
                    130f,
                    196f,
                    listOf(
                        LevelWall(320f, 380f),
                        LevelWall(940f, 300f, wind = -1),
                        LevelWall(1560f, 280f, wind = -1),
                        LevelWall(2000f, 360f),
                        LevelWall(2620f, 290f, wind = -1),
                        LevelWall(3060f, 350f),
                    ),
                ),
                Plan(
                    "Downpour",
                    135f,
                    188f,
                    listOf(
                        LevelWall(320f, 320f),
                        LevelWall(940f, 410f, wind = 1),
                        LevelWall(1380f, 350f),
                        LevelWall(2000f, 430f, wind = 1),
                        LevelWall(2620f, 450f, wind = 1),
                        LevelWall(3060f, 360f),
                        LevelWall(3500f, 340f),
                    ),
                ),
                Plan(
                    "Switchback",
                    140f,
                    184f,
                    listOf(
                        LevelWall(320f, 350f),
                        LevelWall(940f, 300f, wind = -1),
                        LevelWall(1560f, 420f, wind = 1),
                        LevelWall(2180f, 290f, wind = -1),
                        LevelWall(2800f, 430f, wind = 1),
                        LevelWall(3240f, 350f),
                        LevelWall(3680f, 330f),
                    ),
                ),
                Plan(
                    "Gale Front",
                    150f,
                    180f,
                    listOf(
                        LevelWall(320f, 360f),
                        LevelWall(940f, 290f, wind = -1),
                        LevelWall(1560f, 300f, wind = -1),
                        LevelWall(2180f, 430f, wind = 1),
                        LevelWall(2620f, 340f),
                        LevelWall(3240f, 440f, wind = 1),
                        LevelWall(3860f, 280f, wind = -1),
                        LevelWall(4300f, 350f),
                    ),
                ),
                Plan(
                    "Kestrel",
                    135f,
                    196f,
                    listOf(
                        LevelWall(320f, 350f),
                        LevelWall(940f, 300f, wind = -1),
                        LevelWall(1380f, 370f),
                    ),
                    EnrageableBoss.KESTREL,
                ),
            ),
            chapter(
                3,
                "Drift",
                Plan(
                    "Swaying Lanterns",
                    125f,
                    210f,
                    listOf(
                        LevelWall(320f, 350f),
                        LevelWall(740f, 350f, movement = WallMovement.DriftUntilCut(30f)),
                        LevelWall(1160f, 320f, movement = WallMovement.DriftUntilCut(30f)),
                        LevelWall(1580f, 380f, movement = WallMovement.DriftUntilCut(35f)),
                        LevelWall(2000f, 340f, movement = WallMovement.DriftUntilCut(35f)),
                        LevelWall(2420f, 360f, movement = WallMovement.DriftUntilCut(40f)),
                    ),
                ),
                Plan(
                    "Tidal Paper",
                    135f,
                    200f,
                    listOf(
                        LevelWall(320f, 350f, movement = WallMovement.DriftUntilCut(30f)),
                        LevelWall(740f, 300f, movement = WallMovement.DriftUntilCut(45f)),
                        LevelWall(1160f, 400f, movement = WallMovement.DriftUntilCut(45f)),
                        LevelWall(1580f, 330f, movement = WallMovement.DriftUntilCut(50f)),
                        LevelWall(2000f, 390f, movement = WallMovement.DriftUntilCut(50f)),
                        LevelWall(2420f, 320f, movement = WallMovement.DriftUntilCut(55f)),
                        LevelWall(2840f, 360f, movement = WallMovement.DriftUntilCut(55f)),
                    ),
                ),
                Plan(
                    "Drift and Gust",
                    140f,
                    196f,
                    listOf(
                        LevelWall(320f, 350f, movement = WallMovement.DriftUntilCut(35f)),
                        LevelWall(940f, 300f, wind = -1, movement = WallMovement.DriftUntilCut(35f)),
                        LevelWall(1380f, 380f, movement = WallMovement.DriftUntilCut(45f)),
                        LevelWall(2000f, 420f, wind = 1, movement = WallMovement.DriftUntilCut(40f)),
                        LevelWall(2440f, 330f, movement = WallMovement.DriftUntilCut(50f)),
                        LevelWall(3060f, 310f, wind = -1, movement = WallMovement.DriftUntilCut(45f)),
                        LevelWall(3500f, 360f, movement = WallMovement.DriftUntilCut(50f)),
                    ),
                ),
                Plan(
                    "Last Light",
                    150f,
                    190f,
                    listOf(
                        LevelWall(320f, 360f, movement = WallMovement.DriftUntilCut(40f)),
                        LevelWall(740f, 300f, movement = WallMovement.DriftUntilCut(50f)),
                        LevelWall(1360f, 420f, wind = 1, movement = WallMovement.DriftUntilCut(45f)),
                        LevelWall(1800f, 330f, movement = WallMovement.DriftUntilCut(55f)),
                        LevelWall(2420f, 290f, wind = -1, movement = WallMovement.DriftUntilCut(45f)),
                        LevelWall(2860f, 380f, movement = WallMovement.DriftUntilCut(55f)),
                        LevelWall(3480f, 430f, wind = 1, movement = WallMovement.DriftUntilCut(40f)),
                        LevelWall(3920f, 350f, movement = WallMovement.DriftUntilCut(60f)),
                    ),
                ),
                Plan(
                    "Night Raven",
                    140f,
                    200f,
                    listOf(
                        LevelWall(320f, 350f, movement = WallMovement.DriftUntilCut(35f)),
                        LevelWall(740f, 320f, movement = WallMovement.DriftUntilCut(45f)),
                        LevelWall(1160f, 370f, movement = WallMovement.DriftUntilCut(50f)),
                    ),
                    EnrageableBoss.NIGHT_RAVEN,
                ),
            ),
            chapter(
                4,
                "Stormfront",
                Plan(
                    "After the Cut",
                    120f,
                    232f,
                    listOf(
                        LevelWall(320f, 350f, movement = WallMovement.DriftThroughCut(18f)),
                        LevelWall(820f, 350f),
                        LevelWall(1320f, 350f, movement = WallMovement.DriftUntilCut(28f)),
                        LevelWall(1820f, 365f, movement = WallMovement.DriftThroughCut(22f)),
                    ),
                ),
                Plan(
                    "Wind Signs",
                    125f,
                    228f,
                    listOf(
                        LevelWall(320f, 350f, movement = WallMovement.DriftThroughCut(22f)),
                        LevelWall(1040f, 315f, wind = -1),
                        LevelWall(1760f, 385f, wind = 1),
                        LevelWall(2260f, 350f, movement = WallMovement.DriftThroughCut(26f)),
                        LevelWall(2760f, 360f),
                    ),
                ),
                Plan(
                    "Rising Paper",
                    130f,
                    222f,
                    listOf(
                        LevelWall(320f, 355f),
                        LevelWall(1040f, 320f, wind = -1, movement = WallMovement.DriftThroughCut(26f)),
                        LevelWall(1540f, 360f, movement = WallMovement.DriftUntilCut(32f)),
                        LevelWall(2260f, 380f, wind = 1, movement = WallMovement.DriftThroughCut(28f)),
                        LevelWall(2760f, 350f),
                        LevelWall(3260f, 330f, movement = WallMovement.DriftThroughCut(30f)),
                    ),
                ),
                Plan(
                    "Storm Passage",
                    138f,
                    216f,
                    listOf(
                        LevelWall(320f, 350f, movement = WallMovement.DriftThroughCut(28f)),
                        LevelWall(800f, 380f),
                        LevelWall(1500f, 400f, wind = 1, movement = WallMovement.DriftThroughCut(32f)),
                        LevelWall(1980f, 320f, movement = WallMovement.DriftUntilCut(35f)),
                        LevelWall(2680f, 300f, wind = -1, movement = WallMovement.DriftThroughCut(32f)),
                        LevelWall(3160f, 390f, movement = WallMovement.DriftThroughCut(32f)),
                        LevelWall(3640f, 350f),
                    ),
                ),
                Plan(
                    "Storm Crow",
                    135f,
                    224f,
                    listOf(
                        LevelWall(320f, 350f, movement = WallMovement.DriftThroughCut(22f)),
                        LevelWall(800f, 355f),
                    ),
                    EnrageableBoss.STORM_CROW,
                ),
            ),
            chapter(
                5,
                "Narrows",
                Plan(
                    "Needle's Eye",
                    125f,
                    210f,
                    listOf(
                        LevelWall(320f, 350f),
                        LevelWall(760f, 340f, openingHeight = 190f),
                        LevelWall(1200f, 360f, openingHeight = 170f),
                        LevelWall(1640f, 345f, openingHeight = 150f),
                        LevelWall(2080f, 350f),
                        LevelWall(2520f, 330f, openingHeight = 150f),
                    ),
                ),
                Plan(
                    "Mending Paper",
                    128f,
                    204f,
                    listOf(
                        LevelWall(320f, 350f),
                        LevelWall(800f, 350f, closing = WallClosing(rate = 20f)),
                        LevelWall(1280f, 340f),
                        LevelWall(1760f, 365f, closing = WallClosing()),
                        LevelWall(2240f, 340f, closing = WallClosing(rate = 30f)),
                        LevelWall(2720f, 355f, openingHeight = 160f),
                    ),
                ),
                Plan(
                    "Small Hours",
                    135f,
                    196f,
                    listOf(
                        LevelWall(320f, 350f),
                        LevelWall(1040f, 300f, wind = -1, openingHeight = 170f),
                        LevelWall(1520f, 380f, closing = WallClosing()),
                        LevelWall(2140f, 420f, wind = 1, openingHeight = 160f, windRecovery = 250f),
                        LevelWall(2620f, 330f, closing = WallClosing()),
                        LevelWall(3240f, 290f, wind = -1, closing = WallClosing(), windRecovery = 200f),
                        LevelWall(3720f, 350f, openingHeight = 160f),
                    ),
                ),
                Plan(
                    "Pinhole Tide",
                    145f,
                    184f,
                    listOf(
                        LevelWall(320f, 350f, movement = WallMovement.DriftUntilCut(35f)),
                        LevelWall(740f, 300f, movement = WallMovement.DriftUntilCut(45f), openingHeight = 160f),
                        LevelWall(1160f, 400f, movement = WallMovement.DriftThroughCut(28f)),
                        LevelWall(1580f, 330f, movement = WallMovement.DriftUntilCut(50f), closing = WallClosing()),
                        LevelWall(2000f, 380f, movement = WallMovement.DriftThroughCut(32f), openingHeight = 164f),
                        // The second closing wall comes into view before the first is passed: cut it
                        // the moment it appears and it will be small by the time the moth reaches it.
                        LevelWall(2420f, 320f, movement = WallMovement.DriftThroughCut(30f), closing = WallClosing()),
                        LevelWall(2740f, 360f, closing = WallClosing(rate = 30f)),
                        LevelWall(3260f, 340f, movement = WallMovement.DriftUntilCut(55f), openingHeight = 150f),
                    ),
                ),
                Plan(
                    "Shrike",
                    138f,
                    196f,
                    listOf(
                        LevelWall(320f, 350f, closing = WallClosing()),
                        LevelWall(740f, 330f, openingHeight = 160f),
                        LevelWall(1160f, 370f, movement = WallMovement.DriftUntilCut(40f), closing = WallClosing()),
                    ),
                    EnrageableBoss.SHRIKE,
                ),
            ),
            chapter(
                6,
                "Nightfall",
                Plan(
                    "Moonrise",
                    148f,
                    182f,
                    listOf(
                        LevelWall(320f, 350f, movement = WallMovement.DriftUntilCut(40f)),
                        LevelWall(740f, 300f, closing = WallClosing()),
                        LevelWall(1060f, 390f, movement = WallMovement.DriftThroughCut(28f), closing = WallClosing()),
                        LevelWall(1700f, 330f, wind = -1, openingHeight = 160f, windRecovery = 250f),
                        LevelWall(2120f, 400f, movement = WallMovement.DriftUntilCut(45f), closing = WallClosing()),
                        LevelWall(
                            2760f,
                            300f,
                            wind = 1,
                            movement = WallMovement.DriftThroughCut(30f),
                            openingHeight = 164f,
                            windRecovery = 200f,
                        ),
                        LevelWall(3180f, 360f, closing = WallClosing(rate = 30f)),
                        LevelWall(3600f, 340f, openingHeight = 150f),
                    ),
                ),
                Plan(
                    "Crosscurrent",
                    150f,
                    180f,
                    listOf(
                        LevelWall(320f, 350f),
                        // The first drafts push toward their doorways; the rest push away from them.
                        LevelWall(1000f, 290f, wind = -1, openingHeight = 170f),
                        LevelWall(1560f, 420f, wind = 1, closing = WallClosing(), windRecovery = 250f),
                        LevelWall(2060f, 420f, wind = -1, openingHeight = 164f, windRecovery = 250f),
                        LevelWall(2540f, 290f, wind = 1, closing = WallClosing(), windRecovery = 200f),
                        LevelWall(
                            3000f,
                            360f,
                            wind = -1,
                            movement = WallMovement.DriftThroughCut(28f),
                            closing = WallClosing(rate = 30f),
                            windRecovery = 150f,
                        ),
                        LevelWall(3460f, 300f, wind = 1, openingHeight = 156f, windRecovery = 150f),
                        LevelWall(3880f, 380f, movement = WallMovement.DriftUntilCut(40f), openingHeight = 150f),
                    ),
                ),
                Plan(
                    "Closing Tide",
                    152f,
                    178f,
                    listOf(
                        LevelWall(320f, 350f, movement = WallMovement.DriftUntilCut(35f)),
                        // Three closing walls in a row: each comes into view as the last is passed.
                        LevelWall(640f, 300f, movement = WallMovement.DriftThroughCut(28f), closing = WallClosing()),
                        LevelWall(960f, 380f, closing = WallClosing()),
                        LevelWall(1280f, 330f, closing = WallClosing(rate = 30f)),
                        LevelWall(1800f, 400f, movement = WallMovement.DriftUntilCut(50f), openingHeight = 160f),
                        LevelWall(2220f, 310f, movement = WallMovement.DriftThroughCut(32f), closing = WallClosing(floor = 130f)),
                        LevelWall(2540f, 370f, closing = WallClosing(rate = 30f, floor = 130f)),
                        LevelWall(2960f, 300f, wind = -1, closing = WallClosing(), windRecovery = 200f),
                        LevelWall(3380f, 350f, movement = WallMovement.DriftThroughCut(30f), openingHeight = 150f),
                    ),
                ),
                Plan(
                    "Eye of the Storm",
                    158f,
                    176f,
                    listOf(
                        LevelWall(320f, 350f, movement = WallMovement.DriftUntilCut(40f)),
                        LevelWall(740f, 300f, movement = WallMovement.DriftUntilCut(45f), closing = WallClosing()),
                        LevelWall(1060f, 400f, movement = WallMovement.DriftThroughCut(30f), openingHeight = 160f),
                        // A wide doorway after each hard stretch, to breathe.
                        LevelWall(1480f, 350f, openingHeight = 210f),
                        LevelWall(2100f, 290f, wind = -1, closing = WallClosing(), windRecovery = 200f),
                        LevelWall(2420f, 420f, movement = WallMovement.DriftThroughCut(30f), closing = WallClosing(floor = 130f)),
                        LevelWall(2740f, 330f, closing = WallClosing(rate = 30f)),
                        LevelWall(3160f, 350f, openingHeight = 210f),
                        LevelWall(
                            3780f,
                            430f,
                            wind = 1,
                            movement = WallMovement.DriftThroughCut(28f),
                            openingHeight = 160f,
                            windRecovery = 150f,
                        ),
                        LevelWall(4100f, 300f, movement = WallMovement.DriftUntilCut(55f), closing = WallClosing(rate = 35f)),
                        LevelWall(4600f, 400f, wind = -1, closing = WallClosing(floor = 130f), windRecovery = 150f),
                        LevelWall(5020f, 340f, movement = WallMovement.DriftThroughCut(30f), openingHeight = 150f),
                    ),
                ),
                Plan(
                    "Nightjar",
                    150f,
                    190f,
                    listOf(
                        LevelWall(320f, 350f, closing = WallClosing()),
                        LevelWall(740f, 330f, movement = WallMovement.DriftThroughCut(30f)),
                        LevelWall(1160f, 380f, movement = WallMovement.DriftUntilCut(45f), closing = WallClosing()),
                    ),
                    EnrageableBoss.NIGHTJAR,
                ),
            ),
        )

    public val levels: List<FlightLevel> = chapters.flatMap { it.levels }

    /** Finds a level by its "chapter-number" code, such as "2-5". */
    public fun level(code: String): FlightLevel? = levels.firstOrNull { it.code == code }

    private class Plan(
        val title: String,
        val speed: Float,
        val openingHeight: Float,
        val walls: List<LevelWall>,
        val boss: BossKind? = null,
    )

    private fun chapter(
        number: Int,
        title: String,
        vararg plans: Plan,
    ) = Chapter(
        number,
        title,
        plans.mapIndexed { index, plan ->
            FlightLevel(number, index + 1, plan.title, plan.speed, plan.openingHeight, plan.walls, plan.boss)
        },
    )
}
