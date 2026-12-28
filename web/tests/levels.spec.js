import { expect, test } from "@playwright/test";
import { sunY, trackSun } from "./sun.js";

test("the campaign sun freezes on pause and resets on retry", async ({
  page,
}) => {
  await trackSun(page);
  await page.clock.install({ time: new Date("2026-01-01T00:00:00Z") });
  await page.clock.pauseAt(new Date("2026-01-01T00:01:00Z"));
  await page.goto("/?level=1-1");
  await expect(page.locator("#game")).toHaveAttribute("data-phase", "playing");
  await page.clock.runFor(400);
  await page.keyboard.press("Escape");
  await expect(page.locator("#game")).toHaveAttribute("data-phase", "paused");
  const paused = await sunY(page);
  expect(paused).toBeLessThan(680);
  await page.clock.runFor(1200);
  expect(await sunY(page)).toBe(paused);

  await page.keyboard.press("Escape");
  await page.clock.runFor(1600);
  await expect(page.getByRole("heading", { name: "Sky closed" })).toBeVisible();
  expect(await sunY(page)).toBeLessThan(paused);
  await page.getByRole("button", { name: "Fly again" }).press("Enter");
  await page.clock.runFor(32);
  expect(await sunY(page)).toBeGreaterThan(688);
});

test("clearing First Flight unlocks Paper Maze across reloads", async ({
  page,
}) => {
  test.slow();
  await page.clock.install({ time: new Date("2026-01-01T00:00:00Z") });
  await page.clock.pauseAt(new Date("2026-01-01T00:01:00Z"));
  await page.goto("/");

  const levels = page.getByRole("button", { name: "Levels", exact: true });
  await expect(levels).toBeEnabled();
  await levels.press("Enter");
  await expect(page.getByRole("button", { name: /Paper Maze/ })).toBeDisabled();
  await expect(page.getByRole("button", { name: /Crosswinds/ })).toBeDisabled();
  await page.getByRole("button", { name: "1-1 First Flight" }).press("Enter");
  await page.clock.runFor(1600);
  await expect(page.getByRole("heading", { name: "Sky closed" })).toBeVisible();
  await expect(page.locator("#details")).toHaveText("1-1 First Flight");
  await page.getByRole("button", { name: "Fly again" }).press("Enter");

  // Each row gives the input times for one wall. Hold on the first input to cut
  // the opening, then tap to stay in the gap.
  const inputs = [
    [717, 1283, 1917, 2567, 3200],
    [3933, 4500, 5133, 5783, 6417, 7000],
    [7667, 8233, 8883, 9517, 10167, 10817],
    [11517, 12083, 12733, 13367, 14017, 14633],
    [15283, 15850, 16483, 17133, 17767, 18450],
    [19133, 19700, 20333, 20983, 21617],
  ];
  let elapsed = 0;
  for (const [holdAt, ...flapTimes] of inputs) {
    await page.clock.runFor(holdAt - elapsed);
    await page.keyboard.down("Space");
    await page.clock.runFor(200);
    await page.keyboard.up("Space");
    elapsed = holdAt + 200;

    for (const flapAt of flapTimes) {
      await page.clock.runFor(flapAt - elapsed);
      await page.keyboard.press("Space");
      elapsed = flapAt;
    }
  }
  await page.clock.runFor(700);
  await expect(
    page.getByRole("heading", { name: "Level clear" }),
  ).toBeVisible();
  await expect(page.locator("#score")).toHaveText("6");
  await page.getByRole("button", { name: "Next level" }).press("Enter");
  await page.clock.runFor(1600);
  await expect(page.getByRole("heading", { name: "Sky closed" })).toBeVisible();
  await expect(page.locator("#details")).toHaveText("1-2 Paper Maze");

  await page.getByRole("button", { name: "Main menu" }).press("Enter");
  await expect(levels).toBeFocused();
  await expect(page.locator("#details")).toHaveText("Endless best 0");
  await page.reload();
  await expect(levels).toBeEnabled();
  await levels.press("Enter");
  await expect(
    page.getByRole("button", { name: "1-2 Paper Maze" }),
  ).toBeEnabled();
  await expect(page.getByRole("button", { name: /Crosswinds/ })).toBeDisabled();
});

test("chapters page through the campaign and end in bosses", async ({
  page,
}) => {
  await page.goto("/?unlock");
  await page.getByRole("button", { name: "Levels", exact: true }).click();
  // The picker opens on the furthest unlocked chapter.
  await expect(page.locator("#chapter-title")).toHaveText(
    "Chapter 6 · Nightfall",
  );
  await expect(page.locator("#level-options button")).toHaveCount(5);
  await expect(page.locator("#chapter-next")).toBeDisabled();
  await expect(page.getByRole("button", { name: "6-5 Nightjar" })).toHaveClass(
    /boss-level/,
  );
  await page.getByRole("button", { name: "Previous chapter" }).click();
  await expect(page.locator("#chapter-title")).toHaveText(
    "Chapter 5 · Narrows",
  );
  await expect(page.getByRole("button", { name: "5-5 Shrike" })).toHaveClass(
    /boss-level/,
  );
  await page.getByRole("button", { name: "Previous chapter" }).click();
  await expect(page.locator("#chapter-title")).toHaveText(
    "Chapter 4 · Stormfront",
  );
  await expect(
    page.getByRole("button", { name: "4-5 Storm Crow" }),
  ).toHaveClass(/boss-level/);
  await page.getByRole("button", { name: "Previous chapter" }).click();
  await expect(page.locator("#chapter-title")).toHaveText("Chapter 3 · Drift");
  const raven = page.getByRole("button", { name: "3-5 Night Raven" });
  await expect(raven).toBeEnabled();
  await expect(raven).toHaveClass(/boss-level/);
  await page.getByRole("button", { name: "Previous chapter" }).click();
  await page.getByRole("button", { name: "Previous chapter" }).click();
  await expect(page.locator("#chapter-title")).toHaveText("Chapter 1 · Dusk");
  await expect(page.locator("#chapter-prev")).toBeDisabled();
  await expect(
    page.getByRole("button", { name: "1-5 Grey Owl" }),
  ).toBeEnabled();
});

test("the boss shortcut starts an Endless fight on localhost", async ({
  page,
}) => {
  await page.clock.install({ time: new Date("2026-01-01T00:00:00Z") });
  await page.goto("/?boss");
  await expect(page.locator("#game")).toHaveAttribute("data-phase", "playing");
  // Without flapping the moth falls, so the run ends during the fight.
  await page.clock.runFor(4000);
  await expect(page.getByRole("heading", { name: "Sky closed" })).toBeVisible();
  await expect(page.locator("#details")).toContainText("Sunrise 0%");
});

test("an Endless flight raises the saved best score", async ({ page }) => {
  await page.clock.install({ time: new Date("2026-01-01T00:00:00Z") });
  await page.clock.pauseAt(new Date("2026-01-01T00:01:00Z"));
  // `?god` lets the moth fly through closed walls, so the flight scores without steering.
  await page.goto("/?god");
  await expect(page.locator("#details")).toHaveText("Endless best 0");
  await page.keyboard.press("Space");
  await expect(page.locator("#game")).toHaveAttribute("data-phase", "playing");
  await page.clock.runFor(12_000);

  await page.goto("/");
  await expect(page.locator("#details")).toHaveText(/^Endless best [1-9]d*$/);
});

test("the production entry ignores the shortcuts on a non-local hostname", async ({
  page,
  request,
}) => {
  await page.route("http://skywright.test/**", async (route) => {
    const { pathname } = new URL(route.request().url());
    await route.fulfill({ response: await request.get(pathname) });
  });
  await page.goto("http://skywright.test/?boss=raven&unlock&god");
  await expect(page.locator("#game")).toHaveAttribute("data-phase", "ready");
  await page.getByRole("button", { name: "Levels", exact: true }).click();
  await expect(page.getByRole("button", { name: /Paper Maze/ })).toBeDisabled();
});

test("boss rush appears once unlocked and ends on a crash", async ({
  page,
}) => {
  await page.clock.install({ time: new Date("2026-01-01T00:00:00Z") });
  await page.goto("/");
  const rush = page.getByRole("button", { name: "Boss rush" });
  await expect(
    page.getByRole("button", { name: "Levels", exact: true }),
  ).toBeEnabled();
  await expect(rush).toBeHidden();

  await page.evaluate(() =>
    localStorage.setItem("skywright.rush-unlocked", "true"),
  );
  await page.reload();
  await rush.click();
  await expect(page.locator("#game")).toHaveAttribute("data-phase", "playing");
  await page.clock.runFor(4000);
  await expect(page.getByRole("heading", { name: "Sky closed" })).toBeVisible();
  await expect(page.locator("#score-caption")).toHaveText(
    "of 6 bosses defeated",
  );
  await expect(page.locator("#details")).toHaveText(
    "Defeat all 6 birds to set a time.",
  );
});

test("returning Night Raven winners can enter Stormfront and retain Rush access", async ({
  page,
}) => {
  await page.goto("/");
  await page.evaluate(() => {
    localStorage.setItem("skywright.levels-unlocked", "15");
    localStorage.setItem("skywright.rush-unlocked", "true");
    localStorage.setItem("skywright.rush-best", "53");
  });
  await page.reload();
  await expect(page.getByRole("button", { name: "Boss rush" })).toBeVisible();
  await page.getByRole("button", { name: "Levels", exact: true }).click();
  await expect(page.locator("#chapter-title")).toHaveText(
    "Chapter 4 · Stormfront",
  );
  await expect(
    page.getByRole("button", { name: "4-1 After the Cut" }),
  ).toBeEnabled();
  await expect(
    page.getByRole("button", { name: "4-2 Wind Signs (locked)" }),
  ).toBeDisabled();
});

test("returning Storm Crow winners can enter Narrows and retain Rush access", async ({
  page,
}) => {
  await page.goto("/");
  await page.evaluate(() => {
    localStorage.setItem("skywright.levels-unlocked", "20");
    localStorage.setItem("skywright.rush-unlocked", "true");
  });
  await page.reload();
  await expect(page.getByRole("button", { name: "Boss rush" })).toBeVisible();
  await page.getByRole("button", { name: "Levels", exact: true }).click();
  await expect(page.locator("#chapter-title")).toHaveText(
    "Chapter 5 · Narrows",
  );
  await expect(
    page.getByRole("button", { name: "5-1 Needle's Eye" }),
  ).toBeEnabled();
  await expect(
    page.getByRole("button", { name: "5-2 Mending Paper (locked)" }),
  ).toBeDisabled();
});
