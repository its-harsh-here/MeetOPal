import type { Chat } from "../state/live";
import { stageOf, turnsIn } from "./growth";

/**
 * Small finds, each made once. They mark something two people did together, never how many chats or
 * messages there were.
 */
export const DISCOVERIES = {
  stem: "Kept a conversation going",
  flower: "Grew a flower together",
  visitor: "Talked so long that a butterfly came",
  same: "Picked the same thing",
  differ: "Disagreed, and stayed",
  draw: "Played to a draw",
  laugh: "Made someone laugh",
  heart: "Said something lovely",
  fireflies: "Caught 25 fireflies in one go",
} as const;

export type Discovery = keyof typeof DISCOVERIES;
export const isDiscovery = (value: unknown): value is Discovery =>
  typeof value === "string" && Object.hasOwn(DISCOVERIES, value);

export function foundIn({ lines, table }: Pick<Chat, "lines" | "table">): Discovery[] {
  const found: Discovery[] = [];
  const stage = stageOf(turnsIn(lines));
  if (stage >= 2) found.push("stem");
  if (stage >= 4) found.push("flower");
  if (stage >= 5) found.push("visitor");
  if (table?.kind === "RATHER" && table.mine !== null && table.theirs !== null) {
    found.push(table.mine === table.theirs ? "same" : "differ");
  }
  if (table?.result === 0) found.push("draw");
  if (lines.some((line) => line.mine && line.theirReaction === "LAUGH")) found.push("laugh");
  if (lines.some((line) => line.mine && line.theirReaction === "HEART")) found.push("heart");
  return found;
}
