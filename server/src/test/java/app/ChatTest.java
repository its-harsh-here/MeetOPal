package app;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import app.chat.Chats;
import app.chat.EndReason;
import app.matching.Matching;
import app.people.People;
import app.platform.Pair;
import app.platform.Params;
import app.platform.Purge;
import app.platform.RateLimiter;
import java.net.URI;
import java.sql.Timestamp;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletionException;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.TimeUnit;
import java.util.stream.IntStream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.simple.JdbcClient;
import tools.jackson.databind.JsonNode;

@DatabaseTest
class ChatTest {
  private static final Duration MS = Duration.ofMillis(1);
  @LocalServerPort int port;
  @Autowired JdbcClient db;
  @Autowired TestClock clock;
  @Autowired RateLimiter limits;
  @Autowired Matching matching;
  @Autowired Chats chats;
  @Autowired People people;
  @Autowired Purge purge;
  private final List<Stranger> strangers = new ArrayList<>();
  private Stranger a;
  private Stranger b;
  private Stranger c;

  @BeforeEach
  void threeStrangersArrive() throws Exception {
    limits.clear();
    db.sql("delete from chat").update();
    db.sql("delete from principal").update();
    chats.leaseAcquired();
    a = arrive("Cosmic Frog", "frog");
    b = arrive("Zebra Fox", "fox");
    c = arrive("Sleepy Owl", "owl");
  }

  @AfterEach
  void everyoneLeaves() {
    strangers.forEach(Stranger::close);
  }

  private Stranger arrive(String name, String avatar) throws Exception {
    var stranger = new Stranger(port, name, avatar);
    strangers.add(stranger);
    assertThat(stranger.connect().path("state").asString()).isEqualTo("idle");
    return stranger;
  }

  private String match(Stranger x, Stranger y) throws Exception {
    x.tab.send("queue.join", "{}");
    x.tab.await("queue.waiting");
    y.tab.send("queue.join", "{}");
    var chat = x.tab.await("chat.matched").path("chatId").asString();
    assertThat(y.tab.await("chat.matched").path("chatId").asString()).isEqualTo(chat);
    return chat;
  }

  // Matching

  @Test
  void twoPeopleMeetAndSeeEachOthersIdentity() throws Exception {
    a.tab.send("queue.join", "{}");
    a.tab.await("queue.waiting");
    b.tab.send("queue.join", "{}");
    var forA = a.tab.await("chat.matched");
    var forB = b.tab.await("chat.matched");
    assertThat(forA.path("partner").path("name").asString()).isEqualTo("Zebra Fox");
    assertThat(forB.path("partner").path("avatar").asString()).isEqualTo("frog");
    assertThat(forA.toString()).doesNotContain(idOf(b).toString());
    assertThat(a.get("/api/session").path("state").asString()).isEqualTo("chatting");
  }

  @Test
  void joiningTwiceIsHarmlessWhileWaitingAndAfterMatching() throws Exception {
    a.tab.send("queue.join", "{}");
    a.tab.send("queue.join", "{}");
    a.tab.await("queue.waiting");
    a.tab.await("queue.waiting");
    b.tab.send("queue.join", "{}");
    var chat = a.tab.await("chat.matched").path("chatId").asString();
    a.tab.send("queue.join", "{}");
    assertThat(a.tab.await("chat.matched").path("chatId").asString()).isEqualTo(chat);
    c.tab.send("queue.join", "{}");
    c.tab.await("queue.waiting");
    assertThat(activeSeats()).isEqualTo(2);
  }

  @Test
  void racingJoinsNeverPutAnyoneInTwoChats() throws Exception {
    var ids = List.of(idOf(a), idOf(a), idOf(b), idOf(c));
    for (int round = 0; round < 40; round++) {
      var start = new CyclicBarrier(ids.size());
      var threads =
          ids.stream()
              .map(id ->
                  Thread.ofVirtual()
                      .start(() -> {
                        try {
                          start.await();
                          matching.join(id);
                        } catch (Exception e) {
                          throw new IllegalStateException(e);
                        }
                      }))
              .toList();
      for (var thread : threads) assertThat(thread.join(Duration.ofSeconds(10))).isTrue();
      assertThat(activeSeats()).as("exactly one pair in round %d", round).isEqualTo(2);
      for (var id : ids) {
        chats.endCurrent(id, EndReason.LEFT);
        matching.leave(id);
      }
      clock.advance(Params.MATCH_REMATCH_COOLDOWN);
    }
  }

  @Test
  void theDatabaseRefusesASecondActiveChatEvenWithoutTheLock() throws Exception {
    match(a, b);
    var stray = UUID.randomUUID();
    var pair = Pair.of(idOf(a), idOf(c));
    db.sql("insert into chat (id, low_id, high_id, started_at) values (?, ?, ?, now())")
        .params(stray, pair.low(), pair.high())
        .update();
    assertThatThrownBy(() ->
            db.sql("insert into chat_member values (?, ?, 'x', 'x', true)")
                .params(stray, idOf(a))
                .update())
        .isInstanceOf(DuplicateKeyException.class);
  }

  @Test
  void peopleWhoBlockedEachOtherAreNotMatched() throws Exception {
    var pair = Pair.of(idOf(a), idOf(b));
    db.sql("insert into block values (?, ?, ?, now())")
        .params(pair.low(), pair.high(), idOf(b))
        .update();
    a.tab.send("queue.join", "{}");
    a.tab.await("queue.waiting");
    clock.advance(MS); // Someone who joins in the same millisecond is not later.
    b.tab.send("queue.join", "{}");
    b.tab.await("queue.waiting");
    c.tab.send("queue.join", "{}");
    assertThat(c.tab.await("chat.matched").path("partner").path("name").asString())
        .as("first come, first served")
        .isEqualTo("Cosmic Frog");
  }

  @Test
  void aPairWaitsOutTheCooldownAndIsThenMatchedAgain() throws Exception {
    a.tab.end(match(a, b), false);
    a.tab.await("chat.ended");
    b.tab.await("chat.ended");
    a.tab.send("queue.join", "{}");
    b.tab.send("queue.join", "{}");
    a.tab.await("queue.waiting");
    b.tab.await("queue.waiting");
    // Stay inside the queue's own limit by joining again just before the cooldown ends.
    clock.advance(Params.MATCH_REMATCH_COOLDOWN.minus(MS));
    db.sql("update queue_entry set enqueued_at = ?")
        .param(Timestamp.from(clock.instant()))
        .update();
    matching.tick();
    assertThat(activeSeats()).isZero();
    clock.advance(MS);
    matching.tick();
    a.tab.await("chat.matched");
    b.tab.await("chat.matched");
  }

  @Test
  void waitingEndsExactlyAtTheLimit() throws Exception {
    a.tab.send("queue.join", "{}");
    a.tab.await("queue.waiting");
    clock.advance(Params.QUEUE_MAX_WAIT.minus(MS));
    matching.tick();
    assertThat(a.tab.drainTypes()).isEmpty();
    clock.advance(MS);
    matching.tick();
    a.tab.await("queue.timed_out");
    assertThat(a.get("/api/session").path("state").asString()).isEqualTo("idle");
  }

  @Test
  void cancellingOrVanishingLeavesTheQueue() throws Exception {
    a.tab.send("queue.join", "{}");
    a.tab.await("queue.waiting");
    a.tab.send("queue.leave", "{}");
    a.tab.drain();
    b.tab.send("queue.join", "{}");
    b.tab.await("queue.waiting");
    b.tab.drop();
    eventually(() -> count("queue_entry") == 0);
    c.tab.send("queue.join", "{}");
    c.tab.await("queue.waiting");
  }

  @Test
  void identityIsFixedWhileWaitingOrChatting() throws Exception {
    a.tab.send("queue.join", "{}");
    a.tab.await("queue.waiting");
    var change = "{\"name\":\"Tiny Newt\",\"avatar\":\"newt\"}";
    assertThat(a.call("PUT", "/api/session/identity", change).statusCode()).isEqualTo(409);
    a.tab.send("queue.leave", "{}");
    a.tab.drain();
    assertThat(a.call("PUT", "/api/session/identity", change).statusCode()).isEqualTo(200);
  }

  @Test
  void suspendedPeopleCannotJoin() throws Exception {
    people.suspend(idOf(a), clock.instant().plus(Duration.ofHours(1)));
    a.tab.send("queue.join", "{}");
    assertThat(a.tab.await("error").path("code").asString()).isEqualTo("suspended");
    clock.advance(Duration.ofHours(1));
    a.tab.send("queue.join", "{}");
    a.tab.await("queue.waiting");
  }

  // Talking

  @Test
  void messagesArriveInOrderAndAreAcknowledged() throws Exception {
    var chat = match(a, b);
    for (int i = 1; i <= 5; i++) {
      a.tab.say(chat, "line " + i);
      assertThat(a.tab.await("chat.accepted").path("seq").asInt()).isEqualTo(i);
    }
    for (int i = 1; i <= 5; i++) {
      var message = b.tab.await("chat.message");
      assertThat(message.path("text").asString()).isEqualTo("line " + i);
      assertThat(message.path("seq").asInt()).isEqualTo(i);
      assertThat(message.path("mine").asBoolean()).isFalse();
    }
    b.tab.say(chat, "reply");
    assertThat(a.tab.await("chat.message").path("seq").asInt()).isEqualTo(6);
  }

  @Test
  void everyScriptAndEmojiArrivesIntact() throws Exception {
    var chat = match(a, b);
    for (var text : List.of("é", "नमस्ते", "こんにちは", "سلام", "👩‍🚀🦊", "a\nb")) {
      a.tab.say(chat, text);
      assertThat(b.tab.await("chat.message").path("text").asString()).isEqualTo(text);
    }
  }

  @Test
  void aBinaryOrOversizedFrameClosesTheSocket() throws Exception {
    a.tab.socket.sendBinary(java.nio.ByteBuffer.wrap(new byte[] {1}), true).join();
    assertThat(a.tab.closed.get(5, TimeUnit.SECONDS)).isEqualTo(1003);
    b.tab.socket.sendText("x".repeat(Params.FRAME_MAX_BYTES + 1), true).join();
    assertThat(b.tab.closed.get(5, TimeUnit.SECONDS)).isEqualTo(1009);
  }

  @Test
  void aRetriedMessageIsDeliveredOnce() throws Exception {
    var chat = match(a, b);
    var id = UUID.randomUUID();
    a.tab.say(chat, id, "once");
    a.tab.say(chat, id, "once");
    assertThat(a.tab.await("chat.accepted")).isEqualTo(a.tab.await("chat.accepted"));
    b.tab.await("chat.message");
    assertThat(b.tab.drainTypes()).isEmpty();
  }

  @Test
  void unacceptableTextIsRefusedWithAReason() throws Exception {
    var chat = match(a, b);
    a.tab.say(chat, " \u0000\u202E ");
    assertThat(a.tab.await("chat.rejected").path("code").asString()).isEqualTo("empty");
    a.tab.say(chat, "é".repeat(Params.MESSAGE_MAX + 1));
    assertThat(a.tab.await("chat.rejected").path("code").asString()).isEqualTo("too_long");
    a.tab.say(chat, "🦊".repeat(Params.MESSAGE_MAX));
    a.tab.await("chat.accepted");
    a.tab.say(chat, "<b>hi</b>\n\u202Eevil\u0007");
    b.tab.await("chat.message");
    assertThat(b.tab.await("chat.message").path("text").asString()).isEqualTo("<b>hi</b>\nevil");
  }

  @Test
  void floodingIsRefusedAndRecovers() throws Exception {
    var chat = match(a, b);
    for (int i = 0; i < 8; i++) a.tab.say(chat, "fast");
    a.tab.say(chat, "too fast");
    assertThat(a.tab.await("chat.rejected").path("code").asString()).isEqualTo("slow_down");
    clock.advance(Duration.ofSeconds(1));
    a.tab.say(chat, "calm");
    a.tab.await("chat.accepted");
  }

  @Test
  void nothingSaidIsWrittenToTheDatabase() throws Exception {
    var chat = match(a, b);
    a.tab.say(chat, "MARKER-4711");
    b.tab.await("chat.message");
    a.tab.end(chat, false);
    b.tab.await("chat.ended");
    var tables =
        db.sql("select tablename from pg_tables where schemaname = 'public'")
            .query(String.class)
            .list();
    assertThat(tables).contains("chat", "chat_member", "principal");
    for (var table : tables) {
      assertThat(
              db.sql("select count(*) from " + table + " t where t::text like '%MARKER-4711%'")
                  .query(Integer.class)
                  .single())
          .as(table)
          .isZero();
    }
  }

  // Leaving

  @Test
  void skippingMovesOnAndLateEventsTouchNobody() throws Exception {
    var old = match(a, b);
    a.tab.say(old, "hello b");
    b.tab.await("chat.message");
    c.tab.send("queue.join", "{}");
    c.tab.await("queue.waiting");
    a.tab.end(old, true);
    var next = a.tab.await("chat.matched").path("chatId").asString();
    assertThat(next).isNotEqualTo(old);
    c.tab.await("chat.matched");
    b.tab.await("chat.ended");

    a.tab.say(old, "delayed");
    a.tab.end(old, false);
    b.tab.say(old, "delayed too");
    b.tab.end(next, false); // Not b's chat.
    assertThat(a.tab.await("chat.rejected").path("code").asString()).isEqualTo("chat_ended");
    assertThat(b.tab.await("chat.rejected").path("code").asString()).isEqualTo("chat_ended");
    assertThat(b.tab.await("error").path("code").asString()).isEqualTo("stale_chat");
    a.tab.drain();
    assertThat(c.tab.drainTypes()).isEmpty();
    a.tab.say(next, "hello c");
    assertThat(c.tab.await("chat.message").path("text").asString()).isEqualTo("hello c");
  }

  @Test
  void anEndThatCannotBeSavedDoesNotEndTheChat() throws Exception {
    var chat = match(a, b);
    assertThatThrownBy(() ->
            chats.endWith(
                UUID.fromString(chat),
                EndReason.LEFT,
                () -> {
                  throw new IllegalStateException("could not save");
                }))
        .isInstanceOf(IllegalStateException.class);
    a.tab.say(chat, "still here");
    assertThat(b.tab.await("chat.message").path("text").asString()).isEqualTo("still here");
  }

  // Coming back

  @Test
  void aLostConnectionCanBeResumedUntilTheGraceEnds() throws Exception {
    var chat = match(a, b);
    var epoch = epochOf(b);
    a.tab.say(chat, "one");
    b.tab.await("chat.message");
    b.tab.drop();
    assertThat(a.tab.await("chat.partner").path("status").asString()).isEqualTo("reconnecting");
    a.tab.say(chat, "two");
    a.tab.await("chat.accepted");
    clock.advance(Params.CHAT_RECONNECT_GRACE.minus(MS));
    chats.tick();
    assertThat(b.connect().path("chat").path("chatId").asString()).isEqualTo(chat);
    b.tab.resume(chat, epoch, 1);
    assertThat(b.tab.await("chat.resumed").path("gap").asBoolean()).isFalse();
    assertThat(b.tab.await("chat.message").path("text").asString()).isEqualTo("two");
    assertThat(a.tab.await("chat.partner").path("status").asString()).isEqualTo("connected");
  }

  @Test
  void theChatEndsExactlyWhenTheGraceEnds() throws Exception {
    match(a, b);
    b.tab.drop();
    a.tab.await("chat.partner");
    clock.advance(Params.CHAT_RECONNECT_GRACE);
    chats.tick();
    a.tab.await("chat.ended");
    assertThat(b.connect().path("state").asString()).isEqualTo("idle");
  }

  @Test
  void aRefreshedPageGetsTheRecentConversationBack() throws Exception {
    var chat = match(a, b);
    for (int i = 1; i <= Params.CHAT_BUFFER + 1; i++) {
      (i % 2 == 0 ? a : b).tab.say(chat, "line " + i);
      (i % 2 == 0 ? a : b).tab.await("chat.accepted");
      clock.advance(Duration.ofSeconds(1));
    }
    a.connect();
    a.tab.resume(chat, "", 0);
    assertThat(a.tab.await("chat.resumed").path("gap").asBoolean())
        .as("the oldest line is gone")
        .isTrue();
    var lines = a.tab.drain().stream().filter(e -> type(e).equals("chat.message")).toList();
    assertThat(lines).hasSize(Params.CHAT_BUFFER);
    assertThat(lines.getFirst().path("data").path("text").asString()).isEqualTo("line 2");
    assertThat(lines.getFirst().path("data").path("mine").asBoolean()).isTrue();
  }

  @Test
  void theNewestTabTakesOverAndTheOldOneCanDoNothing() throws Exception {
    var chat = match(a, b);
    var old = a.tab;
    a.connect();
    assertThat(old.closed.get(5, TimeUnit.SECONDS)).isEqualTo(4009);
    a.tab.resume(chat, "", 0);
    a.tab.await("chat.resumed");
    assertThat(b.tab.drainTypes()).as("b notices nothing").isEmpty();
    a.tab.say(chat, "from the new tab");
    b.tab.await("chat.message");
  }

  @Test
  void aRestartKeepsTheChatButNotTheText() throws Exception {
    var chat = match(a, b);
    a.tab.say(chat, "before");
    b.tab.await("chat.message");
    chats.leaseAcquired(); // What a new process does first.
    a.connect();
    a.tab.resume(chat, "epoch-of-the-old-process", 1);
    assertThat(a.tab.await("chat.resumed").path("gap").asBoolean()).isTrue();
    assertThat(a.tab.await("chat.partner").path("status").asString()).isEqualTo("reconnecting");
    b.connect();
    b.tab.resume(chat, "epoch-of-the-old-process", 1);
    assertThat(a.tab.await("chat.partner").path("status").asString()).isEqualTo("connected");
    a.tab.say(chat, "after");
    assertThat(b.tab.await("chat.message").path("text").asString()).isEqualTo("after");
  }

  @Test
  void afterARestartAbsentPeopleAreGivenUpOn() throws Exception {
    match(a, b);
    chats.leaseAcquired();
    clock.advance(Params.CHAT_RESTART_GRACE.minus(MS));
    chats.tick();
    assertThat(activeSeats()).isEqualTo(2);
    clock.advance(MS);
    chats.tick();
    assertThat(activeSeats()).isZero();
  }

  @Test
  void aSilentChatEnds() throws Exception {
    match(a, b);
    clock.advance(Params.CHAT_IDLE_END);
    chats.tick();
    a.tab.await("chat.ended");
    b.tab.await("chat.ended");
  }

  @Test
  void whenASessionExpiresItsSocketClosesAndThePartnerIsTold() throws Exception {
    match(a, b);
    db.sql("update principal set absolute_expires_at = ? where id = ?")
        .params(Timestamp.from(clock.instant()), idOf(a))
        .update();
    purge.run();
    assertThat(a.tab.closed.get(5, TimeUnit.SECONDS)).isEqualTo(4001);
    b.tab.await("chat.ended");
  }

  @Test
  void endedChatRecordsAreDeletedAfterAnHour() throws Exception {
    a.tab.end(match(a, b), false);
    a.tab.await("chat.ended");
    clock.advance(Params.ENDED_CHAT_TTL.minus(MS));
    purge.run();
    assertThat(count("chat")).isEqualTo(1);
    clock.advance(MS);
    purge.run();
    assertThat(count("chat")).isZero();
    assertThat(count("chat_member")).isZero();
  }

  // The door

  @Test
  void socketsNeedOurOriginAndASession() {
    assertThat(refusal(null, a.cookie)).contains("403");
    assertThat(refusal("https://evil.example", a.cookie)).contains("403");
    assertThat(refusal(Stranger.ORIGIN, null)).contains("401");
    assertThat(refusal(Stranger.ORIGIN, "__Host-sid=" + "x".repeat(43))).contains("401");
  }

  @Test
  void malformedEventsGetAnErrorAndKeepTheSocketOpen() throws Exception {
    a.tab.socket.sendText("not json", true).join();
    a.tab.send("chat.explode", "{}");
    a.tab.send("chat.send", "{\"chatId\":\"1\"}");
    a.tab.send("chat.end", "{\"chatId\":\"%s\"}".formatted(UUID.randomUUID()));
    var codes = a.tab.drain().stream().map(e -> e.path("data").path("code").asString()).toList();
    assertThat(codes)
        .containsExactly("invalid_request", "invalid_request", "invalid_request", "stale_chat");
  }

  private String refusal(String origin, String cookie) {
    var builder = Stranger.HTTP.newWebSocketBuilder();
    if (origin != null) builder.header("Origin", origin);
    if (cookie != null) builder.header("Cookie", cookie);
    try {
      builder.buildAsync(URI.create("ws://localhost:" + port + "/ws"), new Stranger.Tab()).join();
      return "accepted";
    } catch (CompletionException e) {
      return e.getCause() instanceof java.net.http.WebSocketHandshakeException h
          ? String.valueOf(h.getResponse().statusCode())
          : e.toString();
    }
  }

  private UUID idOf(Stranger stranger) throws Exception {
    var name = stranger.get("/api/session").path("identity").path("name").asString();
    return db.sql("select id from principal where name = ?").param(name).query(UUID.class).single();
  }

  private String epochOf(Stranger stranger) throws Exception {
    stranger.connect();
    var chat = chats.currentFor(idOf(stranger)).orElseThrow();
    stranger.tab.resume(chat.chatId().toString(), chat.epoch(), 0);
    stranger.tab.await("chat.resumed");
    return chat.epoch();
  }

  private int activeSeats() {
    return db.sql("select count(*) from chat_member where active").query(Integer.class).single();
  }

  private int count(String table) {
    return db.sql("select count(*) from " + table).query(Integer.class).single();
  }

  private static String type(JsonNode event) {
    return event.path("type").asString();
  }

  /** For effects of a dropped connection, which the server notices in its own time. */
  private static void eventually(java.util.function.BooleanSupplier condition) throws Exception {
    for (int i : IntStream.range(0, 100).toArray()) {
      if (condition.getAsBoolean()) return;
      Thread.sleep(20);
    }
    throw new AssertionError("did not happen within 2 seconds");
  }
}
