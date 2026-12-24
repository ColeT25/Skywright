// Runs the packaged agent CLI the way an agent would, in a scratch directory,
// to check the parts unit tests can't reach: argument and file handling in
// NodeCli.kt, exit codes, and that Node can load the package at all.
// Build it first with `bash ./gradlew -p web agentDistribution`.
import assert from "node:assert/strict";
import { spawnSync } from "node:child_process";
import { copyFileSync, mkdtempSync, readFileSync, rmSync } from "node:fs";
import { tmpdir } from "node:os";
import { join } from "node:path";
import { fileURLToPath } from "node:url";

const cli = fileURLToPath(
  new URL("../build/agent/skywright.js", import.meta.url),
);
const scratch = mkdtempSync(join(tmpdir(), "skywright-agent-"));

function run(...args) {
  const result = spawnSync(process.execPath, [cli, ...args], {
    cwd: scratch,
    encoding: "utf8",
  });
  return { code: result.status, stdout: result.stdout, stderr: result.stderr };
}

function runInSession(sessionName, ...args) {
  const result = spawnSync(
    process.execPath,
    [cli, ...args, "--session", sessionName],
    { cwd: scratch, encoding: "utf8" },
  );
  assert.equal(result.status, 0, result.stderr || result.stdout);
  return {
    state: JSON.parse(result.stdout),
    session: JSON.parse(readFileSync(join(scratch, sessionName), "utf8")),
  };
}

function nextKestrelControl(record) {
  const state = record.state;
  const y = state.moth.y;
  const vy = state.moth.vy;
  const projectedY = y + vy * 0.1 + 0.5 * 850 * 0.1 * 0.1;

  if (state.moth.held) {
    return state.boss?.state === "diving" ? ["release"] : ["wait", "83.3333ms"];
  }
  if (state.boss?.diveLane) return ["press"];
  if (state.boss?.state === "diving") {
    const topSafe = state.boss.y - state.boss.radius - state.moth.radius - 8;
    return y > topSafe || projectedY > topSafe
      ? ["flap"]
      : ["wait", "83.3333ms"];
  }
  return y > 430 && vy > 0 && projectedY > 520
    ? ["flap"]
    : ["wait", "83.3333ms"];
}

try {
  const help = run("help");
  assert.equal(help.code, 0, help.stderr);
  assert.match(help.stdout, /COMMANDS/);

  const started = run("new", "1-1");
  assert.equal(started.code, 0, started.stderr);
  assert.equal(JSON.parse(started.stdout).phase, "playing");

  const flapped = JSON.parse(run("flap").stdout);
  assert.deepEqual(flapped.events, ["flap"]);
  assert.equal(flapped.timeMs, 150);

  const session = JSON.parse(
    readFileSync(join(scratch, "skywright-session.json"), "utf8"),
  );
  assert.deepEqual(session.inputs, [
    [9, 1],
    [9, 0],
  ]);
  assert.deepEqual(JSON.parse(run("state").stdout), flapped);
  assert.deepEqual(JSON.parse(run("summary").stdout), {
    flight: "1-1",
    outcome: "playing",
    timeMs: 150,
    commands: 1,
    seed: 19,
    turnTicks: 9,
    turnMs: 150,
  });

  // Frozen from the packaged CLI at 81e0ccd after clearing the first wall.
  const savedSession = "restored-session.json";
  copyFileSync(
    new URL("./fixtures/agent-session-v1.json", import.meta.url),
    join(scratch, savedSession),
  );
  const restored = runInSession(savedSession, "state");
  assert.equal(restored.state.flight, "1-1 First Flight");
  assert.equal(restored.state.phase, "playing");
  assert.equal(restored.state.score, "1/6 walls");
  assert.equal(restored.state.timeMs, 2750);
  assert.equal(restored.state.moth.y, 398);
  assert.deepEqual(restored.state.events, ["score", "flap"]);

  const continued = runInSession(savedSession, "flap");
  assert.equal(continued.state.phase, "playing");
  assert.equal(continued.state.score, "1/6 walls");
  assert.equal(continued.state.timeMs, 2900);
  assert.equal(continued.state.moth.y, 366.6);
  assert.deepEqual(continued.state.events, ["flap"]);
  assert.deepEqual(continued.session.inputs, [
    ...restored.session.inputs,
    [174, 1],
    [174, 0],
  ]);
  assert.deepEqual(runInSession(savedSession, "state").state, continued.state);

  const separate = run("new", "rush", "--free", "--session", "other.json");
  assert.equal(separate.code, 0, separate.stderr);
  assert.equal(JSON.parse(run("state").stdout).flight, "1-1 First Flight");

  const late = run("new", "endless", "--sunrise", "60", "--seed", "7");
  assert.equal(late.code, 0, late.stderr);
  assert.equal(JSON.parse(late.stdout).sunrise, "60%");
  assert.equal(JSON.parse(late.stdout).sky.scroll, 170);

  const boss = run("new", "endless", "--boss", "raven", "--enraged", "--free");
  assert.equal(boss.code, 0, boss.stderr);
  assert.equal(JSON.parse(boss.stdout).boss.health, "2/5");
  const compact = run("state", "--compact");
  assert.equal(compact.stdout.trimEnd().split("\n").length, 1);
  assert.equal(JSON.parse(compact.stdout).boss.enraged, true);
  assert.equal(JSON.parse(compact.stdout).walls, undefined);
  const crash = JSON.parse(run("wait", "10s").stdout);
  assert.equal(crash.phase, "crashed");
  assert.deepEqual(JSON.parse(run("state").stdout).events, crash.events);
  const result = JSON.parse(run("summary").stdout);
  assert.equal(result.outcome, "crashed");
  assert.equal(result.commands, 1);
  assert.equal(result.turnTicks, 0);
  assert.equal(result.timeMs, crash.timeMs);

  const mistake = run("jump");
  assert.equal(mistake.code, 1);
  assert.equal(mistake.stdout, "");
  assert.match(mistake.stderr, /^error: Unknown command/);

  const sessionName = "kestrel.json";
  let kestrel = runInSession(
    sessionName,
    "new",
    "endless",
    "--boss",
    "kestrel",
    "--enraged",
    "--seed",
    "29",
    "--turn-ms",
    "16.6667",
  );
  assert.equal(kestrel.session.seed, 29);
  assert.equal(kestrel.session.turnTicks, 1);
  assert.match(kestrel.state.mode, /^timed,/);

  let spawned = null;
  for (let i = 0; i < 600 && kestrel.session.tick < 1800; i += 1) {
    assert.equal(
      kestrel.state.phase,
      "playing",
      "The moth must survive until the shot appears.",
    );
    const command = nextKestrelControl(kestrel);
    kestrel = runInSession(sessionName, ...command);
    if (kestrel.state.boss?.shots?.length) {
      spawned = kestrel;
      break;
    }
  }

  assert.ok(
    spawned,
    "The enraged Kestrel must fire within 30 simulated seconds.",
  );
  assert.equal(spawned.state.boss.name, "Kestrel");
  assert.equal(spawned.state.boss.enraged, true);
  const shot = spawned.state.boss.shots[0];
  assert.equal(
    shot.lane,
    undefined,
    "The regression measures the Kestrel's blast.",
  );
  const afterOneTick = runInSession(sessionName, "wait", "0ms");
  assert.equal(afterOneTick.state.phase, "playing");
  assert.equal(afterOneTick.session.tick - spawned.session.tick, 1);
  assert.ok(
    afterOneTick.state.boss?.shots?.length,
    "The shot must remain in flight.",
  );

  // Shot coordinates are game-space positions; wall scrolling is independent.
  const movedShot = afterOneTick.state.boss.shots[0];
  const elapsedSeconds =
    (afterOneTick.session.tick - spawned.session.tick) / 60;
  const dx = movedShot.x - shot.x;
  const dy = movedShot.y - shot.y;
  assert.ok(
    Math.abs(dx - shot.vx * elapsedSeconds) < 0.11,
    "Reported vx must match the CLI's one-tick x displacement.",
  );
  assert.ok(
    Math.abs(dy - shot.vy * elapsedSeconds) < 0.11,
    "Reported vy must match the CLI's one-tick y displacement.",
  );

  console.log("Agent CLI smoke test passed.");
} finally {
  rmSync(scratch, { recursive: true, force: true });
}
