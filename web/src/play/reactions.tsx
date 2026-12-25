/** The server accepts only these. */
export const REACTIONS = {
  HEART: "Love",
  LAUGH: "Haha",
  WOW: "Wow",
  SAD: "Aw",
  YES: "Yes",
} as const;

export type Reaction = keyof typeof REACTIONS;

const FACE =
  "M12 2.800c5.800-.3 9.400 3.700 9.200 9.300-.1 5.600-3.900 9.200-9.300 9.100-5.500-.1-9.200-3.700-9.100-9.200C2.900 6.400 6.500 3 12 2.800z";
const EYES = "M8.700 9.200v1.300M15.300 9.200v1.300";
const LINES: Record<Exclude<Reaction, "HEART" | "YES">, string> = {
  LAUGH:
    "M7.400 10.400c.5-1.300 2-1.300 2.500 0M14.100 10.400c.5-1.300 2-1.300 2.500 0M7.300 13.700c1 4.600 8.400 4.600 9.400 0z",
  WOW: `${EYES}M12 14c2.400 0 2.400 4 0 4s-2.400-4 0-4z`,
  SAD: `${EYES}M8.300 16.800c1.700-2.500 5.700-2.500 7.400 0`,
};

export function ReactionMark({ kind, size = 24 }: { kind: Reaction; size?: number }) {
  return (
    <svg viewBox="0 0 24 24" width={size} height={size} aria-hidden="true">
      {kind === "HEART" ? (
        <path
          fill="var(--terracotta)"
          stroke="var(--ink)"
          strokeWidth="1.8"
          strokeLinejoin="round"
          d="M12.200 20.600C6 16.500 2.600 12.700 3 8.700c.5-5 7-6.200 9-1.600 2.300-4.500 8.700-3.200 9 1.700.2 4-3.200 7.800-8.800 11.800z"
        />
      ) : kind === "YES" ? (
        <path
          fill="none"
          stroke="currentColor"
          strokeWidth="3.6"
          strokeLinecap="round"
          strokeLinejoin="round"
          d="M4 13.200c2 1.300 3.700 3.200 5.200 5.700C11.800 13.300 15.300 8.600 20.300 5"
        />
      ) : (
        <>
          <path fill="var(--bone)" stroke="var(--ink)" strokeWidth="1.8" d={FACE} />
          <path
            fill="none"
            stroke="var(--ink)"
            strokeWidth="1.8"
            strokeLinecap="round"
            strokeLinejoin="round"
            d={LINES[kind]}
          />
        </>
      )}
    </svg>
  );
}
