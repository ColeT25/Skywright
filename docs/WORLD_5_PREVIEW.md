# World 5 · Narrows

Defeat Storm Crow to unlock Narrows. To jump into a flight on localhost,
use `?level=5-1` through `?level=5-5` in the browser or `new 5-1` through
`new 5-5` in the packaged CLI.

| Flight            | What to practice                                                                                                            |
| ----------------- | --------------------------------------------------------------------------------------------------------------------------- |
| 5-1 Needle's Eye  | Calm air and steady walls whose doorways step down from 210 to 150.                                                         |
| 5-2 Mending Paper | Doorways that close after the cut, between ordinary walls. Cut late for a taller doorway.                                   |
| 5-3 Small Hours   | Small and closing doorways after drafts, with less calm air to recover in as the flight goes on.                            |
| 5-4 Pinhole Tide  | Drifting bands and moving doorways that close. The second of two close closing walls appears early: wait before cutting it. |
| 5-5 Shrike        | A short review of the chapter, then the Shrike.                                                                             |

An amber band with inward chevrons marks a wall that closes. Once cut, its
doorway shrinks evenly, 25 units of height a second unless the wall sets its
own rate, until it is 140 tall. The CLI reports each closing wall's `closing`
rate and `min` height.

The Shrike starts at six HP and becomes enraged for its last two. Its
hitbox is the tightest of any bird for how far it bobs, so fire as its bob
turns. It dives three times in a row, fires two blasts in a row, and its
volleys leave narrower openings. It raises no drafts. Defeating it unlocks
Nightfall.

Doorway sizes, closing rates and boss tuning are starting values for human
playtesting.
