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
  assert.equal(JSON.parse(run("state").stdout).timeMs, 150);

  const separate = run("new", "rush", "--free", "--session", "other.json");
  assert.equal(separate.code, 0, separate.stderr);
  assert.equal(JSON.parse(run("state").stdout).flight, "1-1 First Flight");

  const mistake = run("jump");
  assert.equal(mistake.code, 1);
  assert.equal(mistake.stdout, "");
  assert.match(mistake.stderr, /^error: Unknown command/);

  console.log("Agent CLI smoke test passed.");
} finally {
  rmSync(scratch, { recursive: true, force: true });
}
