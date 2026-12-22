import { useId, useState } from "react";
import { ApiError, api, explain } from "../state/api";
import { Dialog } from "../ui/Dialog";
import ui from "../ui/ui.module.css";
import styles from "./report.module.css";

export type Target = { kind: "CHAT" | "RECENT" | "REQUEST" | "CONNECTION"; id: string };

const CATEGORIES = {
  HARASSMENT: "Harassment, threats or hate",
  SEXUAL: "Unwanted sexual messages",
  UNDERAGE: "They may be under 18",
  SPAM: "Spam or a scam",
  ILLEGAL: "Something illegal",
  OTHER: "Something else",
} as const;
const MAX_NOTE = 500;

type Outcome = "reported" | "blocked" | "limit";

const RESULT: Record<Outcome, string> = {
  reported: "Thanks. Our moderators will look at it.",
  blocked: "Done.",
  limit: "You’ve sent as many reports as we accept in an hour, so this one wasn’t sent.",
};

export function ReportDialog({
  target,
  name,
  hasText,
  onClose,
  onDone,
}: {
  target: Target;
  name: string;
  /** Whether the server can still attach what was said. */
  hasText: boolean;
  onClose: () => void;
  /** Called when the person closes the dialog after it worked. */
  onDone: () => void;
}) {
  const [category, setCategory] = useState<keyof typeof CATEGORIES>();
  const [note, setNote] = useState("");
  const [requestId] = useState(() => crypto.randomUUID());
  const [busy, setBusy] = useState(false);
  const [problem, setProblem] = useState<string>();
  const [outcome, setOutcome] = useState<Outcome>();
  const noteId = useId();

  const run = async (action: () => Promise<Outcome>) => {
    setBusy(true);
    setProblem(undefined);
    try {
      setOutcome(await action());
    } catch (error) {
      setProblem(explain(error));
    } finally {
      setBusy(false);
    }
  };
  const report = () =>
    run(async () => {
      try {
        await api("POST", "/reports", { requestId, target, category, note, block: true });
        return "reported";
      } catch (error) {
        // The server blocks even when it refuses another report.
        if (error instanceof ApiError && error.code === "report_limit") return "limit";
        throw error;
      }
    });
  const block = () =>
    run(async () => {
      await api("POST", "/blocks", { target });
      return "blocked";
    });

  if (outcome) {
    return (
      <Dialog title={`You’ve blocked ${name}`} onClose={onDone}>
        <p role="status">
          {RESULT[outcome]} You won’t be matched with them again on this browser. If either of you
          clears site data or uses another device, we can’t recognise you.
        </p>
        <div className={ui.actions}>
          <button type="button" className={ui.primary} onClick={onDone}>
            OK
          </button>
        </div>
      </Dialog>
    );
  }

  return (
    <Dialog title={`Report or block ${name}`} onClose={onClose}>
      <form
        onSubmit={(event) => {
          event.preventDefault();
          if (category) report();
          else setProblem("Choose what happened, or just block them.");
        }}
      >
        <fieldset className={styles.reasons}>
          <legend>What happened?</legend>
          {Object.entries(CATEGORIES).map(([value, label]) => (
            <label key={value}>
              <input
                type="radio"
                name="category"
                value={value}
                checked={category === value}
                onChange={() => setCategory(value as keyof typeof CATEGORIES)}
              />
              {label}
            </label>
          ))}
        </fieldset>
        <label className={styles.note} htmlFor={noteId}>
          Anything else we should know? (optional)
        </label>
        <textarea
          id={noteId}
          className={styles.field}
          rows={2}
          maxLength={MAX_NOTE}
          value={note}
          onChange={(event) => setNote(event.target.value)}
        />
        <p className={styles.sharing}>
          {hasText
            ? "Reporting sends the last messages between you, 20 at most, to our moderators."
            : "The messages are no longer available, so only what you write here is sent."}{" "}
          {name} isn’t told who reported them. Blocking can’t be undone.
        </p>
        <p className={ui.problem} role="alert">
          {problem}
        </p>
        <div className={ui.actions}>
          <button type="submit" className={ui.danger} disabled={busy}>
            Report and block
          </button>
          <button type="button" className={ui.plain} disabled={busy} onClick={block}>
            Just block
          </button>
          <button type="button" className={ui.link} onClick={onClose}>
            Cancel
          </button>
        </div>
      </form>
    </Dialog>
  );
}
