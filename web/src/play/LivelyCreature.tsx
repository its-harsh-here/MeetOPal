import { useRef, useState } from "react";
import { Creature } from "../art/creatures";
import styles from "./play.module.css";
import { useReducedMotion } from "./useReducedMotion";

type Frames = Keyframe[];

const TRICKS: { frames: Frames; duration: number }[] = [
  {
    duration: 620,
    frames: [
      { transform: "none" },
      { transform: "scale(1.12, 0.82)", offset: 0.18 },
      { transform: "translateY(-30%) scale(0.94, 1.07)", offset: 0.5 },
      { transform: "scale(1.08, 0.9)", offset: 0.84 },
      { transform: "none" },
    ],
  },
  {
    duration: 720,
    frames: [
      { transform: "none" },
      { transform: "translateY(-24%) rotate(180deg)", offset: 0.5 },
      { transform: "rotate(360deg)" },
    ],
  },
  {
    duration: 640,
    frames: [
      { transform: "none" },
      { transform: "rotate(-14deg)", offset: 0.2 },
      { transform: "rotate(12deg)", offset: 0.45 },
      { transform: "rotate(-7deg)", offset: 0.7 },
      { transform: "none" },
    ],
  },
  {
    duration: 460,
    frames: [
      { transform: "none" },
      { transform: "scale(1.22, 0.68)", offset: 0.35 },
      { transform: "scale(0.92, 1.12)", offset: 0.7 },
      { transform: "none" },
    ],
  },
];

const EASE = "cubic-bezier(0.23, 1, 0.32, 1)";
const BITS = [-70, -35, 0, 35, 70];

/** A creature that does a trick when poked, and throws up a few leaves. */
export function LivelyCreature({
  kind,
  name,
  className,
}: {
  kind: string;
  name: string;
  className?: string | undefined;
}) {
  const button = useRef<HTMLButtonElement>(null);
  const [pokes, setPokes] = useState(0);
  const still = useReducedMotion();

  const poke = () => {
    setPokes(pokes + 1);
    if (still) return;
    const body = button.current?.firstElementChild;
    const trick = TRICKS[pokes % TRICKS.length];
    // A new poke replaces a trick that is still going, instead of queueing behind it.
    for (const running of body?.getAnimations() ?? []) running.cancel();
    if (trick) body?.animate(trick.frames, { duration: trick.duration, easing: EASE });
    button.current?.querySelectorAll(`.${styles.bit}`).forEach((bit, i) => {
      const angle = ((BITS[i] ?? 0) - 90) * (Math.PI / 180);
      const away = (distance: number) =>
        `translate(${Math.cos(angle) * distance}%, ${Math.sin(angle) * distance}%)`;
      bit.animate(
        [
          { opacity: 1, transform: `translate(-50%, 0) ${away(60)} scale(0.7)` },
          { opacity: 1, transform: `translate(-50%, 0) ${away(330)} rotate(150deg)`, offset: 0.6 },
          { opacity: 0, transform: `translate(-50%, 0) ${away(380)} rotate(220deg)` },
        ],
        { duration: 700, easing: EASE },
      );
    });
  };

  return (
    <button
      ref={button}
      // A new creature hops in.
      key={kind}
      type="button"
      className={`${styles.lively} ${styles.arriving} ${className ?? ""}`}
      aria-label={`Poke ${name}`}
      onClick={poke}
    >
      <Creature kind={kind} cutout />
      {BITS.map((angle, i) => (
        <svg
          key={angle}
          viewBox="0 0 20 20"
          className={styles.bit}
          style={{ opacity: 0 }}
          aria-hidden="true"
        >
          <path
            fill={i % 2 ? "var(--terracotta)" : "var(--sage)"}
            d="M2 18C1 8 8 1 18 2c1 10-6 17-16 16z"
          />
        </svg>
      ))}
    </button>
  );
}
