import { useEffect, useRef, useState } from "react";
import { Creature } from "../art/creatures";
import styles from "../art/grove.module.css";
import { EyesInTheDark } from "../art/leaves";
import { AVATARS } from "../state/identity";
import { useReducedMotion } from "./useReducedMotion";

/** Where the eyes can look out from, as percentages of the grove. */
const HIDING_PLACES = [
  { right: 25.5, bottom: 62 },
  { right: 9, bottom: 44 },
  { right: 40, bottom: 58 },
  { right: 13, bottom: 26 },
];
const SMALL_PLACES = [
  { right: 23, bottom: 25 },
  { right: 6, bottom: 34 },
  { right: 40, bottom: 21 },
  { right: 9, bottom: 17 },
];
const FINDS = 3;

/**
 * Somebody in the undergrowth. They watch the pointer, and hide somewhere else when poked. Poked
 * often enough, they come out to say hi. A small extra for people who try it: nothing depends on
 * it, so it stays out of the way of keyboards and screen readers.
 */
export function Stranger() {
  const box = useRef<HTMLDivElement>(null);
  const [place, setPlace] = useState(0);
  const [found, setFound] = useState(0);
  const [hiding, setHiding] = useState(false);
  const still = useReducedMotion();
  const [visitor] = useState(() => AVATARS[Math.floor(Math.random() * AVATARS.length)] ?? "frog");
  const out = found >= FINDS;

  // Look at the pointer, a little behind it, as eyes do.
  useEffect(() => {
    if (still) return;
    const pupils = box.current?.querySelector<SVGGElement>("[data-pupils]");
    if (!pupils) return;
    let target = { x: 0, y: 0 };
    let now = { x: 0, y: 0 };
    let frame = 0;
    const settle = () => {
      now = { x: now.x + (target.x - now.x) * 0.16, y: now.y + (target.y - now.y) * 0.16 };
      pupils.setAttribute("transform", `translate(${now.x.toFixed(2)} ${now.y.toFixed(2)})`);
      const close = Math.abs(target.x - now.x) + Math.abs(target.y - now.y) < 0.05;
      frame = close ? 0 : requestAnimationFrame(settle);
    };
    const look = (event: PointerEvent) => {
      const eyes = box.current?.getBoundingClientRect();
      if (!eyes) return;
      const dx = event.clientX - (eyes.left + eyes.width / 2);
      const dy = event.clientY - (eyes.top + eyes.height / 2);
      const distance = Math.hypot(dx, dy) || 1;
      // The drawing already looks down to the left, at the creature. Shift from there.
      target = { x: (dx / distance) * 8 + 4, y: (dy / distance) * 7 - 5 };
      if (!frame) frame = requestAnimationFrame(settle);
    };
    window.addEventListener("pointermove", look, { passive: true });
    window.addEventListener("pointerdown", look, { passive: true });
    return () => {
      cancelAnimationFrame(frame);
      window.removeEventListener("pointermove", look);
      window.removeEventListener("pointerdown", look);
    };
  }, [still]);

  useEffect(() => {
    const element = box.current;
    if (!element) return;
    let timer: ReturnType<typeof setTimeout>;
    const poked = () => {
      setHiding(true);
      timer = setTimeout(() => {
        setPlace((at) => (at + 1) % HIDING_PLACES.length);
        setFound((times) => (times >= FINDS ? 0 : times + 1));
        setHiding(false);
      }, 260);
    };
    element.addEventListener("click", poked);
    return () => {
      clearTimeout(timer);
      element.removeEventListener("click", poked);
    };
  }, []);

  const wide = HIDING_PLACES[place];
  const small = SMALL_PLACES[place];
  return (
    <div
      ref={box}
      className={styles.eyes}
      data-hiding={hiding}
      data-out={out}
      style={{
        "--right": `${wide?.right}%`,
        "--bottom": `${wide?.bottom}%`,
        "--small-right": `${small?.right}%`,
        "--small-bottom": `${small?.bottom}%`,
      }}
    >
      <EyesInTheDark />
      {out && (
        <div className={styles.visitor}>
          <span>You found me!</span>
          <Creature kind={visitor} cutout />
        </div>
      )}
    </div>
  );
}
