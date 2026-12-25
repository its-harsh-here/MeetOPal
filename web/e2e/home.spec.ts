import AxeBuilder from "@axe-core/playwright";
import { expect, test } from "@playwright/test";

test("a newcomer starts without a sign-up and is remembered", async ({ page, context }) => {
  await page.goto("/");
  await expect(page.getByRole("heading", { level: 1 })).toHaveText("Say hi to a total stranger.");
  await expect(page.getByRole("button", { name: "Start chatting" })).toBeInViewport({ ratio: 1 });
  expect(await context.cookies()).toEqual([]);

  const name = await page.getByRole("heading", { level: 2 }).innerText();
  await page.getByRole("button", { name: "Start chatting" }).click();
  await expect(page).toHaveURL("/chat");

  await page.goto("/");
  await expect(page.getByText("Welcome back")).toBeVisible();
  await expect(page.getByRole("heading", { level: 2 })).toHaveText(name);
});

test("an identity can be picked by keyboard and survives a reload", async ({ page }) => {
  await page.goto("/");
  await page.getByRole("button", { name: "Start chatting" }).click();
  await expect(page).toHaveURL("/chat");
  await page.goto("/");

  const open = page.getByRole("button", { name: "Pick your own" });
  await open.focus();
  await page.keyboard.press("Enter");
  await expect(page.getByRole("dialog", { name: "Who are you today?" })).toBeVisible();
  await page.keyboard.press("Escape");
  await expect(page.getByRole("dialog")).toBeHidden();
  await expect(open).toBeFocused();

  await page.keyboard.press("Enter");
  await page.getByRole("radio", { name: "owl", exact: true }).focus();
  await page.keyboard.press("Space");
  const other = page.getByRole("group", { name: "Name" }).getByRole("radio").nth(3);
  await other.focus();
  await page.keyboard.press("Space");
  const chosen = await page.getByRole("button", { name: /^Be / }).innerText();
  await page.keyboard.press("Enter");
  await expect(page.getByRole("dialog")).toBeHidden();
  await page.reload();
  await expect(page.getByRole("heading", { level: 2 })).toHaveText(chosen.replace("Be ", ""));
});

for (const scheme of ["light", "dark"] as const) {
  for (const path of ["/", "/rules", "/privacy"]) {
    test(`${path} is accessible in ${scheme} and fits a small phone`, async ({ page }) => {
      await page.emulateMedia({ colorScheme: scheme, reducedMotion: "reduce" });
      await page.setViewportSize({ width: 360, height: 740 });
      await page.goto(path);
      await expect(page.getByRole("heading", { level: 1 })).toBeVisible();
      const width = await page.evaluate(() => document.documentElement.scrollWidth);
      expect(width).toBeLessThanOrEqual(360);
      expect((await new AxeBuilder({ page }).analyze()).violations).toEqual([]);
    });
  }
}

test("on a phone held sideways, nothing covers the words and Start is in reach", async ({
  page,
}) => {
  await page.setViewportSize({ width: 740, height: 360 });
  await page.goto("/");
  await expect(page.getByRole("button", { name: "Start chatting" })).toBeInViewport({ ratio: 1 });
  const creature = await page.locator("main button[class*=me]").boundingBox();
  for (const words of [page.getByRole("heading", { level: 1 }), page.getByText("One-to-one")]) {
    const box = await words.boundingBox();
    expect((box?.x ?? 0) + (box?.width ?? 0)).toBeLessThanOrEqual(creature?.x ?? 0);
  }
});

test("somebody can be found in the undergrowth", async ({ page }) => {
  await page.goto("/");
  const eyes = page.locator("[data-hiding]");
  for (let poke = 0; poke < 3; poke++) {
    await expect(eyes).toHaveAttribute("data-hiding", "false");
    const before = await eyes.getAttribute("style");
    await eyes.click();
    await expect(eyes).not.toHaveAttribute("style", before ?? "");
  }
  await expect(page.getByText("You found me!")).toBeVisible();
});

test("shuffling spins the reel and settles on one name", async ({ page }) => {
  await page.goto("/");
  const name = page.getByRole("heading", { level: 2 });
  await page.getByRole("button", { name: "Shuffle" }).click();
  await expect(name).toHaveAttribute("data-rolling", "true");
  await expect(name).toHaveAttribute("data-rolling", "false");
  await expect(page.getByRole("button", { name: `Poke ${await name.innerText()}` })).toBeVisible();
});

test("reduced motion means nothing moves or fades", async ({ page }) => {
  await page.emulateMedia({ reducedMotion: "reduce" });
  await page.goto("/");
  const moving = await page.evaluate(
    () =>
      [...document.querySelectorAll("*")].filter((element) => {
        const style = getComputedStyle(element);
        return style.animationName !== "none" || style.transitionProperty !== "none";
      }).length,
  );
  expect(moving).toBe(0);
});
