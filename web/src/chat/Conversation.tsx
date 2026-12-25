import { type ReactNode, useEffect, useRef, useState } from "react";
import { useNavigate } from "react-router";
import { Creature } from "../art/creatures";
import { KEEP_FROM, STAGES, stageOf, turnsIn } from "../play/growth";
import play from "../play/play.module.css";
import { REACTIONS } from "../play/reactions";
import { Stage } from "../play/Stage";
import { TablePanel } from "../play/TablePanel";
import { ReportDialog } from "../safety/ReportDialog";
import { useLive } from "../state/LiveProvider";
import type { Chat, Line } from "../state/live";
import { useSession } from "../state/session";
import ui from "../ui/ui.module.css";
import { Composer } from "./Composer";
import styles from "./chat.module.css";
import { Messages } from "./Messages";
import { useVisibleHeight } from "./useVisibleHeight";

export function Flag() {
  return (
    <svg viewBox="0 0 24 24" width="20" height="20" aria-hidden="true">
      <path
        fill="none"
        stroke="currentColor"
        strokeWidth="2.4"
        strokeLinecap="round"
        strokeLinejoin="round"
        d="M5.4 21.5C5 15 5.2 9 5 3M5 4.2c4-2 7 1.6 13.6-.2-1.4 2.6-1.6 5 .1 8.2-5.700 1.800-9.300-1.500-13.500.3"
      />
    </svg>
  );
}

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

/** True for a moment after each sign of writing. */
function useWriting(signs: number) {
  const [writing, setWriting] = useState(false);
  useEffect(() => {
    setWriting(signs > 0);
    if (signs === 0) return;
    const timer = setTimeout(() => setWriting(false), 4_000);
    return () => clearTimeout(timer);
  }, [signs]);
  return writing;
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
  const writing = useWriting(chat.writing) && live.link === "open";
  const { partner } = chat;
  const { identity } = useSession();
  const stage = stageOf(turnsIn(chat.lines));
  const [reporting, setReporting] = useState(false);
  const [hasText, setHasText] = useState(true);

  // Words are held for a short time after the end. The dialog must not promise more.
  const reportUntil = chat.ended?.reportUntil;
  useEffect(() => {
    if (!reportUntil) return;
    const left = Date.parse(reportUntil) - Date.now();
    const timer = setTimeout(() => setHasText(false), Math.max(0, left));
    return () => clearTimeout(timer);
  }, [reportUntil]);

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
              // A sign of writing comes and goes too often to be read aloud.
              <>
                <span className={writing ? "visually-hidden" : undefined}>Chatting with you</span>
                {writing && <span aria-hidden="true">Writing…</span>}
              </>
            )}
          </p>
        </div>
        <button
          type="button"
          className={`${ui.plain} ${styles.flag}`}
          aria-label={`Report or block ${partner.name}`}
          onClick={() => setReporting(true)}
        >
          <Flag />
          <span>Report</span>
        </button>
        {!chat.ended && (
          <button type="button" className={ui.plain} aria-label="End chat" onClick={client.end}>
            End
            <span className={styles.wide}> chat</span>
          </button>
        )}
      </header>

      {!chat.ended && chat.lines.length === 0 && !chat.gap && (
        <div className={play.curtain} aria-hidden="true">
          <div />
          <div />
        </div>
      )}
      <Stage
        me={identity}
        partner={partner}
        mine={chat.myMove}
        theirs={chat.theirMove}
        writing={writing}
        stage={stage}
        small={Boolean(chat.table)}
        onMove={chat.ended ? undefined : client.move}
      />
      {chat.table && (
        <TablePanel
          table={chat.table}
          partner={partner.name}
          onPlay={client.playGame}
          onStart={client.startGame}
          onClear={client.clearTable}
        />
      )}
      <main className={styles.middle}>
        <Messages
          chat={chat}
          onRetry={client.retry}
          onReact={chat.ended ? undefined : client.react}
          empty={`You found ${partner.name}! Say hi.`}
          opener={
            !chat.table &&
            !chat.ended && (
              <button
                type="button"
                className={ui.plain}
                onClick={() => client.startGame("QUESTION")}
              >
                Ask us both something
              </button>
            )
          }
        />
        {chat.ended ? (
          <After>
            <p>
              {stage >= KEEP_FROM && (
                <strong>You grew {STAGES[stage]?.name} together. It’s in your grove now. </strong>
              )}
              {chat.lines.length > 0
                ? "Messages disappear when you leave this page, but you can ask to stay in touch from home."
                : "Your chat has ended."}
            </p>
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
          <Composer
            onSay={client.say}
            onSkip={client.skip}
            onMove={client.move}
            onGame={client.startGame}
            onWriting={client.writing}
            partner={partner.name}
          />
        )}
      </main>
      <div className="visually-hidden" aria-live="polite">
        {announcement}
      </div>
      <div className="visually-hidden" aria-live="polite">
        {chat.reacted && (
          <span key={chat.reacted.count}>
            {partner.name} reacted: {REACTIONS[chat.reacted.reaction]}
          </span>
        )}
      </div>
      {reporting && (
        <ReportDialog
          target={{ kind: "CHAT", id: chat.id }}
          name={partner.name}
          hasText={hasText}
          onClose={() => setReporting(false)}
          onDone={() => setReporting(false)}
        />
      )}
    </div>
  );
}
