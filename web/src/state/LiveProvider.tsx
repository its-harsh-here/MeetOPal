import {
  createContext,
  type ReactNode,
  useContext,
  useEffect,
  useState,
  useSyncExternalStore,
} from "react";
import { LiveClient } from "./LiveClient";
import { useSession } from "./session";

const Context = createContext<LiveClient | null>(null);

function socketUrl() {
  const url = new URL("/ws", location.href);
  url.protocol = url.protocol === "https:" ? "wss:" : "ws:";
  return url.href;
}

/** Connects while this browser has a session. */
export function LiveProvider({ children }: { children: ReactNode }) {
  const { status } = useSession();
  const [client] = useState(() => new LiveClient(socketUrl()));

  useEffect(() => {
    if (status !== "known") return;
    client.connect();
    const check = () => {
      if (document.visibilityState === "visible") client.check();
    };
    document.addEventListener("visibilitychange", check);
    window.addEventListener("online", check);
    return () => {
      document.removeEventListener("visibilitychange", check);
      window.removeEventListener("online", check);
      client.disconnect();
    };
  }, [status, client]);

  return <Context value={client}>{children}</Context>;
}

export function useLive() {
  const client = useContext(Context);
  if (!client) throw new Error("LiveProvider is missing");
  return [useSyncExternalStore(client.subscribe, client.snapshot), client] as const;
}
