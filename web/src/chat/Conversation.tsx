import { type ReactNode, useEffect, useRef, useState } from "react";
import { useNavigate } from "react-router";
import { Creature } from "../art/creatures";
import { useLive } from "../state/LiveProvider";
import type { Chat, Line } from "../state/live";
import ui from "../ui/ui.module.css";
import { Composer } from "./Composer";
import styles from "./chat.module.css";
import { Messages } from "./Messages";
import { useVisibleHeight } from "./useVisibleHeight";

function secondsUntil(time: string) {
  return Math.max(0, Math.ceil((Date.parse(time) - Date.now()) / 1000));
}

function Countdown({ until }: { until: string }) {
  const [left, setLeft] = useState(() => secondsUntil(until));
  useEffect(() => {
    const timer = setInterval(() => setLeft(secondsUntil(until)), 1000);
    return () => clearInterval(timer);
  }, [until]);
  return <span aria-hidden="true"> {left} s</span>;
}

/** Speaks each new line once. Lines repeated after a reconnect stay silent. */
function useAnnouncement(chat: Chat) {
  const last: Line | undefined = chat.lines.at(-1);
  const spoken = useRef(last?.id);
  const [text, setText] = useState("");
  useEffect(() => {
    if (!last || last.id === spoken.current) return;
    spoken.current = last.id;
    if (!last.mine && !chat.replaying) setText(`${chat.partner.name}: ${last.text}`);
  }, [last, chat.replaying, chat.partner.name]);
  return text;
}

/**
 * Takes keyboard focus if the message field had it, but never puts it on a button: the person may
 * be about to press Enter to send.
 */
function After({ children }: { children: ReactNode }) {
  const ref = useRef<HTMLElement>(null);
  useEffect(() => {
    if (document.activeElement === document.body) ref.current?.focus();
  }, []);
  return (
    <section ref={ref} tabIndex={-1} className={styles.after} aria-label="What next">
      {children}
    </section>
  );
}

export function Conversation({ chat }: { chat: Chat }) {
  const [live, client] = useLive();
  const navigate = useNavigate();
  const announcement = useAnnouncement(chat);
  const height = useVisibleHeight();
  const { partner } = chat;

  return (
    <div className={styles.conversation} style={{ height }}>
      <header className={styles.bar}>
        <Creature kind={partner.avatar} cutout className={styles.face} />
        <div className={styles.who}>
          <h1>{partner.name}</h1>
          <p role="status">
            {chat.ended ? (
              "This chat has ended"
            ) : live.link !== "open" ? (
              "You’re offline. Reconnecting…"
            ) : chat.partnerAway ? (
              <>
                Lost connection. Waiting for them…
                <Countdown until={chat.partnerAway} />
              </>
            ) : (
              "Chatting with you"
            )}
          </p>
        </div>
        {!chat.ended && (
          <button type="button" className={ui.plain} onClick={client.end}>
            End chat
          </button>
        )}
      </header>

      <main className={styles.middle}>
        <Messages chat={chat} onRetry={client.retry} />
        {chat.ended ? (
          <After>
            <p>Your chat has ended. Messages disappear when you leave this page.</p>
            <div className={styles.choices}>
              <button type="button" className={ui.primary} onClick={client.join}>
                Find someone new
              </button>
              <button type="button" className={ui.plain} onClick={() => navigate("/")}>
                Go home
              </button>
            </div>
          </After>
        ) : (
          <Composer onSay={client.say} onSkip={client.skip} partner={partner.name} />
        )}
      </main>
      <div className="visually-hidden" aria-live="polite">
        {announcement}
      </div>
    </div>
  );
}
