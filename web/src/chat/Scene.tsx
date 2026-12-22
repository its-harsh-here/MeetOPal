import type { ReactNode } from "react";
import { Creature } from "../art/creatures";
import { Grove, PaperEdge } from "../art/Grove";
import { useSession } from "../state/session";
import styles from "./chat.module.css";

/** A full-page moment in the grove, with your creature at the edge of the page. */
export function Scene({
  title,
  quiet = false,
  children,
}: {
  title: string;
  quiet?: boolean;
  children: ReactNode;
}) {
  const { identity } = useSession();
  return (
    <div className={styles.scene}>
      <Grove quiet={quiet}>
        <main className={styles.words}>
          <div role="status">
            <h1>{title}</h1>
          </div>
          {children}
        </main>
        <PaperEdge>
          <Creature kind={identity.avatar} cutout className={styles.me} />
        </PaperEdge>
      </Grove>
      <div className={styles.ground} />
    </div>
  );
}
