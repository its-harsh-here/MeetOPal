import AxeBuilder from "@axe-core/playwright";
import { expect, type Page } from "@playwright/test";
import { lines, type Person, say, test } from "./people";

const section = (page: Page, name: string) => page.getByRole("region", { name });

/** Two people who talked, parted, and are now looking at their own home page. */
async function part([a, b]: [Person, Person]) {
  await say(a, "nice to meet you");
  await expect(lines(b)).toHaveCount(1);
  await a.page.getByRole("button", { name: "End chat" }).click();
  for (const { page } of [a, b]) {
    await page.getByRole("button", { name: "Go home" }).click();
    await expect(section(page, "Recent strangers")).toBeVisible();
  }
}

async function connect(people: [Person, Person]) {
  const [a, b] = people;
  await part(people);
  await section(a.page, "Recent strangers")
    .getByRole("button", { name: "Ask to stay in touch" })
    .click();
  await expect(section(a.page, "Recent strangers")).toContainText("Request sent");
  await section(b.page, "Asking to stay in touch").getByRole("button", { name: "Accept" }).click();
  await expect(section(a.page, "Your connections")).toContainText(b.name);
}

test("two people stay in touch only when both want to", async ({ meet }) => {
  const people = await meet();
  const [a, b] = people;
  await connect(people);
  await section(a.page, "Your connections").getByRole("link", { name: "Message" }).click();
  await say(a, "hello again");
  await expect(lines(a)).toContainText("Sent");

  await expect(section(b.page, "Your connections")).toContainText("New message");
  await section(b.page, "Your connections").getByRole("link", { name: "Message" }).click();
  await expect(lines(b)).toHaveText(/hello again/);
  await say(b, "good to see you");
  await expect(lines(a)).toHaveCount(2);
  await a.page.reload();
  await expect(lines(a), "still there after a refresh").toHaveCount(2);
});

test("a declined request only looks unanswered", async ({ meet }) => {
  const people = await meet();
  const [a, b] = people;
  await part(people);
  await a.page.getByRole("button", { name: "Ask to stay in touch" }).click();
  await b.page.getByRole("button", { name: "Decline" }).click();
  await expect(section(b.page, "Asking to stay in touch")).toBeHidden();
  await a.page.reload();
  await expect(section(a.page, "Recent strangers")).toContainText("Request sent");
});

test("removing a connection ends it for both", async ({ meet }) => {
  const people = await meet();
  const [a, b] = people;
  await connect(people);
  await section(b.page, "Your connections").getByRole("link", { name: "Message" }).click();
  await section(a.page, "Your connections").getByRole("link", { name: "Message" }).click();
  await a.page.getByRole("button", { name: "Remove" }).click();
  await a.page.getByRole("dialog").getByRole("button", { name: "Remove" }).click();
  await expect(a.page).toHaveURL("/");
  await expect(section(a.page, "Your connections")).toBeHidden();
  await expect(b.page.getByRole("heading", { name: "This connection is gone." })).toBeVisible();
});

test("blocking from the list removes a person everywhere", async ({ meet }) => {
  const people = await meet();
  const [a, b] = people;
  await connect(people);
  await section(a.page, "Recent strangers")
    .getByRole("button", { name: `Report or block ${b.name}` })
    .click();
  await a.page.getByRole("button", { name: "Just block" }).click();
  await a.page.getByRole("button", { name: "OK", exact: true }).click();
  for (const { page } of [a, b]) {
    await expect(section(page, "Recent strangers")).toBeHidden();
    await expect(section(page, "Your connections")).toBeHidden();
  }
});

for (const colorScheme of ["light", "dark"] as const) {
  test(`lists and connected chat are accessible on a small phone in ${colorScheme}`, async ({
    meet,
  }) => {
    const people = await meet({
      viewport: { width: 360, height: 640 },
      colorScheme,
      reducedMotion: "reduce",
    });
    const { page } = people[0];
    await connect(people);
    const fits = async () => {
      expect(await page.evaluate(() => document.documentElement.scrollWidth)).toBe(360);
      expect((await new AxeBuilder({ page }).analyze()).violations).toEqual([]);
    };
    await fits();
    await section(page, "Your connections").getByRole("link", { name: "Message" }).click();
    await say(people[0], "hello");
    await expect(page.getByRole("textbox")).toBeInViewport({ ratio: 1 });
    await fits();
  });
}
