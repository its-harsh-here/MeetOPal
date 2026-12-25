import { isMove, type Move } from "../play/moves";
import type { Identity } from "./identity";

/*
 * What this tab knows about the person's live situation, as a pure function of what happened. The
 * server is the authority; `session.ready` always overrides anything believed here.
 */

export type Line = {
  id: string;
  mine: boolean;
  text: string;
  at?: string;
  /** Position in the conversation, once the server has given one. */
  order?: number;
  status: "sending" | "sent" | "failed";
  reason?: string;
};

/** The latest move someone's creature made. The count tells a repeat from the same one. */
export type Acted = { move: Move; count: number };

export type Chat = {
  id: string;
  epoch: string;
  partner: Identity;
  lines: Line[];
  lastSeq: number;
  /** Counts server restarts, because message numbers start again after one. */
  era: number;
  partnerAway?: string | undefined;
  gap: boolean;
  myMove?: Acted;
  theirMove?: Acted;
  /** True while the server repeats earlier messages, which should not be announced as new. */
  replaying: boolean;
  /** Set when over. Until this time a report can include what was said. */
  ended?: { reportUntil: string };
};

export type Live = {
  link: "off" | "connecting" | "open" | "lost" | "elsewhere" | "over";
  activity: "idle" | "waiting" | "nobody" | "chat";
  since?: string | undefined;
  chat?: Chat | undefined;
  /** A refusal that belongs to no particular message. */
  problem?: string | undefined;
  /** Rises whenever the lists on the home page may have changed. */
  homeVersion: number;
  /** Connections that wrote while this tab was looking at something else. */
  unread: string[];
};

export const INITIAL: Live = { link: "off", activity: "idle", homeVersion: 0, unread: [] };

type Matched = { chatId: string; epoch: string; partner: Identity };

export type ServerEvent =
  | {
      type: "session.ready";
      data: { state: "idle" | "waiting" | "chatting"; since?: string; chat?: Matched };
    }
  | { type: "queue.waiting"; data: { since: string } }
  | { type: "queue.timed_out"; data: object }
  | { type: "chat.matched"; data: Matched }
  | {
      type: "chat.accepted";
      data: { chatId: string; clientMessageId: string; seq: number; at: string };
    }
  | { type: "chat.rejected"; data: { chatId: string; clientMessageId: string; code: string } }
  | {
      type: "chat.message";
      data: {
        chatId: string;
        seq: number;
        messageId: string;
        mine: boolean;
        text: string;
        at: string;
      };
    }
  | {
      type: "chat.partner";
      data: { chatId: string; status: "connected" | "reconnecting"; deadline?: string };
    }
  | { type: "chat.resumed"; data: { chatId: string; epoch: string; gap: boolean } }
  | { type: "chat.move"; data: { chatId: string; move: string } }
  | { type: "chat.ended"; data: { chatId: string; reportUntil: string } }
  | { type: "home.changed"; data: object }
  | { type: "error"; data: { code: string } }
  | { type: "connection.message"; data: ConnectionMessage }
  | { type: "server.draining" | "pong"; data: object };

export type ConnectionMessage = {
  connectionId: string;
  messageId: string;
  text: string;
  at: string;
  expiresAt: string;
};

export type LocalEvent =
  | { type: "local.link"; link: Live["link"] }
  | { type: "local.joining" }
  | { type: "local.idle" }
  | { type: "local.say"; id: string; text: string }
  | { type: "local.move"; move: Move }
  | { type: "local.retry"; id: string }
  | { type: "local.viewed"; connectionId: string };

const ERA = 1_000_000;

function opened({ chatId, epoch, partner }: Matched): Chat {
  return {
    id: chatId,
    epoch,
    partner,
    lines: [],
    lastSeq: 0,
    era: 0,
    gap: false,
    replaying: false,
  };
}

/** Lines with a place come first in order; unsent ones stay at the end as typed. */
function place(lines: Line[]): Line[] {
  const position = (line: Line) => line.order ?? Number.POSITIVE_INFINITY;
  return lines
    .map((line, i) => [line, i] as const)
    .sort(([a, i], [b, j]) => (position(a) === position(b) ? i - j : position(a) - position(b)))
    .map(([line]) => line);
}

const changeLine = (chat: Chat, id: string, change: Partial<Line>): Chat => ({
  ...chat,
  lines: place(
    chat.lines.map((line) => {
      if (line.id !== id) return line;
      const { reason: _, ...rest } = line;
      return { ...rest, ...change };
    }),
  ),
});

function close(chat: Chat, reportUntil: string): Chat {
  return {
    ...chat,
    ended: { reportUntil },
    partnerAway: undefined,
    lines: chat.lines.map((line) =>
      line.status === "sending" ? { ...line, status: "failed", reason: "chat_ended" } : line,
    ),
  };
}

export function reduce(state: Live, event: ServerEvent | LocalEvent): Live {
  switch (event.type) {
    case "local.link":
      return { ...state, link: event.link };
    case "local.joining":
      return {
        ...state,
        activity: "waiting",
        since: undefined,
        chat: undefined,
        problem: undefined,
      };
    case "local.idle":
      return { ...state, activity: "idle", since: undefined, chat: undefined, problem: undefined };
    case "session.ready":
      return ready({ ...state, link: "open" }, event.data);
    case "queue.waiting":
      return { ...state, activity: "waiting", since: event.data.since, chat: undefined };
    case "queue.timed_out":
      return { ...state, activity: "nobody", since: undefined };
    case "chat.matched":
      if (state.chat?.id === event.data.chatId && !state.chat.ended) return state;
      return { ...state, activity: "chat", problem: undefined, chat: opened(event.data) };
    case "home.changed":
      return { ...state, homeVersion: state.homeVersion + 1 };
    case "connection.message": {
      const { connectionId } = event.data;
      const unread = [...state.unread.filter((id) => id !== connectionId), connectionId];
      return { ...state, unread, homeVersion: state.homeVersion + 1 };
    }
    case "local.viewed":
      if (!state.unread.includes(event.connectionId)) return state;
      return { ...state, unread: state.unread.filter((id) => id !== event.connectionId) };
    case "error":
      return { ...state, problem: event.data.code };
    case "local.move":
      if (!state.chat || state.chat.ended) return state;
      return { ...state, chat: { ...state.chat, myMove: act(state.chat.myMove, event.move) } };
    case "local.say":
    case "local.retry":
      return state.chat && !state.chat.ended ? { ...state, chat: speak(state.chat, event) } : state;
    case "chat.accepted":
    case "chat.rejected":
    case "chat.message":
    case "chat.move":
    case "chat.partner":
    case "chat.resumed":
    case "chat.ended":
      // Anything about another chat is left over from before and must not touch this one.
      if (state.chat?.id !== event.data.chatId) return state;
      return {
        ...state,
        chat: during(state.chat, event),
        homeVersion: state.homeVersion + (event.type === "chat.ended" ? 1 : 0),
      };
    default:
      return state;
  }
}

function ready(state: Live, data: (ServerEvent & { type: "session.ready" })["data"]): Live {
  if (data.chat) {
    const same = state.chat?.id === data.chat.chatId && !state.chat.ended;
    return { ...state, activity: "chat", chat: same ? state.chat : opened(data.chat) };
  }
  if (data.state === "waiting") {
    return { ...state, activity: "waiting", since: data.since, chat: undefined };
  }
  if (state.activity === "chat" && state.chat) {
    // It ended while we were away.
    const chat = state.chat.ended ? state.chat : close(state.chat, new Date(0).toISOString());
    return { ...state, chat, homeVersion: state.homeVersion + 1 };
  }
  // Someone who was waiting is still shown as waiting; the client joins the queue again.
  return state;
}

const act = (last: Acted | undefined, move: Move): Acted => ({
  move,
  count: (last?.count ?? 0) + 1,
});

function speak(chat: Chat, event: LocalEvent & { id: string }): Chat {
  if (event.type === "local.say") {
    const line: Line = { id: event.id, mine: true, text: event.text, status: "sending" };
    return { ...chat, lines: [...chat.lines, line] };
  }
  return changeLine(chat, event.id, { status: "sending" });
}

function during(chat: Chat, event: Extract<ServerEvent, { data: { chatId: string } }>): Chat {
  switch (event.type) {
    case "chat.accepted": {
      const { clientMessageId, seq, at } = event.data;
      const sent = { status: "sent", order: chat.era * ERA + seq, at } as const;
      return {
        ...changeLine(chat, clientMessageId, sent),
        lastSeq: Math.max(chat.lastSeq, seq),
      };
    }
    case "chat.rejected":
      return changeLine(chat, event.data.clientMessageId, {
        status: "failed",
        reason: event.data.code,
      });
    case "chat.message": {
      const { messageId, seq, mine, text, at } = event.data;
      const lastSeq = Math.max(chat.lastSeq, seq);
      const known = chat.lines.some((line) => line.id === messageId);
      const change = { status: "sent", order: chat.era * ERA + seq, at } as const;
      if (known) return { ...changeLine(chat, messageId, change), lastSeq };
      const line: Line = { id: messageId, mine, text, ...change };
      return { ...chat, lines: place([...chat.lines, line]), lastSeq };
    }
    case "chat.move": {
      const { move } = event.data;
      return isMove(move) ? { ...chat, theirMove: act(chat.theirMove, move) } : chat;
    }
    case "chat.partner":
      return {
        ...chat,
        replaying: false,
        partnerAway: event.data.status === "reconnecting" ? event.data.deadline : undefined,
      };
    case "chat.resumed": {
      const restarted = chat.epoch !== event.data.epoch;
      return {
        ...chat,
        epoch: event.data.epoch,
        era: restarted ? chat.era + 1 : chat.era,
        lastSeq: restarted ? 0 : chat.lastSeq,
        gap: chat.gap || event.data.gap,
        replaying: true,
      };
    }
    case "chat.ended":
      return close(chat, event.data.reportUntil);
    default:
      return chat;
  }
}
