import { type ReactNode, useCallback, useEffect, useState } from "react";
import { Link } from "react-router";
import { Creature } from "../art/creatures";
import { Flag } from "../chat/Conversation";
import { timeOf } from "../chat/Messages";
import { ReportDialog, type Target } from "../safety/ReportDialog";
import { api, explain } from "../state/api";
import type { Identity } from "../state/identity";
import { useLive } from "../state/LiveProvider";
import ui from "../ui/ui.module.css";
import styles from "./circle.module.css";

type Recent = {
  encounterId: string;
  partner: Identity;
  endedAt: string;
  state: "none" | "requested" | "no_response" | "asks_you" | "connected";
};
type Request = { id: string; from: Identity; own: Identity };
type Connection = { id: string; partner: Identity; lastAt: string | null };
type Lists = { recents: Recent[]; requests: Request[]; connections: Connection[] };

function Row({
  who,
  detail,
  onReport,
  children,
}: {
  who: Identity;
  detail: ReactNode;
  onReport: () => void;
  children: ReactNode;
}) {
  return (
    <li className={styles.row}>
      <Creature kind={who.avatar} cutout className={styles.face} />
      <div className={styles.who}>
        <h3>{who.name}</h3>
        <p>{detail}</p>
      </div>
      <div className={styles.actions}>
        {children}
        <button
          type="button"
          className={`${ui.link} ${styles.flag}`}
          aria-label={`Report or block ${who.name}`}
          onClick={onReport}
        >
          <Flag />
        </button>
      </div>
    </li>
  );
}

const ANSWER = {
  requested: "Request sent",
  no_response: "No response",
} as const;

/** The people this person knows: who is asking, who they are connected to, and who they just met. */
export function Circle() {
  const [live, client] = useLive();
  const [lists, setLists] = useState<Lists>();
  const [problem, setProblem] = useState<string>();
  const [reporting, setReporting] = useState<{ target: Target; name: string; hasText: boolean }>();

  const load = useCallback(async () => {
    try {
      const [recents, requests, connections] = await Promise.all([
        api<Recent[]>("GET", "/recents"),
        api<Request[]>("GET", "/requests"),
        api<Connection[]>("GET", "/connections"),
      ]);
      setLists({ recents, requests, connections });
    } catch {
      // The page already says so when the server cannot be reached.
    }
  }, []);

  // biome-ignore lint/correctness/useExhaustiveDependencies: these are the reasons to load again
  useEffect(() => {
    load();
  }, [load, live.homeVersion, live.link]);

  const act = async (path: string, body: object) => {
    setProblem(undefined);
    try {
      await api("POST", path, body);
    } catch (error) {
      setProblem(explain(error));
    }
    await load();
  };

  if (!lists) return null;
  const { recents, requests, connections } = lists;
  const report = (kind: Target["kind"], id: string, name: string, hasText = false) =>
    setReporting({ target: { kind, id }, name, hasText });

  return (
    <div className={styles.circle}>
      <p className={ui.problem} role="alert">
        {problem}
      </p>

      {requests.length > 0 && (
        <section aria-labelledby="requests">
          <h2 id="requests">Asking to stay in touch</h2>
          <ul>
            {requests.map(({ id, from, own }) => (
              <Row
                key={id}
                who={from}
                detail={`You met as ${own.name}`}
                onReport={() => report("REQUEST", id, from.name)}
              >
                <button
                  type="button"
                  className={ui.plain}
                  onClick={() => act(`/requests/${id}/accept`, {})}
                >
                  Accept
                </button>
                <button
                  type="button"
                  className={ui.link}
                  onClick={() => act(`/requests/${id}/decline`, {})}
                >
                  Decline
                </button>
              </Row>
            ))}
          </ul>
        </section>
      )}

      {connections.length > 0 && (
        <section aria-labelledby="connections">
          <h2 id="connections">Your connections</h2>
          <ul>
            {connections.map(({ id, partner, lastAt }) => (
              <Row
                key={id}
                who={partner}
                detail={
                  live.unread.includes(id)
                    ? "New message"
                    : lastAt
                      ? `Last message ${timeOf(lastAt)}`
                      : "No messages in the last day"
                }
                onReport={() => report("CONNECTION", id, partner.name, lastAt !== null)}
              >
                <Link to={`/connections/${id}`} className={`${ui.plain} ${styles.open}`}>
                  Message<span className="visually-hidden"> {partner.name}</span>
                </Link>
              </Row>
            ))}
          </ul>
        </section>
      )}

      {recents.length > 0 && (
        <section aria-labelledby="recents">
          <h2 id="recents">Recent strangers</h2>
          <p className={styles.hint}>
            The last five people you talked to. If you both ask, you can keep writing to each other.
          </p>
          <ul>
            {recents.map(({ encounterId, partner, endedAt, state }) => (
              <Row
                key={encounterId}
                who={partner}
                detail={`You talked ${timeOf(endedAt)}`}
                onReport={() => report("RECENT", encounterId, partner.name)}
              >
                {state === "none" || state === "asks_you" ? (
                  <button
                    type="button"
                    className={ui.plain}
                    onClick={() => act("/requests", { encounterId })}
                  >
                    {state === "none" ? "Ask to stay in touch" : "Say yes too"}
                  </button>
                ) : (
                  <span className={styles.state}>
                    {state === "connected" ? "Connected" : ANSWER[state]}
                  </span>
                )}
              </Row>
            ))}
          </ul>
        </section>
      )}

      {reporting && (
        <ReportDialog
          {...reporting}
          onClose={() => setReporting(undefined)}
          onDone={() => {
            client.viewed(reporting.target.id);
            setReporting(undefined);
            load();
          }}
        />
      )}
    </div>
  );
}
