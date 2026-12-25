import { useEffect, useRef, useState } from "react";
import { Creature } from "../art/creatures";
import type { Identity } from "../state/identity";
import type { Acted } from "../state/live";
import { STAGES } from "./growth";
import { MOVES, type Move } from "./moves";
import { Plant } from "./Plant";
import styles from "./play.module.css";

/** Matches the length of the `say` animation, and ends it where there is none. */
const SAY_FOR = 1_700;

function Actor({
  who,
  side,
  acted,
  onPoke,
}: {
  who: Identity;
  side: "left" | "right";
  acted: Acted | undefined;
  onPoke?: (() => void) | undefined;
}) {
  const [talking, setTalking] = useState(false);
  useEffect(() => {
    if (!acted) return;
    setTalking(true);
    const timer = setTimeout(() => setTalking(false), SAY_FOR);
    return () => clearTimeout(timer);
  }, [acted]);

  // The changing key starts a move again even when it is the same one.
  const body = (
    <div
      key={`move-${acted?.count ?? 0}`}
      className={`${styles.move} ${acted ? styles[acted.move] : ""}`}
    >
      <Creature kind={who.avatar} cutout />
    </div>
  );
  return (
    <div className={`${styles.actor} ${styles[side]}`}>
      {acted && talking && (
        <span key={`says-${acted.count}`} className={styles.says} aria-hidden="true">
          {side === "left" && acted.move === "BOOP" ? "boop!" : MOVES[acted.move].says}
        </span>
      )}
      {onPoke ? (
        <button
          type="button"
          className={styles.lively}
          style={{ width: "100%" }}
          aria-label={`Boop ${who.name}`}
          onClick={onPoke}
        >
          {body}
        </button>
      ) : (
        body
      )}
    </div>
  );
}

/** Both creatures, and between them the plant that grows while they take turns talking. */
export function Stage({
  me,
  partner,
  mine,
  theirs,
  stage,
  onMove,
}: {
  me: Identity;
  partner: Identity;
  mine: Acted | undefined;
  theirs: Acted | undefined;
  stage: number;
  onMove?: ((move: Move) => void) | undefined;
}) {
  const [news, setNews] = useState("");
  const before = useRef(stage);
  useEffect(() => {
    if (stage > before.current) setNews(`Your plant has grown into ${STAGES[stage]?.name}.`);
    before.current = stage;
  }, [stage]);

  return (
    <section className={styles.stage} aria-label="The two of you">
      <Actor who={me} side="left" acted={mine} />
      <div>
        <Plant stage={stage} className={styles.plant} />
      </div>
      <Actor who={partner} side="right" acted={theirs} onPoke={onMove && (() => onMove("BOOP"))} />
      <p className="visually-hidden" aria-live="polite">
        {news}
      </p>
      <p className="visually-hidden" aria-live="polite">
        {theirs ? `${partner.name} ${MOVES[theirs.move].says}` : ""}
      </p>
    </section>
  );
}
