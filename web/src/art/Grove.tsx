import type { ReactNode } from "react";
import { Stranger } from "../play/Stranger";
import styles from "./grove.module.css";
import { Blades, BroadLeaf, Frond } from "./leaves";

/** The dark undergrowth. The eyes stand for the stranger; `quiet` hides them. */
export function Grove({ children, quiet = false }: { children: ReactNode; quiet?: boolean }) {
  return (
    <div className={styles.grove}>
      <div className={styles.plants} aria-hidden="true">
        <BroadLeaf className={styles.back} />
        <BroadLeaf className={styles.side} />
        <Frond className={styles.frond} />
        <Blades className={styles.blades} />
        {!quiet && <Stranger />}
      </div>
      {children}
    </div>
  );
}

/** The torn top edge of the page. Whatever stands on it goes in `children`. */
export function PaperEdge({ children }: { children?: ReactNode }) {
  return (
    <div className={styles.edge}>
      {children}
      <svg
        className={styles.torn}
        viewBox="0 0 1200 48"
        preserveAspectRatio="none"
        aria-hidden="true"
      >
        <path
          fill="var(--page)"
          d="M0 50V22c70-9 128 6 206-2 92-10 150-16 240-6 84 9 150 13 236 1 96-13 170-9 262 2 92 11 172-10 256 3v30z"
        />
      </svg>
    </div>
  );
}
