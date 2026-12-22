import { useEffect } from "react";
import { Navigate, useNavigate } from "react-router";
import { useLive } from "../state/LiveProvider";
import { useSession } from "../state/session";
import ui from "../ui/ui.module.css";
import { Conversation } from "./Conversation";
import { Scene } from "./Scene";
import { Waiting } from "./Waiting";

export function Chat() {
  const { status, forget } = useSession();
  const [live, client] = useLive();
  const navigate = useNavigate();
  const over = live.link === "over";
  const greeted = live.link === "open";

  // Opening this page means looking for a chat, unless one is already going on.
  useEffect(() => {
    if (greeted && client.snapshot().activity === "idle") client.join();
  }, [greeted, client]);

  // Walking away while waiting should not leave a stranger with nobody.
  useEffect(
    () => () => {
      const { activity, chat } = client.snapshot();
      if (activity === "waiting" || activity === "nobody") client.stopLooking();
      if (chat?.ended) client.putAway();
    },
    [client],
  );

  if (status === "new") return <Navigate to="/" replace />;
  if (over) {
    return (
      <Scene title="Your visit has ended." quiet>
        <p>This browser hasn’t been here for a while, so we no longer recognise it.</p>
        <button
          type="button"
          className={ui.primary}
          onClick={() => {
            forget();
            navigate("/");
          }}
        >
          Start again
        </button>
      </Scene>
    );
  }
  if (live.link === "elsewhere") {
    return (
      <Scene title="You’re open in another tab." quiet>
        <p>Only one tab can chat at a time.</p>
        <button type="button" className={ui.primary} onClick={client.connect}>
          Use this one
        </button>
      </Scene>
    );
  }
  return live.chat ? <Conversation chat={live.chat} /> : <Waiting />;
}
