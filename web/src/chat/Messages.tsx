import { type ReactNode, useLayoutEffect, useRef, useState } from "react";
import { Creature } from "../art/creatures";
import type { Reaction } from "../play/reactions";
import type { Chat, Line } from "../state/live";
import ui from "../ui/ui.module.css";
import styles from "./chat.module.css";
import { Reacted, ReactMenu } from "./Reactions";

const REASONS: Record<string, string> = {
  slow_down: "Not sent. You’re writing very fast.",
  too_long: "Not sent. That’s longer than 1,000 characters.",
  empty: "Not sent. There was nothing to show.",
  chat_ended: "Not sent. The chat ended first.",
  offline: "Not sent. You seem to be offline.",
  suspended: "Not sent. You can’t write right now because of reports about this browser.",
};
const RETRYABLE = new Set(["slow_down", "offline", "try_again", "internal"]);

const today = new Intl.DateTimeFormat(undefined, { hour: "numeric", minute: "2-digit" });
const earlier = new Intl.DateTimeFormat(undefined, {
  weekday: "short",
  hour: "numeric",
  minute: "2-digit",
});

/** Names the day only when it is not today. */
export function timeOf(at: string) {
  const time = new Date(at);
  return (time.toDateString() === new Date().toDateString() ? today : earlier).format(time);
}

function Status({ line, last, onRetry }: { line: Line; last: boolean; onRetry: () => void }) {
  if (line.status === "failed") {
    return (
      <p className={styles.failed}>
        {REASONS[line.reason ?? ""] ?? "Not sent."}
        {RETRYABLE.has(line.reason ?? "") && (
          <button type="button" className={ui.link} onClick={onRetry}>
            Send again
          </button>
        )}
      </p>
    );
  }
  if (line.status === "sending") return <p className={styles.time}>Sending…</p>;
  if (!last || !line.at) return null;
  return (
    <p className={styles.time}>
      {line.mine && "Sent "}
      <time dateTime={line.at}>{timeOf(line.at)}</time>
    </p>
  );
}

export function Messages({
  chat: { partner, lines, gap },
  onRetry,
  onReact,
  empty,
  opener,
}: {
  chat: Pick<Chat, "partner" | "lines" | "gap">;
  onRetry: (id: string) => void;
  /** Shown while there is nothing to read. */
  empty: string;
  /** Something to do while there is nothing to read. */
  opener?: ReactNode;
  onReact?: ((id: string, reaction: Reaction | null) => void) | undefined;
}) {
  const box = useRef<HTMLElement>(null);
  const [atEnd, setAtEnd] = useState(true);
  const newest = lines.at(-1);

  const toEnd = () => box.current?.scrollTo({ top: box.current.scrollHeight });

  // Follow the conversation, unless the person scrolled up to read. Their own message always shows.
  // biome-ignore lint/correctness/useExhaustiveDependencies: runs when a line arrives or changes state
  useLayoutEffect(() => {
    if (atEnd || newest?.status === "sending") toEnd();
  }, [newest?.id, newest?.status]);

  // Stay at the end when the space changes, such as when a keyboard opens or the chat ends.
  useLayoutEffect(() => {
    const element = box.current;
    if (!element || !atEnd) return;
    const observer = new ResizeObserver(() => element.scrollTo({ top: element.scrollHeight }));
    observer.observe(element);
    return () => observer.disconnect();
  }, [atEnd]);

  return (
    <section
      ref={box}
      className={styles.messages}
      // biome-ignore lint/a11y/noNoninteractiveTabindex: a scrolling region must be reachable by keyboard
      tabIndex={0}
      aria-label={`Messages with ${partner.name}`}
      onScroll={({ currentTarget: el }) =>
        setAtEnd(el.scrollHeight - el.scrollTop - el.clientHeight < 80)
      }
    >
      {gap && <p className={styles.note}>Some messages may be missing after the interruption.</p>}
      {lines.length === 0 && !gap && (
        <div className={styles.opening}>
          <Creature kind={partner.avatar} cutout />
          <p>{empty}</p>
          {opener}
        </div>
      )}
      <ol>
        {lines.map((line, i) => {
          const next = lines[i + 1];
          const last = !next || next.mine !== line.mine;
          return (
            <li key={line.id} className={line.mine ? styles.mine : styles.theirs} data-last={last}>
              <span className="visually-hidden">{line.mine ? "You" : partner.name}: </span>
              <div className={styles.said}>
                <p className={styles.bubble} dir="auto">
                  {line.text}
                </p>
                {!line.mine && onReact && (
                  <ReactMenu
                    given={line.myReaction ?? null}
                    onReact={(reaction) => onReact(line.id, reaction)}
                  />
                )}
              </div>
              <Reacted line={line} partner={partner.name} />
              <Status line={line} last={last} onRetry={() => onRetry(line.id)} />
            </li>
          );
        })}
      </ol>
      {!atEnd && (
        <button type="button" className={`${ui.plain} ${styles.jump}`} onClick={toEnd}>
          Newest messages
        </button>
      )}
    </section>
  );
}
