import { useEffect } from "react";
import { play } from "../play/sound";
import { PRODUCT_NAME } from "../product";
import type { LiveClient } from "./LiveClient";

/** Lets someone who went to another tab know that they are wanted here. */
export function useAttention(client: LiveClient) {
  useEffect(() => {
    let before = client.snapshot();
    let missed = 0;
    const back = () => {
      if (document.visibilityState === "hidden") return;
      missed = 0;
      document.title = PRODUCT_NAME;
    };
    const stop = client.subscribe(() => {
      const now = client.snapshot();
      const away = document.visibilityState === "hidden";
      const met = now.chat && now.chat.id !== before.chat?.id && !now.chat.ended;
      if (met) {
        play("match");
        if (away) document.title = `Someone’s here! · ${PRODUCT_NAME}`;
      } else if (now.chat && now.chat.id === before.chat?.id) {
        const last = now.chat.lines.at(-1);
        const fresh = last && !last.mine && last.id !== before.chat.lines.at(-1)?.id;
        if (fresh && !now.chat.replaying && away) {
          play("message");
          document.title = `(${++missed}) ${PRODUCT_NAME}`;
        }
        if (now.chat.table?.result === 1 && before.chat.table?.result === null) play("win");
        if (now.chat.ended && !before.chat.ended && away) {
          document.title = `Chat ended · ${PRODUCT_NAME}`;
        }
      }
      before = now;
    });
    document.addEventListener("visibilitychange", back);
    return () => {
      stop();
      document.removeEventListener("visibilitychange", back);
    };
  }, [client]);
}
