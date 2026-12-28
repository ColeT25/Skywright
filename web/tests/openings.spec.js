import { expect, test } from "@playwright/test";
import { execFileSync } from "node:child_process";
import { mkdtempSync, rmSync } from "node:fs";
import { tmpdir } from "node:os";
import { join } from "node:path";
import { fileURLToPath } from "node:url";

const cli = fileURLToPath(
  new URL("../build/agent/skywright.js", import.meta.url),
);

async function syncFlightFrames(page) {
  await page.addInitScript(() => {
    let frame;
    let timestamp = 0;
    window.requestAnimationFrame = (callback) => {
      frame = callback;
      return 1;
    };
    window.stepFlight = (frames) => {
      for (let i = 0; i < frames; i++) {
        window.cutEdges = [];
        // The small offset ensures floating-point rounding cannot skip a tick.
        timestamp += 1000 / 60 + 0.00001;
        frame(timestamp);
      }
    };

    window.flightLabels = new Set();
    const fillText = CanvasRenderingContext2D.prototype.fillText;
    CanvasRenderingContext2D.prototype.fillText = function (label, ...args) {
      if (this.canvas.id === "sky") window.flightLabels.add(label);
      return fillText.call(this, label, ...args);
    };

    const arc = CanvasRenderingContext2D.prototype.arc;
    CanvasRenderingContext2D.prototype.arc = function (x, y, radius, ...args) {
      if (this.canvas.id === "sky" && radius === 3) {
        window.cutEdges.push({ x, y });
      }
      return arc.call(this, x, y, radius, ...args);
    };
  });
}

for (const [flight, keepsMoving] of [
  ["3-2", false],
  ["4-1", true],
]) {
  test(`the browser and packaged CLI agree on opening edges in ${flight}`, async ({
    page,
  }) => {
    const scratch = mkdtempSync(join(tmpdir(), "skywright-openings-"));
    const run = (...args) =>
      JSON.parse(
        execFileSync(process.execPath, [cli, ...args], {
          cwd: scratch,
          encoding: "utf8",
        }),
      );
    const step = (frames) =>
      page.evaluate((count) => window.stepFlight(count), frames);
    const expectRenderedOpening = async (wall) => {
      const centerX = wall.x + wall.width / 2;
      const edges = await page.evaluate(
        (x) =>
          window.cutEdges
            .filter((edge) => Math.abs(edge.x - x) < 0.1)
            .map((edge) => edge.y),
        centerX,
      );
      expect(edges).toHaveLength(2);
      expect(Math.abs(edges[0] - wall.opening.top)).toBeLessThan(0.1);
      expect(Math.abs(edges[1] - wall.opening.bottom)).toBeLessThan(0.1);
    };
    try {
      run("new", flight, "--free");
      await syncFlightFrames(page);
      await page.goto(`/?level=${flight}`);
      await expect(page.locator("#game")).toHaveAttribute(
        "data-phase",
        "playing",
      );
      await step(1); // The first animation frame sets the browser clock.

      await page.keyboard.down("Space");
      await step(12);
      await page.keyboard.up("Space");
      run("glide", "200ms");

      await step(12);
      let state = run("wait", "200ms");
      expect(state.walls[0].band).toBeDefined();
      for (let tick = 0; tick < 12 && !state.walls[0].opening; tick++) {
        await step(1);
        state = run("wait", "16.6667ms");
      }
      expect(state.events).toContain("open");
      const atCut = state.walls[0];
      await expectRenderedOpening(atCut);
      if (keepsMoving) expect(state.drafts).toEqual([]);

      await step(20);
      const later = run("wait", "333.3333ms");
      expect(later.phase).toBe("playing");
      expect(run("state")).toEqual(later);
      await expectRenderedOpening(later.walls[0]);
      if (keepsMoving) {
        const delta = later.walls[0].opening.top - atCut.opening.top;
        expect(Math.abs(delta)).toBeGreaterThan(2);
        expect(Math.sign(later.walls[0].openingVy)).toBe(Math.sign(delta));
      } else {
        expect(later.walls[0].opening).toEqual(atCut.opening);
        expect(later.walls[0].openingVy).toBeUndefined();
      }
    } finally {
      rmSync(scratch, { recursive: true, force: true });
    }
  });
}

test("clearing the first Stormfront flight unlocks the next one", async ({
  page,
}) => {
  test.slow();
  await syncFlightFrames(page);
  await page.goto("/?level=4-1");
  await expect(page.locator("#game")).toHaveAttribute("data-phase", "playing");

  // Each row starts with the tick of a 12-frame hold, followed by tap ticks.
  const inputs = [
    [0, 42, 80, 115, 150, 189, 229],
    [230, 269, 308, 346, 385, 423, 462],
    [480, 529, 566, 605, 644, 682, 721],
    [730, 771, 805, 842, 885],
  ];
  const step = (frames) =>
    page.evaluate((count) => window.stepFlight(count), frames);
  await step(1);
  let tick = 0;
  for (const [holdAt, ...taps] of inputs) {
    await step(holdAt - tick);
    await page.keyboard.down("Space");
    await step(12);
    await page.keyboard.up("Space");
    tick = holdAt + 12;
    for (const tapAt of taps) {
      await step(tapAt - tick);
      await page.keyboard.press("Space");
      tick = tapAt;
    }
  }
  await step(20);
  await expect(
    page.getByRole("heading", { name: "Level clear" }),
  ).toBeVisible();
  await expect(page.locator("#score")).toHaveText("4");
  expect(
    await page.evaluate(() => [
      localStorage.getItem("skywright.levels-unlocked"),
      localStorage.getItem("skywright.rush-unlocked"),
    ]),
  ).toEqual(["17", null]);
  await page.getByRole("button", { name: "Next level" }).press("Enter");
  await expect(page.locator("#game")).toHaveAttribute("data-phase", "playing");
  await step(120);
  await expect(page.locator("#details")).toHaveText("4-2 Wind Signs");
});

test("Storm Crow retreats once, returns enraged and opens Narrows", async ({
  page,
}) => {
  test.slow();
  const scratch = mkdtempSync(join(tmpdir(), "skywright-crow-"));
  const events = [];
  const cliStates = new Map();
  const run = (...args) => {
    const state = JSON.parse(
      execFileSync(process.execPath, [cli, ...args], {
        cwd: scratch,
        encoding: "utf8",
      }),
    );
    events.push(...state.events);
    return state;
  };
  const step = (frames) =>
    page.evaluate((count) => window.stepFlight(count), frames);

  // Both clients play this input with collisions on. Zero and negative
  // ticks start a 12-frame hold; positive ticks are taps.
  const inputs = [
    0, 43, 80, 114, 148, 187, -196, 243, 281, 320, -376, 406, 426, -430, 449,
    469, 523, 561, 604, 624, 644, 681, -706, 755, 794, 832, -841, 883, 922, 960,
    -970, 1008, 1049, 1092, -1117, 1164, 1197, 1234, 1276, 1319, 1339, -1350,
    -1405, 1452, -1459, 1478, 1494, 1510, 1526, 1597, 1609, 1621, 1633, 1653,
    1673, 1733, -1777, 1805, 1825, 1861,
  ];
  const checkpoints = [736, 808, 841, 1263, 1322, 1323, 1349];
  let tick = 0;
  const advance = async (at) => {
    const frames = at - tick;
    if (frames <= 0) return;
    const state = run("wait", String((frames * 1000) / 60));
    await step(frames);
    tick = at;
    if (checkpoints.includes(at)) cliStates.set(at, state);
  };
  try {
    run("new", "4-5", "--free");
    await syncFlightFrames(page);
    await page.goto("/?level=4-5");
    await expect(page.locator("#game")).toHaveAttribute(
      "data-phase",
      "playing",
    );
    await step(1);

    for (const input of inputs) {
      const at = Math.abs(input);
      for (const checkpoint of checkpoints) {
        if (tick < checkpoint && checkpoint <= at) await advance(checkpoint);
      }
      await advance(at);
      if (input <= 0) {
        await page.keyboard.down("Space");
        await step(12);
        await page.keyboard.up("Space");
        run("glide", "200ms");
        tick += 12;
      } else {
        await page.keyboard.press("Space");
        run("flap");
      }
    }
    await advance(1881);
    expect([...cliStates.values()].map((state) => state.boss.state)).toEqual([
      "retreat warning",
      "retreating",
      "gauntlet",
      "recovering",
      "recovering",
      "enter",
      "hover",
    ]);
    for (const [at, state] of cliStates) {
      expect(state.boss.health).toBe("4/7");
      expect(state.boss.shots).toEqual([]);
      expect(state.score).toBe("2/2 walls");
      if (at >= 841 && at <= 1323) expect(state.boss.x).toBeUndefined();
    }
    expect(events.filter((event) => event === "boss_enrage")).toHaveLength(1);
    expect(events.filter((event) => event === "open")).toHaveLength(5);
    expect(events.at(-1)).toBe("win");
    expect(run("state").phase).toBe("won");
    expect(
      await page.evaluate(() =>
        [...window.flightLabels].filter(
          (label) =>
            label.startsWith("STORM CROW ") || label === "CLEAR THE WALLS",
        ),
      ),
    ).toEqual([
      "STORM CROW RETREATS",
      "CLEAR THE WALLS",
      "STORM CROW IS RETURNING",
    ]);
    await expect(
      page.getByRole("heading", { name: "Boss defeated" }),
    ).toBeVisible();
    await page.getByRole("button", { name: "Next level" }).press("Enter");
    await expect(page.locator("#game")).toHaveAttribute(
      "data-phase",
      "playing",
    );
    await step(120);
    await expect(page.locator("#details")).toHaveText("5-1 Needle's Eye");
  } finally {
    rmSync(scratch, { recursive: true, force: true });
  }
});
