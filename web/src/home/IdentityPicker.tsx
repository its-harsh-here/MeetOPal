import { useState } from "react";
import { Creature } from "../art/creatures";
import { explain } from "../state/api";
import { AVATARS, randomName } from "../state/identity";
import { useSession } from "../state/session";
import { Dialog } from "../ui/Dialog";
import ui from "../ui/ui.module.css";
import styles from "./home.module.css";

function suggestions(keep: string): string[] {
  const names = new Set([keep]);
  while (names.size < 6) names.add(randomName());
  return [...names];
}

export function IdentityPicker({ onClose }: { onClose: () => void }) {
  const { identity, choose } = useSession();
  const [avatar, setAvatar] = useState(identity.avatar);
  const [name, setName] = useState(identity.name);
  const [names, setNames] = useState(() => suggestions(identity.name));
  const [problem, setProblem] = useState<string>();

  const save = () => choose({ name, avatar }).then(onClose, (error) => setProblem(explain(error)));

  return (
    <Dialog title="Who are you today?" onClose={onClose}>
      <form
        onSubmit={(event) => {
          event.preventDefault();
          save();
        }}
      >
        <fieldset className={styles.choices}>
          <legend>Creature</legend>
          {AVATARS.map((kind) => (
            <label key={kind} className={styles.creature}>
              <input
                type="radio"
                name="avatar"
                checked={kind === avatar}
                onChange={() => setAvatar(kind)}
              />
              <Creature kind={kind} cutout />
              <span className="visually-hidden">{kind}</span>
            </label>
          ))}
        </fieldset>
        <fieldset className={styles.names}>
          <legend>Name</legend>
          {names.map((option) => (
            <label key={option} className={styles.name}>
              <input
                type="radio"
                name="name"
                checked={option === name}
                onChange={() => setName(option)}
              />
              <span>{option}</span>
            </label>
          ))}
        </fieldset>
        <button
          type="button"
          className={`${ui.link} ${styles.more}`}
          onClick={() => setNames(suggestions(name))}
        >
          Show other names
        </button>
        <p className={ui.problem} role="alert">
          {problem}
        </p>
        <div className={ui.actions}>
          <button type="submit" className={ui.primary}>
            Be {name}
          </button>
          <button type="button" className={ui.plain} onClick={onClose}>
            Cancel
          </button>
        </div>
      </form>
    </Dialog>
  );
}
