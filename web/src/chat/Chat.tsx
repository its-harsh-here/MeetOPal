import { Link } from "react-router";
import { Creature } from "../art/creatures";
import { Grove, PaperEdge } from "../art/Grove";
import { useSession } from "../state/session";
import styles from "./chat.module.css";

export function Chat() {
  const { identity } = useSession();
  return (
    <Grove>
      <main className={styles.waiting}>
        <h1>Nobody to meet yet.</h1>
        <p>You’re all set as {identity.name}. Matching isn’t switched on in this version.</p>
        <p>
          <Link to="/">Back home</Link>
        </p>
      </main>
      <PaperEdge>
        <Creature kind={identity.avatar} cutout className={styles.me} />
      </PaperEdge>
    </Grove>
  );
}
