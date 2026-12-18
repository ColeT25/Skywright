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
        expect(
          Math.abs(later.walls[0].opening.top - atCut.opening.top),
        ).toBeGreaterThan(2);
      } else {
        expect(later.walls[0].opening).toEqual(atCut.opening);
      }
    } finally {
      rmSync(scratch, { recursive: true, force: true });
    }
  });
}

test("the preview can finish and retry without advancing the campaign", async ({
  page,
}) => {
  test.slow();
  await syncFlightFrames(page);
  await page.goto("/?level=4-1");
  await expect(page.locator("#game")).toHaveAttribute("data-phase", "playing");

  // A winning CLI flight replayed through the browser's keyboard controls.
  // Each row starts with the tick of a 12-frame hold, followed by tap ticks.
  const inputs = [
    [0, 48, 78, 114, 144, 186],
    [192, 234, 276, 312, 348, 390, 456, 480],
    [510, 546, 588, 624, 660, 702, 738, 744, 750, 756, 762, 768, 780, 816],
    [852, 906, 948, 984],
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
  ).toEqual([null, null]);
  await page.getByRole("button", { name: "Fly again" }).press("Enter");
  await expect(page.locator("#game")).toHaveAttribute("data-phase", "playing");
});
