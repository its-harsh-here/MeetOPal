import { type KeyboardEvent, useEffect, useRef, useState } from "react";
import ui from "../ui/ui.module.css";
import styles from "./chat.module.css";

const MAX = 1000;

export function Composer({
  onSay,
  onSkip,
  partner,
}: {
  onSay: (text: string) => void;
  onSkip?: () => void;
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
      <div className={styles.field}>
        <textarea
          ref={field}
          rows={1}
          value={text}
          dir="auto"
          aria-label={`Message to ${partner}`}
          placeholder="Write a message"
          enterKeyHint="send"
          autoComplete="off"
          onChange={(event) => setText(event.target.value)}
          onKeyDown={onKeyDown}
        />
        {length > MAX - 100 && (
          <p className={length > MAX ? styles.over : styles.count} role="status">
            {length > MAX ? `${length - MAX} characters too long` : `${MAX - length} left`}
          </p>
        )}
      </div>
      <button type="submit" className={styles.send} disabled={!sendable}>
        Send
      </button>
    </form>
  );
}
