import { useEffect, useState } from "react";
import { api } from "../state/api";
import styles from "./home.module.css";

const REFRESH = 30_000;

/** How many people are here, when the server says the number means something. */
export function Presence() {
  const [count, setCount] = useState<number>();
  useEffect(() => {
    const load = () => {
      if (document.visibilityState === "hidden") return;
      api<{ shown: boolean; count: number }>("GET", "/presence").then(
        (presence) => setCount(presence.shown ? presence.count : undefined),
        () => setCount(undefined),
      );
    };
    load();
    const timer = setInterval(load, REFRESH);
    return () => clearInterval(timer);
  }, []);
  if (count === undefined) return null;
  return <p className={styles.presence}>{count} people are here now</p>;
}
