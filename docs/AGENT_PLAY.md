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

## Future improvements

Roughly in priority order.

### 1. Watch runs in the browser

A localhost-only `?replay=` shortcut, alongside `?boss` and `?god`, that plays a session file's inputs through the real renderer. Sessions already store tick-stamped inputs, which is the replay format, so this is mostly input playback in `BrowserGame`. It makes reviewing an agent's run far easier than reading its JSON.

### 2. A blind agent test

Give a fresh agent only the CLI path and "play 1-1", with nothing from the codebase, and record how many attempts each level takes. This is the real measure of difficulty and of whether `help` is enough on its own. Repeating it after changes would show whether they help.

### 3. Harder starts

To make play less routine and more interesting, let an agent start where the game is already hard instead of grinding through the easy opening:

- **Endless from a later point:** `new endless --sunrise 60` would start at 60% of the way to dawn, with narrower openings, faster walls, drifting bands and drafts from the first wall. `GameCore` would need a way to start its clock part-way through.
- **Straight into a boss:** `new endless --boss raven` (optionally `--enraged`), matching the browser's `?boss=raven&enraged` shortcuts.

These make each command matter more without making the game easier. The alternative, a "hold altitude" helper command, would cut the routine moves but take over the hardest skill in the game, so it is not planned.

### 4. Results that can be compared

A `summary` command, or fields in the state when a flight ends: the result, game time, number of commands, and the turn cost and seed used. That makes runs comparable across agents, settings and changes to the game, and it could feed a results table for the blind test.

### 5. Smaller conveniences

- **Keep the last command's events in the session**, so `state` can show them again. Today a missed `win` or `hit` survives only as the phase.
- **A shorter output mode**, such as leaving out unchanged or empty fields, to cut tokens on long flights.
- **An optional ASCII view of the screen**, for agents that reason better from a picture.

## Engineering follow-ups

- **`AgentRun.kt` coverage is only just over the gate**, at 95.5% in CI. Its unhit lines are generated code for its `core` property, which every test runs. If it dips under 95%, the same kind of restructuring that fixed the help text should work.
- **Local coverage on Windows reads about 3 points lower than CI.** The likely cause is the Node version: the machine has 24.14, CI pins 24.22.3. Running coverage under 24.22.3 locally would confirm it.
- **CI rebuilds every module on every run.** A Gradle build cache in CI would let the module split skip unchanged modules there too, and would make runs less exposed to Maven Central rate limits (one run failed on an HTTP 429).
- **A root `clean` fails on Windows** because a running daemon keeps files in `web/build` open. Cleaning each module works.
