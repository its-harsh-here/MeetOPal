import AxeBuilder from "@axe-core/playwright";
import { expect } from "@playwright/test";
import { lines, say, test } from "./people";

test("two strangers meet, talk and part", async ({ meet }) => {
  const [a, b] = await meet();
  await say(a, "Hello there");
  await expect(lines(b)).toHaveText(/Hello there/);
  await say(b, "<img src=x onerror=alert(1)> नमस्ते 🦊");
  await expect(lines(a).nth(1)).toContainText("<img src=x onerror=alert(1)> नमस्ते 🦊");
  await expect(a.page.getByText("Sent")).toBeVisible();

  await a.page.getByRole("button", { name: "End chat" }).click();
  await expect(b.page.getByText("This chat has ended")).toBeVisible();
  await expect(b.page.getByRole("textbox")).toBeHidden();
  await expect(b.page.getByRole("region", { name: "What next" })).toBeFocused();
  await expect(lines(b), "what was said stays until b leaves").toHaveCount(2);
});

test("skipping finds the next person and leaves the first behind", async ({ arrive, meet }) => {
  const [a, b] = await meet();
  await say(b, "first chat");
  await expect(lines(a)).toHaveCount(1);
  const c = await arrive();
  await expect(c.page.getByRole("heading", { name: "Looking for someone…" })).toBeVisible();
  await a.page.getByRole("button", { name: "Skip" }).click();
  await expect(a.page.getByRole("heading", { name: c.name })).toBeVisible();
  await expect(lines(a)).toHaveCount(0);
  await expect(b.page.getByText("This chat has ended")).toBeVisible();
  await say(a, "second chat");
  await expect(lines(c)).toHaveText(/second chat/);
});

test("reporting blocks, ends the chat and keeps them apart", async ({ meet }) => {
  const [a, b] = await meet();
  await say(b, "something awful");
  await expect(lines(a)).toHaveCount(1);
  await a.page.getByRole("button", { name: `Report or block ${b.name}` }).click();
  const dialog = a.page.getByRole("dialog");
  await dialog.getByRole("button", { name: "Report and block" }).click();
  await expect(dialog.getByRole("alert")).toHaveText("Choose what happened, or just block them.");
  await dialog.getByRole("radio", { name: "Harassment, threats or hate" }).check();
  expect((await new AxeBuilder({ page: a.page }).analyze()).violations).toEqual([]);
  await dialog.getByRole("button", { name: "Report and block" }).click();
  await expect(dialog.getByRole("heading", { name: `You’ve blocked ${b.name}` })).toBeVisible();
  await expect(b.page.getByText("This chat has ended")).toBeVisible();
  await dialog.getByRole("button", { name: "OK", exact: true }).click();
  for (const { page } of [a, b]) {
    await page.getByRole("button", { name: "Find someone new" }).click();
    await expect(page.getByRole("heading", { name: "Looking for someone…" })).toBeVisible();
  }
});

test("someone can be blocked shortly after a chat has ended", async ({ meet }) => {
  const [a, b] = await meet();
  await b.page.getByRole("button", { name: "End chat" }).click();
  await expect(a.page.getByText("This chat has ended")).toBeVisible();
  await a.page.getByRole("button", { name: `Report or block ${b.name}` }).click();
  await a.page.getByRole("button", { name: "Just block" }).click();
  await expect(a.page.getByRole("heading", { name: `You’ve blocked ${b.name}` })).toBeVisible();
});

test("a refresh brings the conversation back", async ({ meet }) => {
  const [a, b] = await meet();
  await say(a, "one");
  await say(b, "two");
  await expect(lines(a)).toHaveCount(2);
  await a.page.reload();
  await expect(lines(a)).toHaveText([/You: one/, new RegExp(`${b.name}: two`)]);
  await say(a, "three");
  await expect(lines(b)).toHaveCount(3);
});

test("messages written offline arrive once the network returns", async ({ meet }) => {
  const [a, b] = await meet();
  await b.page.goto("about:blank");
  await expect(a.page.getByText("Lost connection. Waiting for them…")).toBeVisible();
  await say(a, "are you there?");
  await b.page.goBack();
  await expect(lines(b)).toHaveText(/are you there\?/);
  await expect(a.page.getByText("Chatting with you")).toBeVisible();
});

test("a second tab takes over, and the first can take back", async ({ meet }) => {
  const [a, b] = await meet();
  const first = a.page;
  const second = await a.context.newPage();
  await second.goto("/chat");
  await expect(second.getByRole("heading", { name: b.name })).toBeVisible();
  await expect(first.getByRole("heading", { name: "You’re open in another tab." })).toBeVisible();
  await first.getByRole("button", { name: "Use this one" }).click();
  await expect(first.getByRole("heading", { name: b.name })).toBeVisible();
  await say(a, "back in the first tab");
  await expect(lines(b)).toHaveCount(1);
});

test("home leads back to a chat that is still going", async ({ meet }) => {
  const [a, b] = await meet();
  await a.page.goto("/");
  await a.page.getByRole("button", { name: "Back to your chat" }).click();
  await expect(a.page.getByRole("heading", { name: b.name })).toBeVisible();
});

test("leaving the waiting page stops looking", async ({ arrive }) => {
  const a = await arrive();
  await a.page.getByRole("button", { name: "Stop looking" }).click();
  await expect(a.page).toHaveURL("/");
  const b = await arrive();
  await expect(b.page.getByRole("heading", { name: "Looking for someone…" })).toBeVisible();
  await expect(a.page.getByRole("button", { name: "Start chatting" })).toBeVisible();
  await b.page.getByRole("button", { name: "Stop looking" }).click();
});

for (const colorScheme of ["light", "dark"] as const) {
  test(`a long chat works on a small phone in ${colorScheme}`, async ({ meet }) => {
    const viewport = { width: 360, height: 640 };
    const [a, b] = await meet({ viewport, colorScheme, reducedMotion: "reduce" });
    await say(a, "w".repeat(300));
    await say(b, "A sentence that is long enough to wrap over several lines. ".repeat(8));
    for (let i = 0; i < 6; i++) {
      await say(a, `line ${i}`);
      await expect(lines(a)).toHaveCount(i + 3);
    }
    await expect(lines(b).last()).toBeInViewport();
    for (const { page } of [a, b]) {
      expect(await page.evaluate(() => document.documentElement.scrollWidth)).toBe(360);
      await expect(page.getByRole("textbox")).toBeInViewport({ ratio: 1 });
      await expect(page.getByRole("button", { name: "Skip" })).toBeInViewport({ ratio: 1 });
      expect((await new AxeBuilder({ page }).analyze()).violations).toEqual([]);
    }
    await a.page.getByRole("button", { name: "End chat" }).click();
    await expect(lines(b).last(), "the panel does not cover the last line").toBeInViewport();
  });
}

test("the browser keeps only the session and the colour choice", async ({ meet }) => {
  const [a, b] = await meet();
  const violations: string[] = [];
  a.page.on("console", (message) => {
    if (message.type() === "error") violations.push(message.text());
  });
  await say(a, "MARKER-4711");
  await expect(lines(b)).toHaveCount(1);
  await a.page.getByRole("button", { name: "End chat" }).click();
  await a.page.getByRole("button", { name: "Go home" }).click();
  await a.page.getByRole("button", { name: "Use dark colours" }).click();
  const kept = await a.page.evaluate(async () => ({
    local: { ...localStorage },
    session: { ...sessionStorage },
    databases: (await indexedDB.databases()).length,
    caches: (await caches.keys()).length,
  }));
  // The waiting game may have saved a best score; nothing else may be there.
  const { grove, ...local } = kept.local;
  expect({ ...kept, local }).toEqual({
    local: { theme: "dark" },
    session: {},
    databases: 0,
    caches: 0,
  });
  expect(
    Object.keys(JSON.parse(grove ?? "{}")).every((k) => /^(met|plants|best|found)$/.test(k)),
  ).toBe(true);
  expect(grove ?? "").not.toMatch(/MARKER|[A-Z][a-z]+ [A-Z]/);
  const cookies = await a.context.cookies();
  expect(cookies.map((c) => [c.name, c.httpOnly, c.sameSite])).toEqual([["sid", true, "Lax"]]);
  expect(violations, "nothing was refused by the content policy").toEqual([]);
});

test("moves show on both screens and the plant grows by taking turns", async ({ meet }) => {
  const [a, b] = await meet();
  const stage = b.page.getByRole("region", { name: "The two of you" });
  await a.page.getByRole("button", { name: "Moves and games" }).click();
  await a.page.getByRole("button", { name: "Wave" }).click();
  await expect(stage.getByText("waves", { exact: true })).toBeVisible();
  await expect(stage.getByText("waves", { exact: true }), "the bubble goes away").toBeHidden();
  await a.page.keyboard.press("Escape");
  await expect(a.page.getByRole("button", { name: "Wave" })).toBeHidden();
  await b.page.getByRole("button", { name: `Boop ${a.name}` }).click();
  await expect(a.page.getByText("boops you", { exact: true })).toBeVisible();

  for (let turn = 1; turn <= 7; turn++) {
    await say(turn % 2 ? a : b, `turn ${turn}`);
    await expect(lines(a)).toHaveCount(turn);
    await expect(lines(b)).toHaveCount(turn);
  }
  await expect(stage.getByText("Your plant has grown into a leafy stem.")).toBeAttached();
  await a.page.getByRole("button", { name: "End chat" }).click();
  await expect(b.page.getByText("You grew a leafy stem together.")).toBeVisible();
  await b.page.getByRole("button", { name: "Go home" }).click();
  const grove = b.page.getByRole("region", { name: "Your grove" });
  await expect(grove).toContainText("One plant grown, and 1 of 12 creatures met.");
  await b.page.reload();
  await grove.getByRole("button", { name: "Clear your grove" }).click();
  await expect(grove).toBeHidden();
});

test("a hidden choice shows on both screens only once both have picked", async ({ meet }) => {
  const [a, b] = await meet();
  const table = (person: typeof a) => person.page.getByRole("region", { name: "On the table" });
  await a.page.getByRole("button", { name: "Moves and games" }).click();
  await a.page.getByRole("button", { name: "Fox, frog, bee" }).click();
  await table(a).getByRole("button", { name: "Fox" }).click();
  await expect(table(b).getByRole("status")).toHaveText(`${a.name} has picked. Your turn.`);
  await expect(table(b), "b cannot see which").not.toContainText("Fox chases");
  await b.page.reload();
  await table(b).getByRole("button", { name: "Frog" }).click();
  await expect(table(a).getByRole("status")).toHaveText("Fox chases frog. You win this one!");
  await expect(table(b).getByRole("status")).toContainText(`${a.name} wins this one.`);
  await table(b).getByRole("button", { name: "Again" }).click();
  await expect(table(a)).toContainText("You 1, them 0");
  await table(a).getByRole("button", { name: "Put away" }).click();
  await expect(table(b)).toBeHidden();
});

test("three in a row can be played with the keyboard, in turns", async ({ meet }) => {
  const [a, b] = await meet();
  await a.page.getByRole("button", { name: "Moves and games" }).click();
  await a.page.getByRole("button", { name: "Three in a row" }).click();
  const square = (person: typeof a, row: number, column: number) =>
    person.page.getByRole("button", { name: `Row ${row}, column ${column}:` });
  const mark = async (person: typeof a, row: number, column: number) => {
    await expect(person.page.getByText("Your turn. You’re the flowers.")).toBeVisible();
    await square(person, row, column).focus();
    await person.page.keyboard.press("Enter");
    await expect(square(person, row, column)).toHaveAccessibleName(/yours/);
    await expect(square(person, row, column), "focus stays on the board").toBeFocused();
  };
  await mark(a, 1, 1);
  await mark(b, 2, 1);
  await mark(a, 1, 2);
  await mark(b, 2, 2);
  await mark(a, 1, 3);
  await expect(a.page.getByText("You win this one!")).toBeVisible();
  await expect(b.page.getByText(`${a.name} wins this one.`)).toBeVisible();
});

test("a question opens the talk, and a reaction shows on both screens", async ({ meet }) => {
  const [a, b] = await meet();
  await a.page.getByRole("button", { name: "Ask us both something" }).click();
  const asked = b.page.getByRole("heading", { name: "A question for you both" });
  await expect(asked).toBeVisible();
  await b.page.getByRole("textbox").pressSequentially("Bri");
  await expect(a.page.getByText("Writing…")).toBeVisible();
  await say(b, "Bridges, easily");
  await expect(a.page.getByText("Writing…")).toBeHidden();
  await lines(a).getByRole("button", { name: "React" }).click();
  await a.page.getByRole("button", { name: "Haha" }).click();
  await expect(lines(b)).toContainText(`${a.name} reacted: Haha`);
  await expect(b.page.getByText("New find: Made someone laugh")).toBeVisible();
  await expect(lines(b).getByRole("button", { name: "React" }), "not to your own").toHaveCount(0);
  await b.page.reload();
  await expect(lines(b), "it survives a refresh").toContainText("reacted: Haha");
  await lines(a).getByRole("button", { name: "React" }).click();
  await a.page.getByRole("button", { name: "Haha" }).click();
  await expect(lines(b)).not.toContainText("reacted");
});

for (const colorScheme of ["light", "dark"] as const) {
  test(`every game fits a small phone and is accessible in ${colorScheme}`, async ({ meet }) => {
    const viewport = { width: 360, height: 640 };
    const [a, b] = await meet({ viewport, colorScheme, reducedMotion: "reduce" });
    await say(b, "hello");
    for (const game of ["Ask us both", "Would you rather", "Fox, frog, bee", "Three in a row"]) {
      await a.page.getByRole("button", { name: "Moves and games" }).click();
      expect((await new AxeBuilder({ page: a.page }).analyze()).violations).toEqual([]);
      await a.page.getByRole("button", { name: game }).click();
      const table = a.page.getByRole("region", { name: "On the table" });
      await expect(table).toBeInViewport({ ratio: 1 });
      expect(await a.page.evaluate(() => document.documentElement.scrollWidth)).toBe(360);
      await expect(a.page.getByRole("textbox")).toBeInViewport({ ratio: 1 });
      await expect(table.getByRole("status")).toBeInViewport({ ratio: 1 });
      await expect(lines(a).last(), "their words stay in sight").toBeInViewport();
      expect((await new AxeBuilder({ page: a.page }).analyze()).violations).toEqual([]);
    }
    await lines(a).getByRole("button", { name: "React" }).click();
    for (const name of ["Love", "Yes"]) {
      await expect(a.page.getByRole("button", { name })).toBeInViewport({ ratio: 1 });
    }
    expect((await new AxeBuilder({ page: a.page }).analyze()).violations).toEqual([]);
  });
}

test("the tab says so when someone is found, and people can be invited", async ({ arrive }) => {
  const a = await arrive();
  await expect(a.page.getByRole("heading", { name: "Looking for someone…" })).toBeVisible();
  await a.page.evaluate(() =>
    Object.defineProperty(document, "visibilityState", { value: "hidden", configurable: true }),
  );
  const b = await arrive();
  await expect(b.page.getByRole("heading", { name: a.name })).toBeVisible();
  await expect(a.page).toHaveTitle(/Someone’s here!/);
  await say(b, "psst");
  await expect(a.page).toHaveTitle(/^\(1\)/);
  await a.page.evaluate(() => {
    Object.defineProperty(document, "visibilityState", { value: "visible", configurable: true });
    document.dispatchEvent(new Event("visibilitychange"));
  });
  await expect(a.page).not.toHaveTitle(/\(/);
  await b.context.grantPermissions(["clipboard-read", "clipboard-write"]);
  await b.page.goto("/");
  await b.page.getByRole("button", { name: "Invite people" }).click();
  await expect(b.page.getByText("Link copied")).toBeVisible();
  expect(await b.page.evaluate(() => navigator.clipboard.readText())).toBe(
    `${new URL(b.page.url()).origin}/`,
  );
  await b.page.getByRole("button", { name: "Turn sounds on" }).click();
  await expect(b.page.getByRole("button", { name: "Turn sounds off" })).toBeVisible();
});

test("fireflies can be caught with the keyboard while waiting, and matching ends the game", async ({
  arrive,
}) => {
  const a = await arrive();
  await expect(a.page.getByText("Catch fireflies while you wait.")).toBeVisible();
  // Sweep the ground until something is caught.
  await expect(async () => {
    for (const key of ["ArrowRight", "ArrowLeft"]) {
      await a.page.keyboard.down(key);
      await a.page.waitForTimeout(1000);
      await a.page.keyboard.up(key);
    }
    expect(Number(await a.page.locator("main strong").innerText())).toBeGreaterThan(0);
  }).toPass({ timeout: 25_000 });
  const b = await arrive();
  await expect(a.page.getByRole("heading", { name: b.name })).toBeVisible();
  await expect(a.page.locator("canvas")).toHaveCount(0);
});
