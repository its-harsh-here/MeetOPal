import { readFileSync } from "node:fs";
import { expect, test } from "vitest";

const css = readFileSync("src/tokens.css", "utf8");

const values = (block: string) =>
  Object.fromEntries([...block.matchAll(/--([\w-]+):\s*([^;]+);/g)].map((m) => [m[1], m[2]]));
const [base = "", dark = ""] = css.split(':root[data-theme="dark"]');
const light = values(base);
const themes = { light, dark: { ...light, ...values(dark) } };

function hex(theme: Record<string, string | undefined>, name: string): string {
  const value = theme[name] ?? "";
  const reference = value.match(/^var\(--([\w-]+)\)$/)?.[1];
  return reference ? hex(theme, reference) : value;
}

function luminance(color: string): number {
  const [r = 0, g = 0, b = 0] = [1, 3, 5].map((i) => {
    const c = Number.parseInt(color.slice(i, i + 2), 16) / 255;
    return c <= 0.03928 ? c / 12.92 : ((c + 0.055) / 1.055) ** 2.4;
  });
  return 0.2126 * r + 0.7152 * g + 0.0722 * b;
}

function contrast(a: string, b: string): number {
  const [low = 0, high = 0] = [luminance(a), luminance(b)].sort((x, y) => x - y);
  return (high + 0.05) / (low + 0.05);
}

test("the approved palette is unchanged", () => {
  expect(light).toMatchObject({
    forest: "#173b32",
    bone: "#e9ddc9",
    terracotta: "#b65a43",
    sage: "#929982",
  });
});

test.each(Object.entries(themes))("text is readable in the %s theme", (_, theme) => {
  const pairs = [
    ["text", "page"],
    ["text-soft", "page"],
    ["warning-text", "page"],
    ["text", "shade"],
    ["mine-text", "mine"],
    ["bone", "forest"],
  ] as const;
  for (const [text, background] of pairs) {
    expect(
      contrast(hex(theme, text), hex(theme, background)),
      `${text} on ${background}`,
    ).toBeGreaterThanOrEqual(4.5);
  }
  // Large button labels, and the edge of a button against the page.
  expect(contrast(hex(theme, "bone"), hex(theme, "terracotta"))).toBeGreaterThanOrEqual(3);
  expect(contrast(hex(theme, "terracotta"), hex(theme, "page"))).toBeGreaterThanOrEqual(3);
  expect(contrast(hex(theme, "edge"), hex(theme, "page"))).toBeGreaterThanOrEqual(3);
});
