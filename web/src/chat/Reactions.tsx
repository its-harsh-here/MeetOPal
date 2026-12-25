import { REACTIONS, type Reaction, ReactionMark } from "../play/reactions";
import { useMenu } from "../play/useMenu";
import type { Line } from "../state/live";
import styles from "./chat.module.css";

/** Choosing the same reaction again takes it back. */
export function ReactMenu({
  given,
  onReact,
}: {
  given: Reaction | null;
  onReact: (reaction: Reaction | null) => void;
}) {
  const { open, setOpen, box, toggle } = useMenu<HTMLDivElement>();
  return (
    <div ref={box} className={styles.react}>
      <button
        ref={toggle}
        type="button"
        aria-label="React"
        aria-expanded={open}
        onClick={() => setOpen(!open)}
      >
        <svg viewBox="0 0 24 24" width="22" height="22" aria-hidden="true">
          <path
            fill="none"
            stroke="currentColor"
            strokeWidth="2"
            strokeLinecap="round"
            d="M14.500 3.400C8 1.600 2.800 6 2.800 12.200c0 5.300 3.900 9 9.200 9 5.400 0 9-3.600 9.200-8.900M8.700 10v1.200M14.800 10v1.200M8 15c1.800 2.600 5.900 2.600 7.700 0M19 2.500v6M16 5.500h6"
          />
        </svg>
      </button>
      {open && (
        <div className={styles.picker}>
          {(Object.keys(REACTIONS) as Reaction[]).map((kind) => (
            <button
              key={kind}
              type="button"
              aria-label={REACTIONS[kind]}
              aria-pressed={given === kind}
              onClick={() => {
                onReact(given === kind ? null : kind);
                setOpen(false);
                toggle.current?.focus();
              }}
            >
              <ReactionMark kind={kind} />
            </button>
          ))}
        </div>
      )}
    </div>
  );
}

export function Reacted({ line, partner }: { line: Line; partner: string }) {
  const kind = line.mine ? line.theirReaction : line.myReaction;
  if (!kind) return null;
  return (
    <span key={kind} className={styles.reacted}>
      <ReactionMark kind={kind} size={20} />
      <span className="visually-hidden">
        {line.mine ? partner : "You"} reacted: {REACTIONS[kind]}
      </span>
    </span>
  );
}
