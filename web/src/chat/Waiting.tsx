import { useEffect, useState } from "react";
import { useNavigate } from "react-router";
import { FireflyGame, Score } from "../play/FireflyGame";
import { useReducedMotion } from "../play/useReducedMotion";
import { ApiError, explain } from "../state/api";
import { useLive } from "../state/LiveProvider";
import { useSession } from "../state/session";
import { Invite } from "../ui/Invite";
import { SoundToggle } from "../ui/SoundToggle";
import ui from "../ui/ui.module.css";
import styles from "./chat.module.css";
import { Scene } from "./Scene";

const PATIENCE = 30_000;

export function Waiting() {
  const [live, client] = useLive();
  const navigate = useNavigate();
  const [long, setLong] = useState(false);
  const { identity } = useSession();
  // Moving things start by themselves only for people who have not asked for less motion.
  const still = useReducedMotion();
  const [playing, setPlaying] = useState(!still);
  const [tally, setTally] = useState({ score: 0, run: 0 });
  const looking = live.activity !== "nobody" && !live.problem;

  useEffect(() => {
    if (!looking) return;
    const timer = setTimeout(() => setLong(true), PATIENCE);
    return () => {
      clearTimeout(timer);
      setLong(false);
    };
  }, [looking]);

  const home = () => {
    client.stopLooking();
    navigate("/");
  };

  if (live.problem === "suspended") {
    return (
      <Scene title="You can’t chat right now." quiet>
        <p>Several people reported this browser, so chatting is paused. Try again tomorrow.</p>
        <button type="button" className={ui.plain} onClick={home}>
          Go home
        </button>
      </Scene>
    );
  }
  if (live.problem) {
    return (
      <Scene title="That didn’t work." quiet>
        <p>{explain(new ApiError(live.problem))}</p>
        <div className={styles.choices}>
          <button type="button" className={ui.primary} onClick={client.join}>
            Try again
          </button>
          <button type="button" className={ui.plain} onClick={home}>
            Go home
          </button>
        </div>
      </Scene>
    );
  }
  if (live.link === "lost") {
    return (
      <Scene title="Connection lost." quiet>
        <p>Trying to reconnect. You’ll go back to looking as soon as it works.</p>
        <button type="button" className={ui.plain} onClick={home}>
          Go home
        </button>
      </Scene>
    );
  }
  if (live.activity === "nobody") {
    return (
      <Scene title="No one’s around right now." quiet>
        <p>You’ve looked for three minutes. Try again, or come back when more people are here.</p>
        <div className={styles.choices}>
          <button type="button" className={ui.primary} onClick={client.join}>
            Keep looking
          </button>
          <button type="button" className={ui.plain} onClick={home}>
            Go home
          </button>
          <Invite />
        </div>
      </Scene>
    );
  }
  return (
    <Scene
      title="Looking for someone…"
      game={
        playing && (
          <FireflyGame kind={identity.avatar} onScore={(score, run) => setTally({ score, run })} />
        )
      }
    >
      <p>
        {long
          ? "Still looking. It can be quiet at times."
          : "You’ll be chatting as soon as somebody else is free."}
      </p>
      {playing && (
        <p className={styles.play}>
          Catch fireflies while you wait. Move with your mouse, finger or arrow keys.
        </p>
      )}
      <div className={styles.choices}>
        {playing ? (
          <Score {...tally} />
        ) : (
          <button type="button" className={ui.plain} onClick={() => setPlaying(true)}>
            Catch fireflies
          </button>
        )}
        <button type="button" className={ui.plain} onClick={home}>
          Stop looking
        </button>
        <SoundToggle className={ui.plain} />
      </div>
    </Scene>
  );
}
