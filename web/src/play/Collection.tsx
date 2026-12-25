import { Creature } from "../art/creatures";
import { AVATARS } from "../state/identity";
import ui from "../ui/ui.module.css";
import { DISCOVERIES, type Discovery } from "./discoveries";
import { clearCollection, useCollection } from "./grove";
import { Plant } from "./Plant";
import styles from "./play.module.css";

/** The plants this person has grown with strangers, along the edge of their page. */
export function Garden() {
  const { plants } = useCollection();
  if (plants.length === 0) return null;
  // The newest twelve fit; keys count from the oldest so that a new plant does not redraw the rest.
  const shown = plants.slice(-12);
  const first = plants.length - shown.length;
  return (
    <div className={styles.garden} aria-hidden="true">
      {shown.map((stage, i) => (
        // biome-ignore lint/suspicious/noArrayIndexKey: plants have no identity but their place
        <Plant key={first + i} stage={stage} />
      ))}
    </div>
  );
}

/** Which kinds of creature this person has had a real conversation with. */
export function FieldGuide({ className }: { className?: string | undefined }) {
  const { met, plants, found } = useCollection();
  if (plants.length === 0 && found.length === 0) return null;
  return (
    <section aria-labelledby="guide" className={className}>
      <h2 id="guide">Your grove</h2>
      <p>
        {plants.length === 0
          ? "No plants"
          : plants.length === 1
            ? "One plant"
            : `${plants.length} plants`}{" "}
        grown, and {met.length} of {AVATARS.length} creatures met. Take turns in a chat to grow
        another.
      </p>
      <ul className={styles.guide}>
        {AVATARS.map((kind) => {
          const known = met.includes(kind);
          return (
            <li key={kind} className={known ? undefined : styles.unknown}>
              <Creature kind={kind} cutout={known} />
              <span className="visually-hidden">{known ? kind : "not met yet"}</span>
            </li>
          );
        })}
      </ul>
      <h3>
        Things you’ve found ({found.length} of {Object.keys(DISCOVERIES).length})
      </h3>
      <ul className={styles.finds}>
        {(Object.keys(DISCOVERIES) as Discovery[]).map((one) =>
          found.includes(one) ? (
            <li key={one}>{DISCOVERIES[one]}</li>
          ) : (
            <li key={one} className={styles.unfound}>
              <span aria-hidden="true">?</span>
              <span className="visually-hidden">Not found yet</span>
            </li>
          ),
        )}
      </ul>
      <button type="button" className={ui.link} onClick={clearCollection}>
        Clear your grove
      </button>
    </section>
  );
}
