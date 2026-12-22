import { useCallback, useEffect, useRef, useState } from "react";
import { ApiError, api } from "../state/api";
import type { Identity } from "../state/identity";
import { useLive } from "../state/LiveProvider";
import type { Line } from "../state/live";

type Message = { messageId: string; mine: boolean; text: string; at: string; expiresAt: string };
type Loaded = {
  connection: { id: string; partner: Identity };
  serverTime: string;
  messages: Message[];
};
type ExpiringLine = Line & { expiresAt?: string };

const toLine = (message: Omit<Message, "mine">, mine: boolean): ExpiringLine => ({
  id: message.messageId,
  mine,
  text: message.text,
  at: message.at,
  expiresAt: message.expiresAt,
  status: "sent",
});

/** One connection's messages: loads, receives, sends, and lets each go when its time is up. */
export function useConversation(id: string) {
  const [live, client] = useLive();
  const [partner, setPartner] = useState<Identity>();
  const [lines, setLines] = useState<ExpiringLine[]>([]);
  const [gone, setGone] = useState(false);
  // How far this device's clock is from the server's, which decides when a message expires.
  const offset = useRef(0);

  const load = useCallback(async () => {
    try {
      const loaded = await api<Loaded>("GET", `/connections/${id}/messages`);
      offset.current = Date.parse(loaded.serverTime) - Date.now();
      setPartner(loaded.connection.partner);
      setLines((current) => {
        const stored = loaded.messages.map((m) => toLine(m, m.mine));
        const known = new Set(stored.map((line) => line.id));
        return [...stored, ...current.filter((l) => l.status !== "sent" && !known.has(l.id))];
      });
    } catch (error) {
      if (error instanceof ApiError && error.code === "not_found") setGone(true);
    }
  }, [id]);

  // biome-ignore lint/correctness/useExhaustiveDependencies: these are the reasons to load again
  useEffect(() => {
    load();
  }, [load, live.link, live.homeVersion]);

  useEffect(() => {
    client.viewed(id);
    return client.onConnectionMessage((message) => {
      if (message.connectionId !== id) return false;
      setLines((current) =>
        current.some((line) => line.id === message.messageId)
          ? current
          : [...current, toLine(message, false)],
      );
      return true;
    });
  }, [client, id]);

  useEffect(() => {
    const next = Math.min(
      ...lines.map((l) => (l.expiresAt ? Date.parse(l.expiresAt) : Number.POSITIVE_INFINITY)),
    );
    if (!Number.isFinite(next)) return;
    const expire = () => {
      const now = Date.now() + offset.current;
      setLines((current) =>
        current.filter((line) => !line.expiresAt || Date.parse(line.expiresAt) > now),
      );
    };
    const timer = setTimeout(expire, Math.max(0, next - Date.now() - offset.current));
    return () => clearTimeout(timer);
  }, [lines]);

  const deliver = async (messageId: string, text: string) => {
    const change = (update: Partial<ExpiringLine>) =>
      setLines((all) => all.map((line) => (line.id === messageId ? { ...line, ...update } : line)));
    try {
      const stored = await api<Message>("POST", `/connections/${id}/messages`, {
        clientMessageId: messageId,
        text,
      });
      change(toLine(stored, true));
    } catch (error) {
      const code = error instanceof ApiError ? error.code : "internal";
      if (code === "not_found") setGone(true);
      change({ status: "failed", reason: code });
    }
  };

  const say = (text: string) => {
    const messageId = crypto.randomUUID();
    setLines((all) => [...all, { id: messageId, mine: true, text, status: "sending" }]);
    deliver(messageId, text);
  };

  const retry = (messageId: string) => {
    const line = lines.find((l) => l.id === messageId);
    if (!line) return;
    setLines((all) => all.map((l) => (l.id === messageId ? { ...l, status: "sending" } : l)));
    deliver(messageId, line.text);
  };

  return { partner, lines, gone, say, retry };
}
