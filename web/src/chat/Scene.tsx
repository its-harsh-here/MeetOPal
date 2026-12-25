import type { ReactNode } from "react";
import { Grove, PaperEdge } from "../art/Grove";
import { LivelyCreature } from "../play/LivelyCreature";
import { useSession } from "../state/session";
import styles from "./chat.module.css";

/** A full-page moment in the grove, with your creature at the edge of the page. */
export function Scene({
  title,
  quiet = false,
  game,
  children,
}: {
  title: string;
  quiet?: boolean;
  /** Replaces the creature at the edge of the page with one the person can steer. */
  game?: ReactNode;
  children: ReactNode;
}) {
  const { identity } = useSession();
  return (
    <div className={styles.scene}>
      <Grove quiet={quiet}>
        {game}
        <main className={styles.words}>
          <div role="status">
            <h1>{title}</h1>
          </div>
          {children}
        </main>
        <PaperEdge>
          {!game && (
            <LivelyCreature kind={identity.avatar} name={identity.name} className={styles.me} />
          )}
        </PaperEdge>
      </Grove>
      <div className={styles.ground} />
    </div>
  );
}
