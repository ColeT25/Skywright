import { readFileSync } from "node:fs";
import { fileURLToPath } from "node:url";

const reportUrl = new URL(
  "../build/coverage/report/coverage-final.json",
  import.meta.url,
);
const coverage = JSON.parse(readFileSync(reportUrl, "utf8"));

// Every gated file, so a broken source map can't pass the gate by covering nothing.
// NodeCli.kt only wires the CLI to Node; tests/agent-smoke.js covers it instead.
const gated = [
  "core/src/jsMain/kotlin/com/skywright/game/GameCore.kt",
  "core/src/jsMain/kotlin/com/skywright/game/BossFight.kt",
  "core/src/jsMain/kotlin/com/skywright/game/ModeRules.kt",
  "site/src/jsMain/kotlin/com/skywright/game/ScreenLayout.kt",
  "agent/src/jsMain/kotlin/com/skywright/game/agent/AgentRun.kt",
  "agent/src/jsMain/kotlin/com/skywright/game/agent/AgentCli.kt",
  "agent/src/jsMain/kotlin/com/skywright/game/agent/Observation.kt",
];

for (const path of gated) {
  const name = path.split("/").pop();
  const sourceUrl = new URL(`../${path}`, import.meta.url);
  const file = coverage[fileURLToPath(sourceUrl)];
  if (!file || !Object.values(file.f).some((hits) => hits > 0)) {
    throw new Error(`Coverage did not map executed functions back to ${name}`);
  }
}
