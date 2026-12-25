import {
  createContext,
  type ReactNode,
  useContext,
  useEffect,
  useState,
  useSyncExternalStore,
} from "react";
import { foundIn } from "../play/discoveries";
import { keepFound, keepPlant } from "../play/grove";
import { KEEP_FROM, stageOf, turnsIn } from "../play/growth";
import { LiveClient } from "./LiveClient";
import { useSession } from "./session";
import { useAttention } from "./useAttention";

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

  useEffect(() => {
    let before = client.snapshot().chat;
    const stop = client.subscribe(() => {
      const { chat } = client.snapshot();
      if (chat && chat !== before) keepFound(foundIn(chat));
      const over = before && !before.ended && (chat?.id !== before.id || chat?.ended);
      if (before && over) {
        const stage = stageOf(turnsIn(before.lines));
        if (stage >= KEEP_FROM) keepPlant(before.partner.avatar, stage);
      }
      before = chat;
    });
    return () => {
      stop();
    };
  }, [client]);

  useAttention(client);

  return <Context value={client}>{children}</Context>;
}

export function useLive() {
  const client = useContext(Context);
  if (!client) throw new Error("LiveProvider is missing");
  return [useSyncExternalStore(client.subscribe, client.snapshot), client] as const;
}
