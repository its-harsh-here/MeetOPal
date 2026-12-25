import type { ReactNode } from "react";
import { Link } from "react-router";
import { PRODUCT_NAME } from "../product";
import { Footer } from "../ui/Footer";
import styles from "./pages.module.css";

function Page({ title, children }: { title: string; children: ReactNode }) {
  return (
    <div className={styles.page}>
      <main className={styles.text}>
        <Link to="/">Back to {PRODUCT_NAME}</Link>
        <h1>{title}</h1>
        {children}
      </main>
      <Footer />
    </div>
  );
}

export function Rules() {
  return (
    <Page title="Rules">
      <ul>
        <li>You must be 18 or over.</li>
        <li>Treat the other person as you’d want a stranger to treat you.</li>
        <li>No harassment, threats, hate, or sexual messages to someone who hasn’t agreed.</li>
        <li>Don’t ask for or share anyone’s private details, including your own.</li>
        <li>No spam, selling or scams.</li>
        <li>Nothing illegal.</li>
      </ul>
      <h2>If someone breaks them</h2>
      <p>
        Press Report in a chat to report or block them. A report shares the last 20 messages of that
        chat with our moderators, who can stop that person from chatting.
      </p>
      <p>
        If you or someone else is in danger, contact your local emergency services. We can’t find
        out who a person is.
      </p>
    </Page>
  );
}

export function Privacy() {
  return (
    <Page title="Privacy">
      <p>What {PRODUCT_NAME} knows about you, in plain words.</p>
      <h2>Who you are</h2>
      <p>
        We don’t ask for a name, email or phone number. When you press Start, your browser gets a
        cookie so we can recognise it. It is removed after 30 days without a visit, and after 180
        days in any case.
      </p>
      <h2>Chats with strangers</h2>
      <p>
        Messages pass through our server and stay in its memory while you chat. When the chat ends
        they are held for five more minutes, only so that either of you can report it, and then
        dropped. They are never written to our database unless one of you reports the chat.
      </p>
      <p>
        The other person can see that you’re writing, but not what, until you send it. Reactions and
        games are gone when the chat ends.
      </p>
      <h2>Messages between connections</h2>
      <p>
        These are kept for up to 24 hours after sending and then deleted. They are left out of our
        backups, so they can also disappear early if the database fails.
      </p>
      <h2>Reports</h2>
      <p>
        A report stores the last 20 messages for 30 days, and its outcome for 90 days. Deleted
        records can remain in database backups for a short time after that.
      </p>
      <h2>Who could read a message</h2>
      <p>
        Messages are encrypted on their way between you, our network provider and our server. They
        are <strong>not</strong> end-to-end encrypted: the server handles them in readable form, and
        someone who runs it could technically see them. Don’t send anything you need to keep secret.
      </p>
      <h2>Blocking</h2>
      <p>
        You won’t be matched again with someone you block, on this browser. If either of you clears
        site data or uses another device, we can’t recognise you.
      </p>
      <h2>Your grove</h2>
      <p>
        Plants, creatures you’ve met, finds and your best score are saved only in this browser. They
        hold no names, times or messages, and you can clear them from the home page.
      </p>
      <h2>Daily totals</h2>
      <p>
        We count how many people, chats and reports there were each day. The totals say nothing
        about anyone in particular.
      </p>
      <h2>Your internet address</h2>
      <p>
        We use it for up to an hour, in memory, to stop abuse, and don’t store it. The companies
        that host our servers and carry our traffic process it under their own policies.
      </p>
    </Page>
  );
}

export function NotFound() {
  return (
    <Page title="Nothing lives here">
      <p>This page doesn’t exist.</p>
    </Page>
  );
}
