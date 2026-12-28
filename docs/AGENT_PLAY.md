# Skywright — agent play: status and future improvements

## Where it stands

Agents play through a command-line version of the game (`web/agent`) that runs the same simulation as the browser (`web/core`). The README's "Agent play" section covers how to build and run it, and `node web/build/agent/skywright.js help` is the agent's manual.

- **One command per move.** `flap`, `glide <time>`, `wait <time>`, `press` and `release` each play one move and print what is on screen as JSON. Only what the renderer shows is reported; nothing is worked out for the agent, such as time until a wall arrives.
- **Timed by default.** Every command lets 150 ms of game time pass before its input lands, so the world keeps moving while the agent decides. `--turn-ms` changes the cost and `--free` stops time between commands.
- **Reproducible.** A session file stores the setup and the presses and releases with their simulation ticks. Every command replays them, so any run can be rebuilt exactly.

## What the first test rounds showed

Claude played 1-1 and 1-5 (Grey Owl) in timed mode and won both on the first try: about 45 and 50 commands, 22 and 17 seconds of game time.

- The turn cost does what it is meant to. Each move has to be planned against where the moth will be 150 ms later, and dodging a dive took real planning.
- The state output was enough to play from, and predictions from it matched the simulation exactly.
- **The test was not blind.** The player had written the code and knew the physics constants, so it overstates how easy the game is for an agent that only has `help`.
- About two thirds of the commands were the same flap-and-wait cycle that holds the moth level. Long flights, especially Endless, would be mostly this.
- Two problems found in play are fixed: `help` now explains that a burst is judged when it arrives, not when it is fired, and a boss defeated mid-charge no longer keeps showing its charge.

## Decisions so far

- **Chaining commands is allowed.** An agent may send several commands in one shell call, or script its own play loop. Each command still pays the turn cost.
- **No reaction-time modes beyond the turn cost.** Perception delay, input noise, real-time play and turn budgets were considered and dropped in favor of the fixed cost per command.
- **No precomputed hints.** The state reports what is drawn on screen, not values worked out from it.

## Available in the CLI

### Harder starts

- **Endless from a later point.** `new endless --sunrise 60` starts at 60% of the way to dawn. The first walls use the seeded Endless generator at that difficulty, with faster scroll, narrower openings, and chances for drifting bands and drafts. The next regular boss is scheduled from the chosen start.
- **Straight into a boss.** `new endless --boss raven` immediately brings in the Night Raven. Choose `owl`, `kestrel`, `raven`, `crow`, `shrike`, or `nightjar`, and add `--enraged` to start Kestrel, Night Raven, Storm Crow, Shrike or Nightjar in their enraged fight. An enraged Nightjar starts after its retreats and sweeps. `retry` uses the recorded settings.

### Stormfront

Flights `4-1` through `4-5` cover the fourth chapter. A live opening reports
`openingVy` in pixels per second, with negative values rising and positive
values falling. In Storm Crow's fight, the `retreat warning` precedes
`retreating`, `gauntlet`, and `recovering`. Cut and fly through the walls
during the gauntlet. Storm Crow re-enters enraged after recovery.

### Narrows

Flights `5-1` through `5-5` cover the fifth chapter, with smaller openings and
openings that close. Some drafts end closer to their wall than in earlier
chapters, leaving less calm air to recover in. `5-5` ends with the Shrike.

### Nightfall

Flights `6-1` through `6-5` cover the last chapter. `6-5` ends with the
Nightjar, which retreats twice: after a cry at 7 HP and after its roar at
4 HP. Between its second gauntlet and its enraged phase, the boss state reads
`sweep warning` and then `sweeping` five times. `sweep` gives the band its
wake will fill and how far the warning has run; be outside the band when
`progress` reaches 100%.

### Closing openings

A wall that closes reports `closing` with a `rate` in pixels of height per
second and a `min` height. Before the cut, it shows how the opening will
close. After the cut, the opening shrinks evenly around its center at that
rate until it is `min` tall, and `rate` reads 0 once it stops. Cutting later
leaves a taller opening, but less time to try again after a miss.

### Results that can be compared

`summary` reports the flight, current outcome (`playing`, `crashed`, or `won`), elapsed game time in milliseconds, successful move command count, seed, and turn cost. The turn cost in ticks is exact, and the millisecond value is rounded to a tenth. Each move still pays the configured cost. `state` and `summary` spend no game time and leave the session unchanged. A later sunrise advances the dawn clock, while summary time and command count start at zero. Older session files have no command count, so the summary shows `null` until a new flight or retry.

### Smaller output and event history

`state` repeats the previous move's events, including a terminal `hit` or `win`. Add `--compact` to any JSON-producing command for one-line JSON. Compact state omits empty events, walls, drafts and boss shots, as well as an absent boss.

## Future improvements

### Watching agent runs live

The browser replay viewer, which played back session files, was removed: it made the session file a format two programs had to agree on. A better way to watch an agent would be a long-running agent process that keeps the flight in memory and lets the browser follow it live. That would also replace the session file the CLI uses to carry a flight between commands.

### A blind agent test

Give a fresh agent only the CLI path and "play 1-1", with nothing from the codebase, and record how many attempts each level takes. This is the real measure of difficulty and of whether `help` is enough on its own. Repeating it after changes would show whether they help.

### Optional ASCII view

Evaluate a separate screen view for agents that reason better from a picture.

## Engineering follow-ups

- **Local coverage on Windows reads about 4 points lower than CI.** It is not the Node version: running under CI's 24.22.3 locally gives the same numbers as 24.14, so the gap comes from the operating system.
- **CI rebuilds every module on every run.** A Gradle build cache in CI would let the module split skip unchanged modules there too, and would make runs less exposed to Maven Central rate limits (one run failed on an HTTP 429).
- **A root `clean` fails on Windows** because a running daemon keeps files in `web/build` open. Cleaning each module works.
