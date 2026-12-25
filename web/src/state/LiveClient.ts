import type { Move } from "../play/moves";
import type { Reaction } from "../play/reactions";
import type { Game } from "../play/table";
import {
  type ConnectionMessage,
  INITIAL,
  type Live,
  type LocalEvent,
  reduce,
  type ServerEvent,
} from "./live";

const RESEND_AFTER = 10_000;
const PONG_WITHIN = 5_000;
/** The other page forgets a sign of writing after a little longer than this. */
const WRITING_EVERY = 2_500;
const SESSION_OVER = 4001;
const OPENED_ELSEWHERE = 4009;

type Listener = () => void;

/** Keeps one socket alive, sends what the person does, and retries what was not acknowledged. */
export class LiveClient {
  #readers = new Set<(message: ConnectionMessage) => boolean>();
  #state: Live = INITIAL;
  #listeners = new Set<Listener>();
  #socket: WebSocket | undefined;
  #attempts = 0;
  #reconnect: ReturnType<typeof setTimeout> | undefined;
  #pong: ReturnType<typeof setTimeout> | undefined;
  #saidWriting = 0;
  #resends = new Map<string, ReturnType<typeof setTimeout>>();
  /** An end the server has not confirmed. It is sent again after a lost connection. */
  #leaving: { chatId: string; requeue: boolean } | undefined;
  readonly #url: string;

  constructor(url: string) {
    this.#url = url;
  }

  subscribe = (listener: Listener) => {
    this.#listeners.add(listener);
    return () => this.#listeners.delete(listener);
  };

  snapshot = () => this.#state;

  /** The listener returns true if it is showing the message, which then never counts as unread. */
  onConnectionMessage = (listener: (message: ConnectionMessage) => boolean) => {
    this.#readers.add(listener);
    return () => {
      this.#readers.delete(listener);
    };
  };

  viewed = (connectionId: string) => this.#apply({ type: "local.viewed", connectionId });

  /** Also the "use here" action after another tab took over. */
  connect = () => {
    if (this.#socket) return;
    clearTimeout(this.#reconnect);
    this.#apply({ type: "local.link", link: this.#attempts === 0 ? "connecting" : "lost" });
    const socket = new WebSocket(this.#url);
    this.#socket = socket;
    socket.onmessage = (message) => {
      if (socket === this.#socket) this.#receive(JSON.parse(message.data));
    };
    socket.onclose = (event) => {
      if (socket === this.#socket) this.#closed(event.code);
    };
  };

  disconnect = () => {
    clearTimeout(this.#reconnect);
    clearTimeout(this.#pong);
    const socket = this.#socket;
    this.#socket = undefined;
    socket?.close();
    this.#attempts = 0;
    this.#apply({ type: "local.link", link: "off" });
  };

  join = () => {
    this.#apply({ type: "local.joining" });
    this.#send("queue.join");
  };

  stopLooking = () => {
    this.#apply({ type: "local.idle" });
    this.#send("queue.leave");
  };

  /** Clears a finished chat from view. */
  putAway = () => this.#apply({ type: "local.idle" });

  /** Ends this chat and looks for the next person at once. */
  skip = () => this.#leave(true);

  end = () => this.#leave(false);

  #leave(requeue: boolean) {
    const chat = this.#state.chat;
    if (!chat || chat.ended) return;
    this.#leaving = { chatId: chat.id, requeue };
    this.#stopResending();
    if (requeue) this.#apply({ type: "local.joining" });
    this.#send("chat.end", this.#leaving);
  }

  say = (text: string) => {
    const id = crypto.randomUUID();
    this.#saidWriting = 0;
    this.#apply({ type: "local.say", id, text });
    this.#deliver(id);
  };

  /** Shown here at once. If it is lost on the way, nothing is repeated: the moment has passed. */
  move = (move: Move) => {
    const chat = this.#state.chat;
    if (!chat || chat.ended) return;
    this.#apply({ type: "local.move", move });
    this.#send("chat.move", { chatId: chat.id, move });
  };

  react = (id: string, reaction: Reaction | null) => {
    const chat = this.#state.chat;
    if (!chat || chat.ended || this.#state.link !== "open") return;
    this.#apply({ type: "local.react", id, reaction });
    this.#send("chat.react", { chatId: chat.id, messageId: id, reaction });
  };

  /** Call on every keystroke. Says so only now and then, and never what is being written. */
  writing = () => {
    const now = Date.now();
    if (now - this.#saidWriting < WRITING_EVERY) return;
    this.#saidWriting = now;
    this.#inChat("chat.writing");
  };

  startGame = (kind: Game) => this.#inChat("table.start", { kind });

  playGame = (round: number, choice: number) => this.#inChat("table.play", { round, choice });

  clearTable = () => this.#inChat("table.clear");

  #inChat(type: string, data: object = {}) {
    const chat = this.#state.chat;
    if (chat && !chat.ended) this.#send(type, { chatId: chat.id, ...data });
  }

  retry = (id: string) => {
    this.#apply({ type: "local.retry", id });
    this.#deliver(id);
  };

  /** Call when the page becomes visible or the network returns: a dead link looks alive until used. */
  check = () => {
    if (this.#state.link === "lost") {
      this.#attempts = 0;
      this.connect();
    } else if (this.#state.link === "open") {
      clearTimeout(this.#pong);
      this.#pong = setTimeout(() => this.#restart(), PONG_WITHIN);
      this.#send("ping");
    }
  };

  #restart() {
    const socket = this.#socket;
    this.#socket = undefined;
    socket?.close();
    this.#closed(0);
  }

  #receive(event: ServerEvent) {
    if (event.type === "pong") {
      clearTimeout(this.#pong);
      return;
    }
    if (event.type === "connection.message") {
      const shown = [...this.#readers].map((listener) => listener(event.data)).some(Boolean);
      if (!shown) this.#apply(event);
      return;
    }
    if (event.type === "queue.waiting" || event.type === "chat.matched") this.#leaving = undefined;
    const before = this.#state;
    this.#apply(event);
    if (event.type === "session.ready") this.#greeted(before);
    // We showed "waiting" before the server agreed to end the chat, and it did not. Ask again.
    if (event.type === "error" && this.#state.activity === "waiting" && !this.#state.since) {
      if (event.data.code === "try_again") this.#restart();
    }
    if (event.type === "chat.accepted" || event.type === "chat.rejected") {
      this.#stopResending(event.data.clientMessageId);
    }
    if (event.type === "chat.ended") {
      this.#stopResending();
      if (!this.#leaving?.requeue) this.#leaving = undefined;
    }
  }

  #greeted(before: Live) {
    this.#attempts = 0;
    const chat = this.#state.chat;
    if (chat && chat.id === this.#leaving?.chatId) {
      if (this.#leaving.requeue) this.#apply({ type: "local.joining" });
      this.#send("chat.end", this.#leaving);
    } else if (chat && !chat.ended) {
      this.#send("chat.resume", { chatId: chat.id, epoch: chat.epoch, lastSeq: chat.lastSeq });
      for (const line of chat.lines) if (line.status === "sending") this.#deliver(line.id);
    } else if (before.activity === "waiting" && !this.#state.since) {
      this.#send("queue.join");
    }
  }

  #closed(code: number) {
    clearTimeout(this.#pong);
    this.#socket = undefined;
    if (code === OPENED_ELSEWHERE || code === SESSION_OVER) {
      const link = code === SESSION_OVER ? "over" : "elsewhere";
      this.#attempts = 0;
      this.#apply({ type: "local.link", link });
      return;
    }
    // A waiting place is lost with the socket, so the next greeting must join again.
    if (this.#state.activity === "waiting") this.#apply({ type: "local.joining" });
    this.#apply({ type: "local.link", link: "lost" });
    const ceiling = Math.min(15_000, 500 * 2 ** this.#attempts++);
    this.#reconnect = setTimeout(this.connect, ceiling / 2 + Math.random() * (ceiling / 2));
  }

  #deliver(id: string) {
    const chat = this.#state.chat;
    const line = chat?.lines.find((l) => l.id === id);
    if (!chat || line?.status !== "sending") return;
    this.#send("chat.send", { chatId: chat.id, clientMessageId: id, text: line.text });
    this.#stopResending(id);
    this.#resends.set(
      id,
      setTimeout(() => this.#deliver(id), RESEND_AFTER),
    );
  }

  #stopResending(id?: string) {
    for (const [key, timer] of this.#resends) {
      if (id === undefined || id === key) {
        clearTimeout(timer);
        this.#resends.delete(key);
      }
    }
  }

  /** Says nothing while disconnected; whatever still matters is said again after the greeting. */
  #send(type: string, data: object = {}) {
    if (this.#socket?.readyState === WebSocket.OPEN && this.#state.link === "open") {
      this.#socket.send(JSON.stringify({ type, data }));
    }
  }

  #apply(event: ServerEvent | LocalEvent) {
    const next = reduce(this.#state, event);
    if (next === this.#state) return;
    this.#state = next;
    for (const listener of this.#listeners) listener();
  }
}
