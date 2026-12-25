import type { Line } from "../state/live";

/**
 * A plant grows when two people take turns, not when one of them writes a lot. So the only way to
 * play is to have a conversation.
 */
export const STAGES = [
  { turns: 0, name: "a seed" },
  { turns: 2, name: "a sprout" },
  { turns: 6, name: "a leafy stem" },
  { turns: 12, name: "a bud" },
  { turns: 20, name: "a flower" },
  { turns: 34, name: "a flower with a visitor" },
] as const;

/** From this stage on, a plant is worth keeping. */
export const KEEP_FROM = 2;

export function turnsIn(lines: Pick<Line, "mine" | "status">[]): number {
  let turns = 0;
  let last: boolean | undefined;
  for (const line of lines) {
    if (line.status !== "sent") continue;
    if (last !== undefined && line.mine !== last) turns++;
    last = line.mine;
  }
  return turns;
}

export function stageOf(turns: number): number {
  return STAGES.findLastIndex((stage) => turns >= stage.turns);
}
