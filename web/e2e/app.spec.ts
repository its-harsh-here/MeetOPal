import { expect, test } from "@playwright/test";

test("the page reaches the server", async ({ page }) => {
  await page.goto("/");
  await expect(page.getByRole("status")).toHaveText("Server connected");
});
