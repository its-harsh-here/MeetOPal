import { afterEach, beforeEach, expect, test, vi } from "vitest";
import { LiveClient } from "./LiveClient";

class FakeSocket {
  static OPEN = 1;
  static all: FakeSocket[] = [];
  readyState = 1;
  sent: { type: string; data: Record<string, unknown> }[] = [];
  onmessage: (event: { data: string }) => void = () => {};
  onclose: (event: { code: number }) => void = () => {};
  constructor() {
    FakeSocket.all.push(this);
  }
  send(text: string) {
    this.sent.push(JSON.parse(text));
  }
  close() {
    this.readyState = 3;
  }
  hear(type: string, data: object = {}) {
    this.onmessage({ data: JSON.stringify({ type, data }) });
  }
  drop(code = 1006) {
    this.readyState = 3;
    this.onclose({ code });
  }
  types() {
    return this.sent.map((event) => event.type);
  }
}

const latest = () => FakeSocket.all.at(-1) as FakeSocket;
const chat = { chatId: "c1", epoch: "e1", partner: { name: "Zebra Fox", avatar: "fox" } };
let client: LiveClient;

beforeEach(() => {
  vi.useFakeTimers();
  vi.stubGlobal("WebSocket", FakeSocket);
  FakeSocket.all = [];
  client = new LiveClient("ws://test/ws");
  client.connect();
  latest().hear("session.ready", { state: "idle" });
});
afterEach(() => {
  client.disconnect();
  vi.useRealTimers();
  vi.unstubAllGlobals();
});

function comeBack(greeting: object) {
  latest().drop();
  vi.advanceTimersByTime(20_000);
  latest().hear("session.ready", greeting);
}

test("an unacknowledged message is sent again with the same id", () => {
  latest().hear("chat.matched", chat);
  client.say("hello");
  const first = latest().sent.at(-1);
  vi.advanceTimersByTime(10_000);
  expect(latest().sent.at(-1)).toEqual(first);
  latest().hear("chat.accepted", {
    chatId: "c1",
    clientMessageId: first?.data.clientMessageId,
    seq: 1,
    at: "",
  });
  const count = latest().sent.length;
  vi.advanceTimersByTime(60_000);
  expect(latest().sent).toHaveLength(count);
});

test("after a lost connection it resumes and repeats what was not confirmed", () => {
  latest().hear("chat.matched", chat);
  latest().hear("chat.message", { chatId: "c1", seq: 4, messageId: "m", mine: false, text: "x" });
  latest().drop();
  client.say("while offline");
  vi.advanceTimersByTime(1_000);
  latest().hear("session.ready", { state: "chatting", chat });
  expect(latest().sent[0]).toEqual({
    type: "chat.resume",
    data: { chatId: "c1", epoch: "e1", lastSeq: 4 },
  });
  expect(latest().sent[1]).toMatchObject({ type: "chat.send", data: { text: "while offline" } });
});

test("someone who was waiting joins again after a lost connection", () => {
  client.join();
  latest().hear("queue.waiting", { since: "2027-01-01T00:00:00Z" });
  comeBack({ state: "idle" });
  expect(latest().types()).toEqual(["queue.join"]);
});

test("a skip that never reached the server is repeated, not forgotten", () => {
  latest().hear("chat.matched", chat);
  latest().readyState = 3;
  client.skip();
  comeBack({ state: "chatting", chat });
  expect(latest().sent).toEqual([{ type: "chat.end", data: { chatId: "c1", requeue: true } }]);
  expect(client.snapshot().activity).toBe("waiting");
});

test("a tab that was replaced does not fight to come back", () => {
  latest().drop(4009);
  vi.advanceTimersByTime(60_000);
  expect(FakeSocket.all).toHaveLength(1);
  expect(client.snapshot().link).toBe("elsewhere");
  client.connect();
  expect(FakeSocket.all).toHaveLength(2);
});

test("a dead link is noticed when the person returns to the page", () => {
  client.check();
  expect(latest().types()).toEqual(["ping"]);
  vi.advanceTimersByTime(5_000);
  expect(client.snapshot().link).toBe("lost");
});

test("reconnecting slows down instead of hammering the server", () => {
  for (let i = 0; i < 12; i++) {
    latest().drop();
    vi.advanceTimersByTime(15_000);
  }
  const before = FakeSocket.all.length;
  latest().drop();
  vi.advanceTimersByTime(7_400);
  expect(FakeSocket.all).toHaveLength(before);
});
