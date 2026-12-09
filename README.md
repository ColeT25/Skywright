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
- `?boss` starts Endless with the next boss already flying in. `?boss=kestrel` or `?boss=raven` picks the bird.
- `?rush` starts a boss rush.
- `?god` makes the moth unable to crash, so you can watch a boss's full pattern. It combines with the others, as in `?god&boss=raven`.
- `?enraged` starts the `?boss` bird already enraged, as in `?boss=raven&enraged`.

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

### Watch an agent run

After recording a run with the commands above, build the site and copy the session into the local build directory. Copy it after building because rebuilding can replace that directory.

```sh
bash ./gradlew -p web jsBrowserDistribution
cp skywright-session.json web/build/site/skywright-session.json
python3 -m http.server 8000 --bind 127.0.0.1 --directory web/build/site
```

Open `http://127.0.0.1:8000/?replay=skywright-session.json`. The viewer accepts a session path served from the same origin on `localhost` or `127.0.0.1`. It plays the inputs at their recorded times and stops at the final recorded tick, even for an unfinished flight. Choose **Watch again** to replay the session or **Main menu** to return to the game. Watching a replay leaves saves, unlocks, and best scores untouched.

## How to play

Choose **Tutorial** from the start menu or the loss screen to practice flapping, gliding, and clearing a wall.

- **Levels** has three chapters of five levels: Dusk, Windward, and Drift. Chapter 2 leans on wind, and Chapter 3 adds target bands that drift up and down, so time the release. Clear a level to unlock the next one. Retrying keeps the same layout.
- Each chapter ends with a **boss bird**. Glide and release to hit it with an air burst whenever it isn't diving.
  - Before a dive, a red lane flashes at the moth's height; fly out of that lane.
  - Before an air blast, a glowing ball gathers at the bird's beak. The blast flies from the beak toward where the moth is when it fires. Hitting a calm bird while it charges cancels the attack.
  - Before a volley, faint lanes show a wall of blasts with one opening, marked by a cyan ring. Fly to the opening. If a draft is pushing you, the opening is always in the direction it pushes.
  - The large **Grey Owl** is slow and easy to hit, but its dive lane is wide. The small **Kestrel** is fast and dives twice. The **Night Raven** dives, fires volleys and blasts, and stirs up drafts.
  - The Night Raven is large but dives even faster than the Kestrel, has a tighter hitbox, and chains its attacks without hovering in between.
  - At low health (the Kestrel's last hit, the Raven's last two), a bird becomes **enraged**. It pauses and roars, the sky turns red and pulses with a heartbeat, the world scrolls faster, and the roar blows away any drafts; an enraged bird raises no new ones. From then on everything the bird does runs 30% faster, though every warning still lasts at least 0.6 seconds, and it fires each blast or volley twice. Hits no longer cancel its charges; a hard ring around the charging ball shows this.
- **Boss rush** appears on the main menu after you defeat the Night Raven. Fight all three birds in a row on one life; your fastest time is saved.
- **Endless** continues through procedural walls until you crash. Difficulty increases for the first five minutes of active play, then stays at the sunrise pace. Each wall you clear counts toward your Endless best. Drifting bands start appearing after the first minute. Every two to three minutes of flight, a boss arrives; defeating it adds 5 to your score. The dawn clock pauses during boss fights.
- A quick tap flaps upward without firing. Gravity pulls you back down.
- Keep a finger down for about a fifth of a second to unfold the moth's wings and glide. The glide slopes downward and gradually speeds up the passing walls. Releasing eases the walls back to the current pace. A dashed line shows where a burst would go and turns cyan when aligned with a glowing band.
- Release a glide to fire at the moth's height **at release**. The burst targets the nearest visible closed wall. A miss flashes red; a hit cuts a fixed doorway **centered on that wall's target marker**. Only one burst can be in flight, and the gust takes 0.9 seconds to recharge.
- Releasing when no closed wall is visible or the gust is recharging simply ends the glide. The charge bar shows when another burst is ready.
- Fly through doorways to score. In Endless, newly generated walls get narrower openings and move faster as dawn approaches.
- Marked updrafts and downdrafts push the moth in the direction of their arrows. Crosswinds places them at fixed points. In Endless, wind can spawn after the first 25 seconds and becomes more common toward sunrise.
- On tall phones, the sky and foreground extend to the edges while the moth, walls, and controls keep their familiar scale. The HUD moves into the extra top space while avoiding display cutouts.
- A collision ends the current run. Tap the pause icon in the top-right corner to pause. Level unlocks, the Endless best score, and settings stay on the device.

## Quality checks

GitHub Actions runs the checks on pull requests and pushes to `main`. To run the same checks locally:

```sh
npm --prefix web ci
npm --prefix web run format:check
bash ./gradlew -p web --warning-mode fail spotlessCheck jsBrowserDistribution agentDistribution
npm --prefix web run test:coverage
npm --prefix web run test:agent
npm --prefix web exec -- playwright install chromium
npm --prefix web run test:browser
```

Use `bash ./gradlew -p web spotlessApply` to format Kotlin and `npm --prefix web run format` to format the handwritten web files. Kotlin compilation enables progressive mode and treats warnings as errors.

The Node tests must cover at least 95% of lines in each of `GameCore.kt`, `BossFight.kt`, `ScreenLayout.kt`, and the agent CLI's `AgentRun.kt`, `AgentCli.kt`, and `Observation.kt`. Coverage runs disable incremental Kotlin/JS linking so the source maps include unchanged Kotlin files. The check verifies that execution maps back to each of those files and writes the report to `web/build/coverage/report/index.html`. `NodeCli.kt`, which only connects the CLI to Node's arguments and files, is checked instead by `test:agent`, which runs the packaged CLI the way an agent would. On Windows, local line coverage can read a few points lower than CI for the same code, so CI's result is the one that counts.

Browser tests cover keyboard and touch controls, clearing a wall and restarting, canceling a held shot by pausing, saving the sound setting, and reloading offline.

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
