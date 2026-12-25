import { useEffect, useRef, useState } from "react";
import { Creature } from "../art/creatures";
import type { Identity } from "../state/identity";
import type { Acted } from "../state/live";
import { DISCOVERIES } from "./discoveries";
import { useCollection } from "./grove";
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
  writing = false,
  onPoke,
}: {
  who: Identity;
  side: "left" | "right";
  acted: Acted | undefined;
  writing?: boolean;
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
      {writing && !talking && (
        <span className={`${styles.says} ${styles.writing}`} aria-hidden="true">
          <i />
          <i />
          <i />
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

/** Shows each new find for a moment. */
function Found() {
  const { found } = useCollection();
  const [shown, setShown] = useState<string>();
  const before = useRef(found.length);
  useEffect(() => {
    const newest = found.at(-1);
    const more = found.length > before.current;
    before.current = found.length;
    if (more && newest) setShown(DISCOVERIES[newest]);
  }, [found]);
  useEffect(() => {
    if (!shown) return;
    const timer = setTimeout(() => setShown(undefined), 4_500);
    return () => clearTimeout(timer);
  }, [shown]);
  return (
    <div role="status" className={styles.found}>
      {shown && <p>New find: {shown}</p>}
    </div>
  );
}

/** Both creatures, and between them the plant that grows while they take turns talking. */
export function Stage({
  me,
  partner,
  mine,
  theirs,
  writing,
  stage,
  small,
  onMove,
}: {
  me: Identity;
  partner: Identity;
  mine: Acted | undefined;
  theirs: Acted | undefined;
  writing: boolean;
  stage: number;
  /** True when a game needs the room. */
  small: boolean;
  onMove?: ((move: Move) => void) | undefined;
}) {
  const [news, setNews] = useState("");
  const before = useRef(stage);
  useEffect(() => {
    if (stage > before.current) setNews(`Your plant has grown into ${STAGES[stage]?.name}.`);
    before.current = stage;
  }, [stage]);

  return (
    <section className={styles.stage} data-small={small} aria-label="The two of you">
      <Actor who={me} side="left" acted={mine} />
      <div>
        <Plant stage={stage} className={styles.plant} />
      </div>
      <Actor
        who={partner}
        side="right"
        acted={theirs}
        writing={writing}
        onPoke={onMove && (() => onMove("BOOP"))}
      />
      <Found />
      <p className="visually-hidden" aria-live="polite">
        {news}
      </p>
      <p className="visually-hidden" aria-live="polite">
        {theirs ? `${partner.name} ${MOVES[theirs.move].says}` : ""}
      </p>
    </section>
  );
}
