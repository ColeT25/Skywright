# Skywright

Skywright is a browser arcade game about a moth flying through sealed paper walls. Tap, click, or press Space to flap. Hold to glide and aim, then release an air burst through a glowing band.

## Run locally

From the repository root, use Java 21, Node.js 24 with npm, and Python 3.

```sh
bash ./gradlew -p web jsNodeTest jsBrowserDistribution
python3 -m http.server 8000 --bind 127.0.0.1 --directory web/build/site
```

Open `http://localhost:8000/`. Press Escape or use the pause button to pause. The browser saves your best score and settings. On HTTPS or localhost, the game can be played offline after the service worker caches it.

### Local development

For quick iteration, run the development server. It rebuilds and reloads the page whenever a Kotlin or resource file changes:

```sh
bash ./gradlew -p web jsBrowserDevelopmentRun --continuous
```

Then open `http://localhost:8080/`. To check the production build without Python, run `npm --prefix web run serve` after `jsBrowserDistribution` and open `http://127.0.0.1:4173/`. To play on a phone on the same network, run `node web/tests/serve.js 4173 0.0.0.0` and open `http://<your computer's IP>:4173/`.

On `localhost` and `127.0.0.1` only, these URL shortcuts speed up play-testing:

- `?unlock` unlocks every level for this visit.
- `?level=2-5` starts chapter 2, level 5 directly.
- `?boss` starts Endless with the next boss already flying in. `?boss=kestrel`, `?boss=raven`, `?boss=crow`, `?boss=shrike`, or `?boss=nightjar` picks the bird.
- `?rush` starts a boss rush.
- `?god` makes the moth unable to crash, so you can watch a boss's full pattern. It combines with the others, as in `?god&boss=raven`.
- `?enraged` starts the `?boss` bird already enraged, as in `?boss=raven&enraged`.

Try Stormfront at `http://localhost:8000/?level=4-1` or with
`node web/build/agent/skywright.js new 4-1`. Follow the cyan chevron on a cut
edge to see which way the opening is moving. For the chapter layout and
Storm Crow's retreat, see [World 4](docs/WORLD_4_PREVIEW.md).

Try Narrows at `http://localhost:8000/?level=5-1`. An amber band marks a wall
whose doorway closes after the cut. For the chapter layout and the Shrike,
see [World 5](docs/WORLD_5_PREVIEW.md).

Try Nightfall at `http://localhost:8000/?level=6-1`, or go straight to the
final fight with `?level=6-5`. For the chapter layout and the Nightjar's three
phases, see [World 6](docs/WORLD_6_PREVIEW.md).

On Windows, the build skips storing the npm lock file because Kotlin writes Windows path separators into it; CI builds on Linux.

## Agent play

An AI agent, or anyone at a terminal, can play through a command-line version that runs the same simulation as the browser. Build it once:

```sh
bash ./gradlew -p web agentDistribution
node web/build/agent/skywright.js help
```

Each command plays one move, prints what is on screen as JSON, and saves the flight to `skywright-session.json` in the current directory:

```sh
node web/build/agent/skywright.js new 1-1
node web/build/agent/skywright.js glide 300ms
node web/build/agent/skywright.js flap
node web/build/agent/skywright.js wait 0.2s
```

By default every command first lets 150 ms of game time pass before its input lands, so the world keeps moving while the agent decides, much like a player's reaction time. `new 1-1 --turn-ms 250` changes that cost, and `new 1-1 --free` stops time between commands. Flights can be a level code, `endless` (with `--seed N`), or `rush`. `help` explains the rules, the commands, and every field of the state.

The session file records the flight, seed, final tick, and the presses and releases with their simulation ticks. Pass `--session <file>` to every command in a run to record it under a different name.

## How to play

Choose **Tutorial** from the start menu or the loss screen to practice flapping, gliding, and clearing a wall.

- **Levels** has six chapters of five levels: Dusk, Windward, Drift, Stormfront, Narrows, and Nightfall. Windward leans on drafts, Drift adds moving target bands, Stormfront adds openings that keep drifting after a cut, Narrows adds smaller doorways and doorways that close after a cut, and Nightfall asks for all of it at once. Clear a level to unlock the next one. Retrying keeps the same layout.
- Each chapter ends with a **boss bird**. Glide and release to hit it with an air burst whenever it isn't diving.
  - Before a dive, a red lane flashes at the moth's height; fly out of that lane.
  - Before an air blast, a glowing ball gathers at the bird's beak. The blast flies from the beak toward where the moth is when it fires. Hitting a calm bird while it charges cancels the attack.
  - Before a volley, faint lanes show a wall of blasts with one opening, marked by a cyan ring. Fly to the opening. If a draft is pushing you, the opening is always in the direction it pushes.
  - The large **Grey Owl** is slow and easy to hit, but its dive lane is wide. The small **Kestrel** is fast and dives twice. The **Night Raven** dives, fires volleys and blasts, and stirs up drafts.
  - The Night Raven is large but dives even faster than the Kestrel, has a tighter hitbox, and chains its attacks without hovering in between.
  - At low health (the Kestrel's last hit, the Raven's and Shrike's last two, the Nightjar's last four), a bird becomes **enraged**. It pauses and roars, the sky turns red and pulses with a heartbeat, the world scrolls faster, and the roar blows away any drafts; an enraged bird raises no new ones. From then on everything the bird does runs 30% faster, though every warning still lasts at least 0.6 seconds, and it fires each blast or volley twice. Hits no longer cancel its charges; a hard ring around the charging ball shows this.
  - At four HP, **Storm Crow** roars and retreats. Clear three walls while it is offscreen. After a short recovery, it returns enraged.
  - The small **Shrike** has the tightest hitbox for how far it bobs, so fire as its bob turns. It dives three times in a row, and its volleys leave narrower openings.
  - The **Nightjar** is the last and biggest bird, with ten HP over three phases; its health pips are grouped by phase. It hunts with drafts, then at seven HP cries and retreats while you clear a gauntlet. It returns under a moonless, rainy sky, diving three times and firing blasts in pairs, with no drafts. At four HP it roars and retreats again. On its way back it tears across the sky five times from the right: before each pass, a hatched red band shows where its wake will fall, so get clear of it. Then it fights enraged for its last four hits. Lightning never flashes while a warning is showing.
- **Boss rush** appears on the main menu after you defeat the Nightjar. Fight all six birds in a row on one life. Players who already unlocked Rush keep access. Six-bird times have their own record.
- **Endless** continues through procedural walls until you crash. Difficulty increases for the first five minutes of active play, then stays at the sunrise pace. Each wall you clear counts toward your Endless best. Drifting bands start appearing after the first minute. Every two to three minutes of flight, a boss arrives; defeating it adds 5 to your score. The dawn clock pauses during boss fights.
- A quick tap flaps upward without firing. Gravity pulls you back down.
- Keep a finger down for about a fifth of a second to unfold the moth's wings and glide. The glide slopes downward and gradually speeds up the passing walls. Releasing eases the walls back to the current pace. A dashed line shows where a burst would go and turns cyan when aligned with a glowing band.
- Release a glide to fire at the moth's height **at release**. The burst targets the nearest visible closed wall. A miss flashes red; a hit cuts a doorway **centered on that wall's target marker**. Only one burst can be in flight, and the gust takes 0.9 seconds to recharge.
- Releasing when no closed wall is visible or the gust is recharging simply ends the glide. The charge bar shows when another burst is ready.
- Fly through doorways to score. In Endless, newly generated walls get narrower openings and move faster as dawn approaches.
- Some walls close after the cut. Their band glows amber with inward chevrons, and once cut, the doorway shrinks evenly until it reaches a set size. Cutting later leaves a taller doorway, but less time to try again after a miss.
- Marked updrafts and downdrafts push the moth in the direction of their arrows. Crosswinds places them at fixed points. In Endless, wind can spawn after the first 25 seconds and becomes more common toward sunrise.
- On tall phones, the sky and foreground extend to the edges while the moth, walls, and controls keep their familiar scale. The HUD moves into the extra top space while avoiding display cutouts.
- A collision ends the current run. Tap the pause icon in the top-right corner to pause. Level unlocks, the Endless best score, and settings stay on the device.

## Quality checks

GitHub Actions runs the checks on pull requests and pushes to `main`. To run the same checks locally:

```sh
npm --prefix web ci
npm --prefix web run format:check
npm --prefix web run lint
bash ./gradlew -p web --warning-mode fail spotlessCheck jsBrowserDistribution agentDistribution
npm --prefix web run test:coverage
npm --prefix web run test:agent
npm --prefix web exec -- playwright install chromium
npm --prefix web run test:browser
```

Use `bash ./gradlew -p web spotlessApply` to format Kotlin and `npm --prefix web run format` to format the handwritten web files. Kotlin compilation enables progressive mode and treats warnings as errors.

`spotlessCheck` also runs `checkCoreDependencies`. Production `core` code receives time and seeded randomness from the simulation and keeps platform APIs in the browser and CLI adapters. Only the orchestrator's own source file can reference `GameCore` inside production `core`. The `core` compiler uses strict explicit API mode, so public declarations must spell out their visibility and types where Kotlin requires them.

The coverage report discovers Kotlin files under each web module’s `src/jsMain/kotlin` directory. New production files automatically get a 95% Node line-coverage floor. The verifier checks that every discovered file appears in the report and that gated files have executed code mapped back to their Kotlin source. The HTML report is at `web/build/coverage/report/index.html`. Coverage runs disable incremental Kotlin/JS linking so the source maps include unchanged sources.

`web/tests/verify-coverage.js` records the exceptions. It ignores lines holding only a `private set`, an `internal set` or the `package` declaration, because Kotlin/JS source maps count those as uncovered however well the code is tested. `Campaign.kt` still requires mapped execution, and its authored layout literals are reported without a percentage floor. Browser adapters and the Node entry point are exercised by their browser and packaged CLI integration tests. The aggregate report shows Node coverage across all discovered files, including the integration-tested files.

On Windows, the same Node tests can pass while the coverage report shows several files below their floors. Use `./gradlew.bat -p web jsNodeTest` to check test results in PowerShell. If a local coverage gate fails, verify the result in Linux CI or run `npm --prefix web run test:coverage` from a Linux checkout, including one inside WSL with Linux Java and Node.

Browser tests cover keyboard and touch controls, clearing a wall and restarting, canceling a held shot by pausing, saving the sound setting, and reloading offline.

### Testing the game core

- **Unit tests** cover exact boundaries and known bugs. Keep a focused regression test for a specific failure. [World unit tests](web/core/src/jsTest/kotlin/com/skywright/game/world/WorldTest.kt)
- **Property tests** check invariants and expected postconditions of a public contract. Generate inputs and action sequences that meet the preconditions and exercise meaningfully different cases. Check invariants after each action when intermediate state matters. [World property tests](web/core/src/jsTest/kotlin/com/skywright/game/world/WorldPropertyTest.kt)
- **Golden flights** are end-to-end tests of the simulation. They run seeded flights with scripted inputs and compare gameplay checkpoints to catch unintended behavior changes. Extend the flights as gameplay is added, and update the affected expectations when gameplay changes intentionally. [GoldenFlightTest](web/core/src/jsTest/kotlin/com/skywright/game/GoldenFlightTest.kt)

### Mode strategies

Strategy functions take the flight facts they need and return a value, a decision, or replacement rules with the next mode state. For example, Campaign computes progress from the score and boss damage, and Endless returns the next dawn clock or requests a boss spawn. `GameCore` calls the strategy at the appropriate point in the tick, stores the returned rules, and applies decisions through `World`. [ModeRules](web/core/src/jsMain/kotlin/com/skywright/game/ModeRules.kt)

The core owns the seeded random stream. Wall plans describe the odds for optional draws and turn the sampled choices into a layout. Preserve the draw order when changing how the core interprets those plans. Property tests exercise rule inputs, decisions, and next state directly. Golden flights cover the order in which the core applies the results. [Rule property tests](web/core/src/jsTest/kotlin/com/skywright/game/rules)

## Deploy

Configure Cloudflare Git builds from the repository root with `bash web/build-cloudflare.sh`. It verifies the pinned Eclipse Temurin JDK archive and builds to `web/build/site`. For a Worker, point Wrangler's `--assets` flag at that directory. For Pages, use it as the build output directory. [Cloudflare Workers static assets](https://developers.cloudflare.com/workers/static-assets/) · [Cloudflare Pages Git integration](https://developers.cloudflare.com/pages/get-started/git-integration/)

## Project structure

The Gradle build in `web/` has three modules, each with its Kotlin code in `src/jsMain/kotlin/` and tests in `src/jsTest/kotlin/`:

- `web/core/` contains the game simulation: walls, physics, bosses, and the campaign. It uses no browser or Node APIs.
- `web/site/` contains the browser game: layout, renderer, audio, input, and the tutorial. `site/src/jsMain/resources/` holds the static page, icons, and offline service worker.
- `web/agent/` contains the command-line version for agents.
- `web/tests/` contains the Playwright browser tests, the agent CLI smoke test, and the coverage check.

## Archived Android releases

The current project builds for browsers. The last Android APK is [Skywright v1.4](https://github.com/ColeT25/Skywright/releases/tag/v1.4). Earlier APKs are in the [release archive](https://github.com/ColeT25/Skywright/releases).
