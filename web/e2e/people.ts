import {
  type BrowserContext,
  type BrowserContextOptions,
  test as base,
  expect,
  type Page,
} from "@playwright/test";

export type Person = { page: Page; context: BrowserContext; name: string };

type People = {
  /** A stranger with a browser of their own, looking for somebody. */
  arrive: (options?: BrowserContextOptions) => Promise<Person>;
  /** Two people who have just met. */
  meet: (options?: BrowserContextOptions) => Promise<[Person, Person]>;
};

export const test = base.extend<People>({
  arrive: async ({ browser }, use) => {
    const contexts: BrowserContext[] = [];
    await use(async (options) => {
      const context = await browser.newContext(options);
      contexts.push(context);
      const page = await context.newPage();
      await page.goto("/");
      const name = await page.getByRole("heading", { level: 2 }).first().innerText();
      await page.getByRole("button", { name: "Start chatting" }).click();
      return { page, context, name };
    });
    // Otherwise someone left waiting here would be matched with a person in the next test.
    for (const context of contexts) await context.close();
  },
  meet: async ({ arrive }, use) => {
    await use(async (options) => {
      const a = await arrive(options);
      await expect(a.page.getByRole("heading", { name: "Looking for someone…" })).toBeVisible();
      const b = await arrive(options);
      await expect(a.page.getByRole("heading", { name: b.name })).toBeVisible();
      await expect(b.page.getByRole("heading", { name: a.name })).toBeVisible();
      return [a, b];
    });
  },
});

export async function say(person: Person, text: string) {
  await person.page.getByRole("textbox").fill(text);
  await person.page.keyboard.press("Enter");
}

export const lines = (person: Person) =>
  person.page.getByRole("region", { name: /^Messages with/ }).getByRole("listitem");
