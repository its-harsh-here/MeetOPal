import {
  createContext,
  type ReactNode,
  useCallback,
  useContext,
  useEffect,
  useMemo,
  useState,
} from "react";
import { api } from "./api";
import { type Identity, randomIdentity } from "./identity";

type Session = { identity: Identity; state: "idle" | "waiting" | "chatting" };
type Status = "loading" | "new" | "known" | "unavailable";

type SessionContext = {
  status: Status;
  /** Who this person is, or will be once they press Start. */
  identity: Identity;
  /** Saves at once for a known person; only remembered in this tab for a new one. */
  choose: (identity: Identity) => Promise<void>;
  start: () => Promise<void>;
  retry: () => void;
  forget: () => void;
};

const Context = createContext<SessionContext | null>(null);

export function SessionProvider({ children }: { children: ReactNode }) {
  const [status, setStatus] = useState<Status>("loading");
  const [identity, setIdentity] = useState<Identity>(randomIdentity);

  const load = useCallback(() => {
    api<Session | undefined>("GET", "/session").then(
      (session) => {
        if (session) setIdentity(session.identity);
        setStatus(session ? "known" : "new");
      },
      () => setStatus("unavailable"),
    );
  }, []);
  useEffect(load, [load]);

  const choose = useCallback(
    async (next: Identity) => {
      if (status === "known") await api("PUT", "/session/identity", next);
      setIdentity(next);
    },
    [status],
  );

  const start = useCallback(async () => {
    if (status === "known") return;
    const session = await api<Session>("POST", "/session", identity);
    setIdentity(session.identity);
    setStatus("known");
  }, [status, identity]);

  const forget = useCallback(() => setStatus("new"), []);

  const value = useMemo(
    () => ({ status, identity, choose, start, retry: load, forget }),
    [status, identity, choose, start, load, forget],
  );
  return <Context value={value}>{children}</Context>;
}

export function useSession(): SessionContext {
  const value = useContext(Context);
  if (!value) throw new Error("SessionProvider is missing");
  return value;
}
