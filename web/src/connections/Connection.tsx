import { useState } from "react";
import { Link, Navigate, useNavigate, useParams } from "react-router";
import { Creature } from "../art/creatures";
import { Composer } from "../chat/Composer";
import { Flag } from "../chat/Conversation";
import chat from "../chat/chat.module.css";
import { Messages } from "../chat/Messages";
import { Scene } from "../chat/Scene";
import { useVisibleHeight } from "../chat/useVisibleHeight";
import { ReportDialog } from "../safety/ReportDialog";
import { api, explain } from "../state/api";
import { useLive } from "../state/LiveProvider";
import { useSession } from "../state/session";
import { Dialog } from "../ui/Dialog";
import ui from "../ui/ui.module.css";
import { useConversation } from "./useConversation";

export function Connection() {
  const { id = "" } = useParams();
  const { status } = useSession();
  if (status === "new") return <Navigate to="/" replace />;
  return <Open key={id} id={id} />;
}

function Open({ id }: { id: string }) {
  const [live, client] = useLive();
  const navigate = useNavigate();
  const height = useVisibleHeight();
  const { partner, lines, gone, say, retry } = useConversation(id);
  const [asking, setAsking] = useState<"report" | "remove">();
  const [problem, setProblem] = useState<string>();
  const newest = lines.at(-1);

  // Our own removal or block also makes it "gone", and the open dialog explains that better.
  if (gone && !asking) {
    return (
      <Scene title="This connection is gone." quiet>
        <p>It was removed, or one of your visits ended.</p>
        <button type="button" className={ui.primary} onClick={() => navigate("/")}>
          Go home
        </button>
      </Scene>
    );
  }
  if (live.link === "elsewhere") {
    return (
      <Scene title="You’re open in another tab." quiet>
        <p>Only one tab can receive messages at a time.</p>
        <button type="button" className={ui.primary} onClick={client.connect}>
          Use this one
        </button>
      </Scene>
    );
  }
  if (!partner) return null;

  const remove = () =>
    api("DELETE", `/connections/${id}`).then(
      () => navigate("/"),
      (error) => setProblem(explain(error)),
    );

  return (
    <div className={chat.conversation} style={{ height }}>
      <header className={chat.bar}>
        <Creature kind={partner.avatar} cutout className={chat.face} />
        <div className={chat.who}>
          <h1>{partner.name}</h1>
          <p role="status">
            {live.link === "open" ? <Link to="/">Back home</Link> : "You’re offline. Reconnecting…"}
          </p>
        </div>
        <button
          type="button"
          className={`${ui.plain} ${chat.flag}`}
          aria-label={`Report or block ${partner.name}`}
          onClick={() => setAsking("report")}
        >
          <Flag />
          <span>Report</span>
        </button>
        <button type="button" className={ui.plain} onClick={() => setAsking("remove")}>
          Remove
        </button>
      </header>
      <main className={chat.middle}>
        <Messages
          chat={{ partner, lines, gap: false }}
          onRetry={retry}
          empty={`You and ${partner.name} are connected.`}
        />
        <p className={chat.lifetime}>Each message is kept for up to 24 hours.</p>
        <Composer onSay={say} partner={partner.name} />
      </main>
      <div className="visually-hidden" aria-live="polite">
        {newest && !newest.mine ? `${partner.name}: ${newest.text}` : ""}
      </div>
      {asking === "report" && (
        <ReportDialog
          target={{ kind: "CONNECTION", id }}
          name={partner.name}
          hasText={lines.length > 0}
          onClose={() => setAsking(undefined)}
          onDone={() => navigate("/")}
        />
      )}
      {asking === "remove" && (
        <Dialog title={`Remove ${partner.name}?`} onClose={() => setAsking(undefined)}>
          <p>You’ll both lose this connection and its messages. They can’t be brought back.</p>
          <p className={ui.problem} role="alert">
            {problem}
          </p>
          <div className={ui.actions}>
            <button type="button" className={ui.danger} onClick={remove}>
              Remove
            </button>
            <button type="button" className={ui.plain} onClick={() => setAsking(undefined)}>
              Keep
            </button>
          </div>
        </Dialog>
      )}
    </div>
  );
}
