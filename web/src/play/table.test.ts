import { expect, test } from "vitest";
import { foundIn } from "./discoveries";
import { standing, type Table } from "./table";

const table = (change: Partial<Table>): Table => ({
  kind: "SNAP",
  round: 1,
  text: null,
  options: null,
  mine: null,
  theirs: null,
  theyChose: false,
  board: null,
  myTurn: null,
  result: null,
  myWins: 0,
  theirWins: 0,
  ...change,
});

test.each([
  [0, 1, 1, "Fox chases frog. You win this one!"],
  [1, 2, 1, "Frog eats bee. You win this one!"],
  [2, 0, 1, "Bee stings fox. You win this one!"],
  [1, 0, -1, "Fox chases frog. Zed wins this one."],
  [0, 2, -1, "Bee stings fox. Zed wins this one."],
  [1, 1, 0, "Great minds. It’s a draw."],
])("fox, frog, bee: %i against %i", (mine, theirs, result, sentence) => {
  expect(standing(table({ mine, theirs, theyChose: true, result }), "Zed")).toBe(sentence);
});

test("a hidden choice is not given away", () => {
  expect(standing(table({}), "Zed")).toBe("Pick in secret.");
  expect(standing(table({ theyChose: true }), "Zed")).toBe("Zed has picked. Your turn.");
  expect(standing(table({ mine: 1 }), "Zed")).toBe("Waiting for Zed to pick.");
});

test("finds come from what two people did, not from how much one of them wrote", () => {
  const line = (mine: boolean, i: number) =>
    ({ id: `${i}`, mine, text: "x", status: "sent" }) as const;
  const alone = Array.from({ length: 60 }, (_, i) => line(true, i));
  expect(foundIn({ lines: alone })).toEqual([]);
  const together = Array.from({ length: 8 }, (_, i) => line(i % 2 === 0, i));
  expect(foundIn({ lines: together })).toEqual(["stem"]);
  expect(foundIn({ lines: [{ ...line(true, 1), theirReaction: "LAUGH" }] })).toEqual(["laugh"]);
  expect(foundIn({ lines: [{ ...line(false, 1), myReaction: "LAUGH" }] })).toEqual([]);
  const half = table({ kind: "RATHER", mine: 1, theyChose: true });
  expect(foundIn({ lines: [], table: half })).toEqual([]);
  expect(foundIn({ lines: [], table: { ...half, theirs: 0 } })).toEqual(["differ"]);
});
