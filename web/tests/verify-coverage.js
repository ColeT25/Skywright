import { globSync, readFileSync } from "node:fs";
import { resolve, sep } from "node:path";
import { fileURLToPath } from "node:url";

const root = fileURLToPath(new URL("../", import.meta.url));
const reportUrl = new URL(
  "../build/coverage/report/coverage-final.json",
  import.meta.url,
);
const coverage = JSON.parse(readFileSync(reportUrl, "utf8"));

const DEFAULT_LINES = 95;

const exceptions = {
  // c8 marks the authored literals as uncovered even when tests fly every level.
  "core/src/jsMain/kotlin/com/skywright/game/Campaign.kt": {
    reportOnly: "authored layouts",
  },
  "agent/src/jsMain/kotlin/com/skywright/game/agent/NodeCli.kt": {
    suite: "test:agent",
  },
  "site/src/jsMain/kotlin/com/skywright/game/web/BrowserAudio.kt": {
    suite: "test:browser",
  },
  "site/src/jsMain/kotlin/com/skywright/game/web/BrowserGame.kt": {
    suite: "test:browser",
  },
  "site/src/jsMain/kotlin/com/skywright/game/web/BrowserRenderer.kt": {
    suite: "test:browser",
  },
  "site/src/jsMain/kotlin/com/skywright/game/web/FlightTutorial.kt": {
    suite: "test:browser",
  },
};

// Kotlin/JS maps generated setters and the module header to these lines, so they
// read as uncovered however well the code is tested.
const DECLARATION_ONLY = /^\s*(?:(?:private|internal)\s+set|package\s+\S+)\s*$/;

/**
 * Line coverage as c8 reports it, without declaration-only lines: a line is
 * covered when a statement starting on it ran.
 */
function linePercent(file, sourcePath) {
  const source = readFileSync(sourcePath, "utf8").split(/\r?\n/);
  const lines = new Map();
  for (const [id, statement] of Object.entries(file.statementMap)) {
    const line = statement.start.line;
    if (DECLARATION_ONLY.test(source[line - 1] ?? "")) continue;
    lines.set(line, Math.max(lines.get(line) ?? 0, file.s[id]));
  }
  if (lines.size === 0) return null;
  const covered = [...lines.values()].filter((hits) => hits > 0).length;
  return Math.floor((covered / lines.size) * 10000) / 100;
}

const failures = [];
const sources = globSync("*/src/jsMain/kotlin/**/*.kt", { cwd: root })
  .map((path) => path.split(sep).join("/"))
  .sort();
if (sources.length === 0) throw new Error("No production Kotlin files found");

for (const path of Object.keys(exceptions)) {
  if (!sources.includes(path))
    failures.push(`Stale coverage exception: ${path}`);
}

for (const path of sources) {
  const name = path.split("/").pop();
  const { minimum = DEFAULT_LINES, suite, reportOnly } = exceptions[path] ?? {};
  const sourcePath = resolve(root, path);
  const file = coverage[sourcePath];
  const lines = file ? linePercent(file, sourcePath) : null;
  if (lines === null) {
    failures.push(`Coverage report has no lines for ${path}`);
    continue;
  }
  const summary = `${name.padEnd(18)} ${String(lines).padStart(6)}% of lines`;
  if (suite) {
    console.log(`${summary} (integration suite ${suite})`);
    continue;
  }
  if (!Object.values(file.f).some((hits) => hits > 0)) {
    failures.push(`Coverage did not map executed functions back to ${path}`);
    continue;
  }
  if (reportOnly) {
    console.log(`${summary} (reported for ${reportOnly})`);
    continue;
  }
  console.log(`${summary} (gate ${minimum}%)`);
  if (lines < minimum)
    failures.push(`${path}: ${lines}% of lines is below ${minimum}%`);
}
if (failures.length > 0) {
  console.error(`Coverage gate failed:\n  ${failures.join("\n  ")}`);
  process.exit(1);
}
