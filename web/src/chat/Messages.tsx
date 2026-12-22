import { useLayoutEffect, useRef, useState } from "react";
import { Creature } from "../art/creatures";
import type { Chat, Line } from "../state/live";
import ui from "../ui/ui.module.css";
import styles from "./chat.module.css";

const REASONS: Record<string, string> = {
  slow_down: "Not sent. You’re writing very fast.",
  too_long: "Not sent. That’s longer than 1,000 characters.",
  empty: "Not sent. There was nothing to show.",
  chat_ended: "Not sent. The chat ended first.",
};
const RETRYABLE = new Set(["slow_down"]);

const clock = new Intl.DateTimeFormat(undefined, { hour: "numeric", minute: "2-digit" });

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
      <time dateTime={line.at}>{clock.format(new Date(line.at))}</time>
    </p>
  );
}

export function Messages({
  chat: { partner, lines, gap },
  onRetry,
}: {
  chat: Pick<Chat, "partner" | "lines" | "gap">;
  onRetry: (id: string) => void;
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
          <p>Say hi to {partner.name}.</p>
        </div>
      )}
      <ol>
        {lines.map((line, i) => {
          const next = lines[i + 1];
          const last = !next || next.mine !== line.mine;
          return (
            <li key={line.id} className={line.mine ? styles.mine : styles.theirs} data-last={last}>
              <span className="visually-hidden">{line.mine ? "You" : partner.name}: </span>
              <p className={styles.bubble} dir="auto">
                {line.text}
              </p>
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
