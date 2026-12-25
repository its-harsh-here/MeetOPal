import styles from "./play.module.css";

const PETALS = [0, 60, 120, 180, 240, 300];

/** The plant two people grow by talking. Parts appear one stage at a time. */
export function Plant({ stage, className }: { stage: number; className?: string | undefined }) {
  const from = (needed: number) => (stage >= needed ? styles.grown : styles.hidden);
  return (
    <svg viewBox="0 0 120 150" className={className} aria-hidden="true">
      <path
        fill="var(--ink)"
        stroke="var(--bone)"
        strokeWidth="3"
        d="M22 142c8-11 22-15 38-15s31 4 39 14c-22 8-56 8-77 1z"
      />
      <g className={stage === 0 ? styles.grown : styles.hidden}>
        <path
          fill="var(--terracotta)"
          stroke="var(--ink)"
          strokeWidth="3.5"
          d="M50 128c0-9 5-15 11-15s11 6 10 15c-6 4-15 4-21 0z"
        />
      </g>
      <g className={from(1)}>
        <path
          fill="none"
          stroke="var(--leaf-line)"
          strokeWidth="6"
          strokeLinecap="round"
          d={stage >= 2 ? "M60 130C56 104 66 84 60 52" : "M60 130c-1-10 2-18 0-30"}
        />
        <path
          fill="var(--sage)"
          stroke="var(--ink)"
          strokeWidth="3"
          d={
            stage >= 2
              ? "M60 112c-8-15-24-18-37-11 7 14 23 19 37 11z"
              : "M60 101c-6-11-17-13-27-8 5 10 16 14 27 8zM60 101c6-12 17-15 28-9-6 11-17 15-28 9z"
          }
        />
      </g>
      <g className={from(2)}>
        <path
          fill="var(--sage)"
          stroke="var(--ink)"
          strokeWidth="3"
          d="M61 96c7-15 22-20 37-14-6 15-22 22-37 14zM62 78c-8-12-21-15-33-9 6 13 20 17 33 9z"
        />
      </g>
      <g className={stage === 3 ? styles.grown : styles.hidden}>
        <path
          fill="var(--terracotta)"
          stroke="var(--ink)"
          strokeWidth="3.5"
          d="M47 48c-1-14 6-24 14-28 8 5 14 15 12 28-6 8-20 8-26 0z"
        />
      </g>
      <g className={from(4)}>
        {PETALS.map((turn) => (
          <path
            key={turn}
            transform={`rotate(${turn + 8} 60 40)`}
            fill="var(--terracotta)"
            stroke="var(--ink)"
            strokeWidth="3"
            d="M60 34c-11-6-13-20-1-27 13 6 13 20 1 27z"
          />
        ))}
        <circle cx="60" cy="40" r="10" fill="var(--bone)" stroke="var(--ink)" strokeWidth="3.5" />
      </g>
      <g className={from(5)}>
        <path
          fill="var(--bone)"
          stroke="var(--ink)"
          strokeWidth="3"
          d="M97 26c-5-11-15-12-17-4s6 12 17 8zM97 28c7-10 17-10 18-2s-8 12-18 7z"
        />
        <path stroke="var(--ink)" strokeWidth="4" strokeLinecap="round" d="M97 22v14" />
      </g>
    </svg>
  );
}
