/** What the two people have in front of them. The server decides everything on it. */
export const GAMES = {
  QUESTION: { label: "Ask us both something", again: "Another" },
  RATHER: { label: "Would you rather", again: "Another" },
  SNAP: { label: "Fox, frog, bee", again: "Again" },
  TRIO: { label: "Three in a row", again: "Again" },
} as const;

export type Game = keyof typeof GAMES;

export type Table = {
  kind: Game;
  round: number;
  text: string | null;
  options: string[] | null;
  mine: number | null;
  theirs: number | null;
  theyChose: boolean;
  /** 1 for my marks, -1 for theirs, 0 for free squares. */
  board: number[] | null;
  myTurn: boolean | null;
  result: number | null;
  myWins: number;
  theirWins: number;
};

/** In this order each one beats the next, and the last beats the first. */
export const SNAPS = [
  { kind: "fox", name: "Fox", beats: "chases" },
  { kind: "frog", name: "Frog", beats: "eats" },
  { kind: "bee", name: "Bee", beats: "stings" },
] as const;

/** One sentence on where things stand, for the eye and for a screen reader. */
export function standing(table: Table, partner: string): string {
  const { kind, mine, theirs, theyChose, result, myTurn } = table;
  if (kind === "QUESTION") return "Answer in the chat, both of you.";
  if (kind === "RATHER") {
    if (mine !== null && theirs !== null) {
      return mine === theirs
        ? "You both picked the same!"
        : "You disagree. Time to explain yourselves.";
    }
  } else if (result !== null) {
    const how = kind === "SNAP" ? snapped(mine, theirs) : "";
    if (result === 0)
      return kind === "SNAP" ? "Great minds. It’s a draw." : "A draw. Well guarded.";
    return `${how}${result > 0 ? "You win this one!" : `${partner} wins this one.`}`;
  } else if (kind === "TRIO") {
    return myTurn ? "Your turn. You’re the flowers." : `${partner} is thinking.`;
  }
  if (mine !== null) return `Waiting for ${partner} to pick.`;
  return theyChose ? `${partner} has picked. Your turn.` : "Pick in secret.";
}

function snapped(mine: number | null, theirs: number | null): string {
  if (mine === null || theirs === null) return "";
  const [winner, loser] = (theirs - mine + 3) % 3 === 1 ? [mine, theirs] : [theirs, mine];
  const from = SNAPS[winner];
  return from ? `${from.name} ${from.beats} ${SNAPS[loser]?.name.toLowerCase()}. ` : "";
}
