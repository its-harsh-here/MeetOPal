import { type KeyboardEvent, useEffect, useRef, useState } from "react";
import { MoveMenu } from "../play/MoveMenu";
import type { Move } from "../play/moves";
import type { Game } from "../play/table";
import ui from "../ui/ui.module.css";
import styles from "./chat.module.css";

const MAX = 1000;

export function Composer({
  onSay,
  onSkip,
  onMove,
  onGame,
  onWriting,
  partner,
}: {
  onSay: (text: string) => void;
  onSkip?: () => void;
  onMove?: (move: Move) => void;
  onGame?: (game: Game) => void;
  onWriting?: () => void;
  partner: string;
}) {
  const [text, setText] = useState("");
  const field = useRef<HTMLTextAreaElement>(null);
  // With a mouse, start typing at once. On a phone that would throw the keyboard up unasked.
  useEffect(() => {
    if (matchMedia("(pointer: fine)").matches) field.current?.focus();
  }, []);

  const length = [...text.trim()].length;
  const sendable = length > 0 && length <= MAX;

  const send = () => {
    if (!sendable) return;
    onSay(text.trim());
    setText("");
    field.current?.focus();
  };
  const onKeyDown = (event: KeyboardEvent) => {
    // While an input method is composing, Enter chooses a word rather than sending.
    if (event.key === "Enter" && !event.shiftKey && !event.nativeEvent.isComposing) {
      event.preventDefault();
      send();
    }
  };

  return (
    <form
      className={styles.composer}
      onSubmit={(event) => {
        event.preventDefault();
        send();
      }}
    >
      {onSkip && (
        <button type="button" className={ui.plain} onClick={onSkip}>
          Skip
        </button>
      )}
      {onMove && onGame && <MoveMenu onMove={onMove} onGame={onGame} />}
      <div className={styles.field}>
        <textarea
          ref={field}
          rows={1}
          value={text}
          dir="auto"
          aria-label={`Message to ${partner}`}
          placeholder="Message"
          enterKeyHint="send"
          autoComplete="off"
          onChange={(event) => {
            setText(event.target.value);
            if (event.target.value.trim()) onWriting?.();
          }}
          onKeyDown={onKeyDown}
        />
        {length > MAX - 100 && (
          <p className={length > MAX ? styles.over : styles.count} role="status">
            {length > MAX ? `${length - MAX} characters too long` : `${MAX - length} left`}
          </p>
        )}
      </div>
      <button type="submit" className={styles.send} disabled={!sendable} aria-label="Send">
        <span>Send</span>
        <svg viewBox="0 0 24 24" width="24" height="24" aria-hidden="true">
          <path
            fill="none"
            stroke="currentColor"
            strokeWidth="2.6"
            strokeLinecap="round"
            strokeLinejoin="round"
            d="M12.200 20.500C11.700 15 12.300 9.500 12 4M5.500 10.700C8 9 10.500 6.500 12 3.800c1.700 2.700 4 5 6.600 6.700"
          />
        </svg>
      </button>
    </form>
  );
}
