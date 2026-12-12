import { expect, test } from "@playwright/test";
import { execFileSync } from "node:child_process";
import { mkdtempSync, readFileSync, rmSync, writeFileSync } from "node:fs";
import { tmpdir } from "node:os";
import { join } from "node:path";
import { fileURLToPath } from "node:url";
import { sunY, trackSun } from "./sun.js";

const cli = fileURLToPath(
  new URL("../build/agent/skywright.js", import.meta.url),
);

function withSession(makeSession) {
  const scratch = mkdtempSync(join(tmpdir(), "skywright-replay-"));
  const path = join(scratch, "session.json");
  const run = (...args) =>
    JSON.parse(
      execFileSync(process.execPath, [cli, ...args, "--session", path], {
        encoding: "utf8",
      }),
    );
  try {
    makeSession(run, path);
    return { body: readFileSync(path, "utf8"), state: run("state") };
  } finally {
    rmSync(scratch, { recursive: true, force: true });
  }
}

async function play(page, body, query = "") {
  await page.route("**/session.json", (route) =>
    route.fulfill({ body, contentType: "application/json" }),
  );
  await page.clock.install({ time: new Date("2026-01-01T00:00:00Z") });
  await page.clock.pauseAt(new Date("2026-01-01T00:01:00Z"));
  await page.goto(`/?replay=session.json${query}`);
  await expect(page.locator("#game")).toHaveAttribute("data-replay", "playing");
}

test("the renderer stops at the CLI state of a seeded, unfinished replay", async ({
  page,
}) => {
  const { body, state } = withSession((run) => {
    run("new", "endless", "--seed", "-42");
    run("flap");
    run("glide", "250ms");
    run("press");
    run("wait", "350ms");
  });
  expect(state.phase).toBe("playing");
  expect(state.moth.held).toBe(true);

  await page.addInitScript((mothX) => {
    const translate = CanvasRenderingContext2D.prototype.translate;
    CanvasRenderingContext2D.prototype.translate = function (x, y) {
      if (x === mothX) window.renderedMothY = y;
      return translate.call(this, x, y);
    };
  }, state.moth.x);
  await play(page, body, "&boss=raven&god&unlock");
  await page.clock.runFor(250);
  await page.keyboard.press("Space");
  await page.mouse.click(330, 300);
  await page.clock.runFor(1800);
  await expect(page.locator("#replay-message")).toHaveText(
    `Flight in progress · ${state.score} walls · 0:01.2`,
  );
  expect(await page.evaluate(() => window.renderedMothY)).toBeCloseTo(
    state.moth.y,
    1,
  );
  await page.clock.runFor(2000);
  expect(await page.evaluate(() => window.renderedMothY)).toBeCloseTo(
    state.moth.y,
    1,
  );
});

test("an advanced Endless replay renders the sunrise and enraged boss from its session", async ({
  page,
}) => {
  const { body, state } = withSession((run) => {
    run(
      "new",
      "endless",
      "--sunrise",
      "60",
      "--boss",
      "raven",
      "--enraged",
      "--free",
    );
    run("wait", "250ms");
  });
  expect(state.sunrise).toBe("60%");
  expect(state.boss.health).toBe("2/5");

  await trackSun(page);
  await page.addInitScript(() => {
    const fillText = CanvasRenderingContext2D.prototype.fillText;
    CanvasRenderingContext2D.prototype.fillText = function (text, ...args) {
      if (this.canvas.id === "sky" && text.startsWith("ENRAGED ")) {
        window.bossTitle = text;
      }
      return fillText.call(this, text, ...args);
    };
  });
  await play(page, body);
  await page.clock.runFor(600);
  await expect(page.locator("#game")).toHaveAttribute(
    "data-replay",
    "complete",
  );
  expect(await sunY(page)).toBeCloseTo(384, 1);
  expect(await page.evaluate(() => window.bossTitle)).toBe(
    "ENRAGED NIGHT RAVEN",
  );
});

test("a winning replay matches the CLI without writing progress or settings", async ({
  page,
}) => {
  test.slow();
  const { body, state } = withSession((run, path) => {
    // The First Flight inputs from the level-unlock test, in simulation ticks.
    const walls = [
      [43, 77, 115, 154, 192],
      [236, 270, 308, 347, 385, 420],
      [460, 494, 533, 571, 610, 649],
      [691, 725, 764, 802, 841, 878],
      [917, 951, 989, 1028, 1066, 1107],
      [1148, 1182, 1220, 1259, 1297],
    ];
    const inputs = walls.flatMap(([hold, ...flaps]) => [
      [hold, 1],
      [hold + 12, 0],
      ...flaps.flatMap((tick) => [
        [tick, 1],
        [tick, 0],
      ]),
    ]);
    writeFileSync(
      path,
      JSON.stringify({
        skywright: 1,
        flight: "1-1",
        seed: 19,
        turnTicks: 0,
        tick: inputs.at(-1)[0],
        inputs,
      }),
    );
    run("wait", "700ms");
  });
  expect(state.phase).toBe("won");
  expect(state.score).toBe("6/6 walls");

  await page.addInitScript(() => {
    const setItem = Storage.prototype.setItem;
    if (localStorage.length === 0) {
      setItem.call(localStorage, "skywright.best", "17");
      setItem.call(localStorage, "skywright.levels-unlocked", "1");
    }
    window.storageWrites = [];
    Storage.prototype.setItem = function (...args) {
      window.storageWrites.push(args);
      return setItem.apply(this, args);
    };
  });
  await trackSun(page);
  await play(page, body);
  await page.clock.runFor(23_000);
  await expect(page.locator("#replay-message")).toContainText(
    `Won · ${state.score}`,
  );
  const sunFrames = await page.evaluate(() => window.sunYs);
  expect(sunFrames[0]).toBe(690);
  expect(sunFrames.at(-1)).toBe(180);
  expect(
    sunFrames.filter((y, i) => y < sunFrames[i - 1]).length,
  ).toBeGreaterThan(100);
  expect(
    Math.max(...sunFrames.slice(1).map((y, i) => sunFrames[i] - y)),
  ).toBeLessThan(3);
  expect(await page.evaluate(() => window.storageWrites)).toEqual([]);
  await page.getByRole("button", { name: "Main menu" }).press("Enter");
  const levels = page.getByRole("button", { name: "Levels", exact: true });
  await expect(levels).toBeEnabled();
  await expect(page.locator("#details")).toHaveText("Endless best 17");
  await levels.press("Enter");
  await expect(page.getByRole("button", { name: /Paper Maze/ })).toBeDisabled();
});

// Alternating presses and releases from a Grey Owl win, in simulation ticks.
const owlInputTicks = [
  9, 81, 90, 135, 144, 173, 182, 236, 245, 274, 283, 333, 342, 354, 363, 438,
  447, 492, 501, 528, 537, 564, 573, 644, 653, 680, 689, 734, 743, 770, 779,
  833, 842, 917, 926, 953, 971, 998, 1007, 1034, 1043, 1091,
];

function owlReplay(tick) {
  return JSON.stringify({
    skywright: 1,
    flight: "1-5",
    seed: 19,
    turnTicks: 9,
    tick,
    inputs: owlInputTicks
      .filter((input) => input <= tick)
      .map((input, i) => [input, i % 2 === 0 ? 1 : 0]),
  });
}

test("Grey Owl's first hit eases and freezes when its replay ends mid-hit", async ({
  page,
}) => {
  await trackSun(page);
  await play(page, owlReplay(465));
  await page.clock.runFor(8_000);

  await expect(page.locator("#replay-message")).toContainText(
    "Flight in progress · 2/2 walls",
  );
  const stopped = await sunY(page);
  expect(stopped).toBeLessThan(480);
  expect(stopped).toBeGreaterThan(390);
  await page.clock.runFor(2_000);
  expect(await sunY(page)).toBe(stopped);
});

test("Grey Owl's sunrise stays continuous through the boss's defeat", async ({
  page,
}) => {
  await trackSun(page);
  await play(page, owlReplay(1098));
  await page.clock.runFor(19_000);
  await expect(page.locator("#replay-message")).toHaveText(
    "Won · 2/2 walls · 0:18.3",
  );

  const sunFrames = await page.evaluate(() => window.sunYs);
  expect(sunFrames[0]).toBe(690);
  expect(sunFrames.at(-1)).toBe(180);
  // The first wall, boss entrance, and each hit share the same continuous arc.
  expect(
    Math.max(...sunFrames.slice(1).map((y, i) => sunFrames[i] - y)),
  ).toBeLessThan(12);
  expect(sunFrames.every((y, i) => i === 0 || y <= sunFrames[i - 1])).toBe(
    true,
  );
});

test("missing and malformed sessions show a recoverable error", async ({
  page,
}) => {
  await page.goto("/?replay=missing-session.json&boss");
  await expect(page.locator("#replay-message")).toContainText("HTTP 404");
  await page.route("**/bad-session.json", (route) =>
    route.fulfill({ body: "{", contentType: "application/json" }),
  );
  await page.goto("/?replay=bad-session.json");
  await expect(page.locator("#replay-message")).toContainText(
    "isn't valid JSON",
  );
  await page.route("**/bad-input.json", (route) =>
    route.fulfill({
      json: {
        skywright: 1,
        flight: "1-1",
        seed: 19,
        turnTicks: 0,
        tick: 10,
        inputs: [
          [0, 1],
          [4, 1],
        ],
      },
    }),
  );
  await page.goto("/?replay=bad-input.json");
  await expect(page.locator("#replay-message")).toContainText(
    "input log is corrupt",
  );
  await page.goto("/?replay=");
  await expect(page.locator("#replay-message")).toContainText(
    "Add a session file path",
  );
  await expect(page.getByRole("button", { name: "Main menu" })).toBeVisible();
});

test("a session cannot fetch from another origin", async ({ page }) => {
  let requests = 0;
  await page.route(
    (url) =>
      url.hostname === "localhost" && url.pathname === "/other-origin.json",
    (route) => {
      requests++;
      return route.abort();
    },
  );
  await page.goto("/?replay=http://localhost:4173/other-origin.json");
  await expect(page.locator("#replay-message")).toContainText(
    "must be on this local server",
  );
  expect(requests).toBe(0);
});

test("the production entry ignores the shortcuts on a non-local hostname", async ({
  page,
  request,
}) => {
  let requestedSession = false;
  await page.route("http://skywright.test/**", async (route) => {
    const { pathname } = new URL(route.request().url());
    if (pathname === "/session.json") requestedSession = true;
    await route.fulfill({ response: await request.get(pathname) });
  });
  await page.goto(
    "http://skywright.test/?replay=session.json&boss=raven&unlock&god",
  );
  await expect(page.locator("#game")).toHaveAttribute("data-phase", "ready");
  await expect(page.locator("#replay-panel")).toBeHidden();
  await page.getByRole("button", { name: "Levels", exact: true }).click();
  await expect(page.getByRole("button", { name: /Paper Maze/ })).toBeDisabled();
  expect(requestedSession).toBe(false);
});
