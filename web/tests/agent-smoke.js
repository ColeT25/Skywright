// Runs the packaged agent CLI the way an agent would, in a scratch directory,
// to check the parts unit tests can't reach: argument and file handling in
// NodeCli.kt, exit codes, and that Node can load the package at all.
// Build it first with `bash ./gradlew -p web agentDistribution`.
import assert from "node:assert/strict";
import { spawnSync } from "node:child_process";
import { mkdtempSync, readFileSync, rmSync } from "node:fs";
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

  console.log("Agent CLI smoke test passed.");
} finally {
  rmSync(scratch, { recursive: true, force: true });
}
