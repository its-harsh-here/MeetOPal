import { useState } from "react";
import { Link, useNavigate } from "react-router";
import { Creature } from "../art/creatures";
import { Grove, PaperEdge } from "../art/Grove";
import { PRODUCT_NAME } from "../product";
import { explain } from "../state/api";
import { randomIdentity } from "../state/identity";
import { useLive } from "../state/LiveProvider";
import { useSession } from "../state/session";
import { Footer } from "../ui/Footer";
import ui from "../ui/ui.module.css";
import { Circle } from "./Circle";
import styles from "./home.module.css";
import { IdentityPicker } from "./IdentityPicker";
import { Presence } from "./Presence";

export function Home() {
  const { status, identity, choose, start, retry } = useSession();
  const [live] = useLive();
  const chatting = live.chat && !live.chat.ended;
  const [picking, setPicking] = useState(false);
  const [busy, setBusy] = useState(false);
  const [problem, setProblem] = useState<string>();
  const navigate = useNavigate();

  const attempt = async (action: () => Promise<void>) => {
    setBusy(true);
    setProblem(undefined);
    try {
      await action();
    } catch (error) {
      setProblem(explain(error));
    } finally {
      setBusy(false);
    }
  };
  const begin = () =>
    attempt(async () => {
      await start();
      navigate("/chat");
    });

  return (
    <div className={styles.page}>
      <main className={styles.main}>
        <Grove>
          <header className={styles.top}>
            <span className={styles.brand}>{PRODUCT_NAME}</span>
          </header>
          <div className={styles.words}>
            <h1>Say hi to a total stranger.</h1>
            <p>One-to-one text chat with someone you’ve never met. No sign-up, no real names.</p>
          </div>
          <PaperEdge>
            <Creature kind={identity.avatar} cutout className={styles.me} />
          </PaperEdge>
        </Grove>

        <div className={styles.paper}>
          <div className={styles.start}>
            <button
              type="button"
              className={ui.primary}
              onClick={begin}
              disabled={busy || status === "loading"}
            >
              {chatting ? "Back to your chat" : "Start chatting"}
            </button>
            <p className={styles.terms}>
              For people 18 or over. By starting, you agree to the <Link to="/rules">rules</Link>.
            </p>
          </div>
          <section className={styles.identity} aria-label="Your identity">
            <p>{status === "known" ? "Welcome back. You’re" : "You’ll go by"}</p>
            <h2 aria-live="polite">{identity.name}</h2>
            <div className={styles.change}>
              <button
                type="button"
                className={ui.plain}
                disabled={busy}
                onClick={() => attempt(() => choose(randomIdentity()))}
              >
                Shuffle
              </button>
              <button
                type="button"
                className={ui.plain}
                disabled={busy}
                onClick={() => setPicking(true)}
              >
                Pick your own
              </button>
            </div>
          </section>
          <Presence />
          <div className={styles.problem} role="alert">
            {problem}
            {status === "unavailable" && !problem && (
              <>
                Can’t reach the server.{" "}
                <button type="button" className={ui.link} onClick={retry}>
                  Try again
                </button>
              </>
            )}
          </div>
        </div>
        {status === "known" && <Circle />}
      </main>
      <Footer />
      {picking && <IdentityPicker onClose={() => setPicking(false)} />}
    </div>
  );
}
