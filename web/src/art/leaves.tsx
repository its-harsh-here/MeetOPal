import type { CSSProperties } from "react";

/* Undergrowth. Each plant grows upward from the bottom centre of its sheet. */

type PlantProps = { className?: string | undefined; style?: CSSProperties };

/** A broad, split leaf. Colours come from `--leaf` and `--vein`. */
export function BroadLeaf({ className, style }: PlantProps) {
  return (
    <svg viewBox="0 0 240 320" className={className} style={style} aria-hidden="true">
      <path
        fill="var(--leaf)"
        d="M118 318c-4-24-6-46-6-66-26 8-54-2-74-24l44-8c-28-6-52-24-62-52l54 12c-28-14-46-40-46-70 18 14 36 24 56 30-20-22-26-52-16-86 10 18 22 34 38 46-4-34 2-66 22-96 14 32 18 64 10 98 18-12 32-26 44-44 6 34-4 62-24 82 20-6 38-14 56-28-2 32-20 56-48 68l52-8c-12 28-34 44-62 48l42 10c-22 20-46 28-72 20 0 22 2 44 6 66z"
      />
      <path
        fill="none"
        stroke="var(--vein)"
        strokeWidth="4"
        strokeLinecap="round"
        d="M124 314c-6-70-8-150 2-272M122 232c-22 0-40-6-56-18M122 232c20-2 38-8 52-20M120 178c-26-2-46-12-62-26M122 176c24-4 44-14 58-28M120 122c-18-6-32-16-42-30M124 120c16-8 28-18 36-32"
      />
    </svg>
  );
}

const FRONDS = Array.from({ length: 11 }, (_, i) => i);

/** A fern frond, bending to the right. */
export function Frond({ className, style }: PlantProps) {
  return (
    <svg viewBox="0 0 220 340" className={className} style={style} aria-hidden="true">
      <path
        fill="none"
        stroke="var(--leaf)"
        strokeWidth="7"
        strokeLinecap="round"
        d="M96 338C84 230 96 110 172 24"
      />
      {FRONDS.map((i) => {
        const t = i / 10;
        const x = 92 + 4 * t + 78 * t * t;
        const y = 292 - 262 * t;
        const size = 78 - 58 * t + (i % 3) * 3;
        const turn = 14 + t * 26;
        return (
          <g key={i} transform={`translate(${x} ${y}) rotate(${turn})`} fill="var(--leaf)">
            <path
              d={`M0 0c${-size * 0.3} ${-size * 0.34} ${-size * 0.8} ${-size * 0.3} ${-size} ${-size * 0.06}c${size * 0.3} ${size * 0.26} ${size * 0.74} ${size * 0.24} ${size} ${size * 0.06}z`}
            />
            <path
              d={`M0 0c${size * 0.26} ${-size * 0.36} ${size * 0.7} ${-size * 0.4} ${size * 0.94} ${-size * 0.2}c${-size * 0.24} ${size * 0.3} ${-size * 0.66} ${size * 0.32} ${-size * 0.94} ${size * 0.2}z`}
            />
          </g>
        );
      })}
    </svg>
  );
}

/** A tuft of long blades. */
export function Blades({ className, style }: PlantProps) {
  return (
    <svg viewBox="0 0 220 260" className={className} style={style} aria-hidden="true">
      <path
        fill="var(--leaf)"
        d="M92 260C80 190 52 130 8 92c50 18 84 60 98 118C100 142 96 74 74 14c36 46 52 110 52 178 8-54 30-104 74-138-26 46-44 96-48 146 12-28 30-50 56-62-30 34-46 76-50 122z"
      />
    </svg>
  );
}

/** Somebody you cannot see yet. */
export function EyesInTheDark({ className }: { className?: string | undefined }) {
  return (
    <svg viewBox="0 0 120 60" className={className} aria-hidden="true">
      <g fill="var(--bone)">
        <path d="M8 31c2-14 12-24 24-23s21 11 20 24-11 21-23 20S6 43 8 31zM68 32c1-14 11-24 23-23s21 12 20 24-12 21-23 20-21-9-20-21z" />
      </g>
      <g data-pupils>
        <g fill="var(--ink)">
          <ellipse cx="23" cy="38" rx="11" ry="12.5" />
          <ellipse cx="82" cy="39" rx="11" ry="12.5" />
        </g>
        <g fill="var(--bone)">
          <circle cx="27" cy="32" r="3.4" />
          <circle cx="86" cy="33" r="3.4" />
        </g>
      </g>
    </svg>
  );
}
