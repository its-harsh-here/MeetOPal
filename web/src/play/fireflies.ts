/*
 * The waiting game as plain numbers, so that it can be tested without a screen. Positions run from
 * 0 to 1: left to right, and top to ground. Nothing can be lost; a missed firefly only ends a run.
 */

export type Fly = {
  x: number;
  y: number;
  phase: number;
  speed: number;
  golden: boolean;
};
export type Pop = { x: number; y: number; points: number; age: number };
export type Game = {
  flies: Fly[];
  pops: Pop[];
  score: number;
  run: number;
  untilNext: number;
  elapsed: number;
};

export const newGame = (): Game => ({
  flies: [],
  pops: [],
  score: 0,
  run: 0,
  untilNext: 0.4,
  elapsed: 0,
});

const CATCH_FROM = 0.84;
const POP_SECONDS = 0.7;

/** Every fifth catch in a row makes the next ones worth more. */
export const worth = (run: number, golden: boolean) => (golden ? 5 : 1) * (1 + Math.floor(run / 5));

export const swayed = (fly: Fly) => fly.x + Math.sin(fly.phase) * 0.035;

export function step(
  game: Game,
  seconds: number,
  creature: number,
  reach: number,
  random: () => number,
): Game {
  // A tab that was hidden for a while should not jump ahead.
  const dt = Math.min(seconds, 0.05);
  const elapsed = game.elapsed + dt;
  const pace = 1 + Math.min(elapsed / 90, 0.8);
  let { score, run, untilNext } = game;
  untilNext -= dt;
  const flies: Fly[] = [];
  const pops = game.pops
    .map((pop) => ({ ...pop, age: pop.age + dt }))
    .filter((pop) => pop.age < POP_SECONDS);

  for (const fly of game.flies) {
    const moved = { ...fly, y: fly.y + fly.speed * pace * dt, phase: fly.phase + dt * 2.4 };
    if (moved.y >= CATCH_FROM && Math.abs(swayed(moved) - creature) <= reach) {
      const points = worth(run, moved.golden);
      score += points;
      run += 1;
      pops.push({ x: swayed(moved), y: moved.y, points, age: 0 });
    } else if (moved.y > 1.02) {
      run = 0;
    } else {
      flies.push(moved);
    }
  }
  if (untilNext <= 0) {
    flies.push({
      x: 0.08 + random() * 0.84,
      y: -0.05,
      phase: random() * 6,
      speed: 0.17 + random() * 0.12,
      golden: random() < 0.1,
    });
    untilNext = (0.75 + random() * 0.5) / pace;
  }
  return { flies, pops, score, run, untilNext, elapsed };
}
