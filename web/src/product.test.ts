import { expect, test } from "vitest";
import page from "../index.html?raw";
import manifest from "../public/site.webmanifest?raw";
import { PRODUCT_NAME } from "./product";

test("the page title uses the product name", () => {
  expect(page).toContain(`<title>${PRODUCT_NAME}</title>`);
  expect(JSON.parse(manifest)).toMatchObject({ name: PRODUCT_NAME, short_name: PRODUCT_NAME });
});
