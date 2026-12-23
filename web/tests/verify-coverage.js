import { readFileSync } from "node:fs";
import { fileURLToPath } from "node:url";

const reportUrl = new URL(
  "../build/coverage/report/coverage-final.json",
  import.meta.url,
);
const coverage = JSON.parse(readFileSync(reportUrl, "utf8"));

const DEFAULT_LINES = 95;

// Every gated file with the share of its lines tests must reach. Listing each one
// also stops a broken source map from passing the gate by covering nothing.
// NodeCli.kt only wires the CLI to Node; tests/agent-smoke.js covers it instead.
const gated = {
  "core/src/jsMain/kotlin/com/skywright/game/GameCore.kt": DEFAULT_LINES,
  "core/src/jsMain/kotlin/com/skywright/game/BossFight.kt": DEFAULT_LINES,
  "core/src/jsMain/kotlin/com/skywright/game/ModeRules.kt": DEFAULT_LINES,
  "core/src/jsMain/kotlin/com/skywright/game/WallPlan.kt": DEFAULT_LINES,
  // World is mostly properties with internal setters. Kotlin/JS generates a setter
  // function for each, the core writes the fields directly, and the source map
  // charges those never-called setters to the declaration lines. Its floor sits
  // just under what CI measures (91.25%), so losing coverage of its logic still fails.
  "core/src/jsMain/kotlin/com/skywright/game/World.kt": 90,
  "site/src/jsMain/kotlin/com/skywright/game/ScreenLayout.kt": DEFAULT_LINES,
  "site/src/jsMain/kotlin/com/skywright/game/web/Sunrise.kt": DEFAULT_LINES,
  "agent/src/jsMain/kotlin/com/skywright/game/agent/AgentRun.kt": DEFAULT_LINES,
  "agent/src/jsMain/kotlin/com/skywright/game/agent/AgentCli.kt": DEFAULT_LINES,
  "agent/src/jsMain/kotlin/com/skywright/game/agent/Observation.kt":
    DEFAULT_LINES,
};

/** Line coverage as c8 reports it: a line is covered when a statement starting on it ran. */
function linePercent(file) {
  const lines = new Map();
  for (const [id, statement] of Object.entries(file.statementMap)) {
    const line = statement.start.line;
    lines.set(line, Math.max(lines.get(line) ?? 0, file.s[id]));
  }
  if (lines.size === 0) return 100;
  const covered = [...lines.values()].filter((hits) => hits > 0).length;
  return Math.floor((covered / lines.size) * 10000) / 100;
}

const failures = [];
for (const [path, minimum] of Object.entries(gated)) {
  const name = path.split("/").pop();
  const sourceUrl = new URL(`../${path}`, import.meta.url);
  const file = coverage[fileURLToPath(sourceUrl)];
  if (!file || !Object.values(file.f).some((hits) => hits > 0)) {
    throw new Error(`Coverage did not map executed functions back to ${name}`);
  }
  const lines = linePercent(file);
  console.log(
    `${name.padEnd(18)} ${String(lines).padStart(6)}% of lines (gate ${minimum}%)`,
  );
  if (lines < minimum)
    failures.push(`${name}: ${lines}% of lines is below ${minimum}%`);
}
if (failures.length > 0) {
  console.error(`Coverage gate failed:\n  ${failures.join("\n  ")}`);
  process.exit(1);
}
