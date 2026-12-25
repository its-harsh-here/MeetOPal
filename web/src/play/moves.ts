/** What a creature can act out. The server accepts only these. */
export const MOVES = {
  WAVE: { label: "Wave", says: "waves" },
  LAUGH: { label: "Laugh", says: "laughs" },
  DANCE: { label: "Dance", says: "dances" },
  JUMP: { label: "Jump", says: "jumps for joy" },
  SPIN: { label: "Spin", says: "spins around" },
  BOOP: { label: "Boop", says: "boops you" },
} as const;

export type Move = keyof typeof MOVES;
export const isMove = (value: string): value is Move => value in MOVES;
