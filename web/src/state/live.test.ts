import { expect, test } from "vitest";
import { INITIAL, type Live, type LocalEvent, reduce, type ServerEvent } from "./live";

const partner = { name: "Zebra Fox", avatar: "fox" };
const matched = (chatId = "c1", epoch = "e1") =>
  ({ type: "chat.matched", data: { chatId, epoch, partner } }) as const;
const message = (seq: number, text: string, chatId = "c1", id = `m${seq}`) =>
  ({
    type: "chat.message",
    data: { chatId, seq, messageId: id, mine: false, text, at: "2027-01-01T00:00:00Z" },
  }) as const;
const run = (...events: (ServerEvent | LocalEvent)[]): Live => events.reduce(reduce, INITIAL);
const texts = (live: Live) => live.chat?.lines.map((line) => line.text);

test("lines appear in the server's order, with unsent ones last", () => {
  const live = run(
    matched(),
    { type: "local.say", id: "x", text: "mine" },
    message(2, "second"),
    message(1, "first"),
  );
  expect(texts(live)).toEqual(["first", "second", "mine"]);
  const accepted = reduce(live, {
    type: "chat.accepted",
    data: { chatId: "c1", clientMessageId: "x", seq: 3, at: "2027-01-01T00:00:01Z" },
  });
  expect(accepted.chat?.lines.at(-1)).toMatchObject({ status: "sent", text: "mine" });
  expect(accepted.chat?.lastSeq).toBe(3);
});

test("a repeated message is shown once", () => {
  expect(texts(run(matched(), message(1, "hi"), message(1, "hi")))).toEqual(["hi"]);
});

test("nothing from an earlier chat reaches the next one", () => {
  const live = run(matched("old"), { type: "local.joining" }, matched("new"));
  const late: ServerEvent[] = [
    message(1, "late", "old"),
    { type: "chat.ended", data: { chatId: "old", reportUntil: "" } },
    { type: "chat.partner", data: { chatId: "old", status: "reconnecting" } },
  ];
  expect(late.reduce(reduce, live)).toEqual(live);
});

test("after a server restart, new messages still come after old ones", () => {
  const live = run(
    matched(),
    message(1, "before 1"),
    message(2, "before 2"),
    { type: "chat.resumed", data: { chatId: "c1", epoch: "e2", gap: true } },
    message(1, "after", "c1", "n1"),
  );
  expect(texts(live)).toEqual(["before 1", "before 2", "after"]);
  expect(live.chat).toMatchObject({ gap: true, lastSeq: 1, epoch: "e2" });
});

test("when a chat ends, unsent messages say so and nothing more can be written", () => {
  const live = run(
    matched(),
    { type: "local.say", id: "x", text: "too late" },
    { type: "chat.ended", data: { chatId: "c1", reportUntil: "2027-01-01T00:05:00Z" } },
    { type: "local.say", id: "y", text: "later still" },
  );
  expect(live.chat?.lines).toHaveLength(1);
  expect(live.chat?.lines[0]).toMatchObject({ status: "failed", reason: "chat_ended" });
});

test("a message from a connection counts as unread until it is viewed", () => {
  const arrived = {
    type: "connection.message",
    data: { connectionId: "k", messageId: "m", text: "hi", at: "", expiresAt: "" },
  } as const;
  const live = run(arrived, arrived);
  expect(live.unread).toEqual(["k"]);
  expect(reduce(live, { type: "local.viewed", connectionId: "k" }).unread).toEqual([]);
});

test("the greeting overrides what this tab believed", () => {
  const chatting = run(matched());
  const gone = reduce(chatting, { type: "session.ready", data: { state: "idle" } });
  expect(gone.chat?.ended).toBeDefined();
  const other = reduce(chatting, {
    type: "session.ready",
    data: { state: "chatting", chat: matched("c2").data },
  });
  expect(other.chat?.id).toBe("c2");
});

test("reactions land on their message, can be taken back, and end with the chat", () => {
  const reaction = (mine: boolean, value: "LAUGH" | null) =>
    ({
      type: "chat.reaction",
      data: { chatId: "c1", messageId: "m1", mine, reaction: value },
    }) as const;
  let live = run(matched(), message(1, "hi"), reaction(false, "LAUGH"));
  expect(live.chat?.lines[0]).toMatchObject({ theirReaction: "LAUGH", status: "sent" });
  expect(live.chat?.reacted).toEqual({ reaction: "LAUGH", count: 1 });
  live = reduce(live, reaction(false, null));
  expect(live.chat?.lines[0]?.theirReaction).toBeNull();
  live = reduce(live, { type: "chat.ended", data: { chatId: "c1", reportUntil: "" } });
  expect(reduce(live, { type: "local.react", id: "m1", reaction: "LAUGH" })).toBe(live);
});

test("writing stops being shown once they have written", () => {
  const writing = { type: "chat.writing", data: { chatId: "c1" } } as const;
  expect(run(matched(), writing, writing).chat?.writing).toBe(2);
  expect(run(matched(), writing, message(1, "hi")).chat?.writing).toBe(0);
});
