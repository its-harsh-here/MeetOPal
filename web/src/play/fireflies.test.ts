import { expect, test } from "vitest";
import { type Game, newGame, step, worth } from "./fireflies";

const steady = () => 0.5;
const above = (x: number): Game => ({
  ...newGame(),
  untilNext: 99,
  flies: [{ x, y: 0.83, phase: 0, speed: 0.3, golden: false }],
});
const play = (game: Game, creature: number, seconds: number) => {
  let next = game;
  for (let t = 0; t < seconds; t += 0.05) next = step(next, 0.05, creature, 0.08, steady);
  return next;
};

test("a firefly is caught only by a creature underneath it", () => {
  expect(play(above(0.3), 0.3, 0.5)).toMatchObject({ score: 1, run: 1, flies: [] });
  expect(play({ ...above(0.3), run: 3 }, 0.8, 1.5)).toMatchObject({ score: 0, run: 0, flies: [] });
});

test("a run makes catches worth more", () => {
  expect([0, 4, 5, 10].map((run) => worth(run, false))).toEqual([1, 1, 2, 3]);
  expect(worth(5, true)).toBe(10);
});

test("new fireflies keep coming, and a long pause does not skip ahead", () => {
  expect(play(newGame(), 0.5, 3).flies.length).toBeGreaterThan(1);
  const game = above(0.3);
  expect(step(game, 60, 0.9, 0.08, steady).flies).toHaveLength(1);
});
