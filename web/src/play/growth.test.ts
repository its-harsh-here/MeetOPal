import { expect, test } from "vitest";
import { stageOf, turnsIn } from "./growth";

const talk = (pattern: string) =>
  [...pattern].map((who) => ({ mine: who === "m", status: "sent" as const }));

test("only taking turns makes the plant grow", () => {
  expect(turnsIn(talk("m"))).toBe(0);
  expect(turnsIn(talk("mmmmmmmmmmmmmmmmmmmm"))).toBe(0);
  expect(turnsIn(talk("mtmt"))).toBe(3);
  expect(turnsIn(talk("mmttmm"))).toBe(2);
  expect(turnsIn([...talk("m"), { mine: false, status: "failed" }])).toBe(0);
});

test("stages begin exactly at their number of turns", () => {
  expect([0, 1, 2, 5, 6, 12, 19, 20, 34, 500].map(stageOf)).toEqual([0, 0, 1, 1, 2, 3, 3, 4, 5, 5]);
});
