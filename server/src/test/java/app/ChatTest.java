package app;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import app.chat.EndReason;
import app.people.People;
import app.platform.Pair;
import app.platform.Params;
import java.net.URI;
import java.sql.Timestamp;
import java.time.Duration;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletionException;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DuplicateKeyException;
import tools.jackson.databind.JsonNode;

class ChatTest extends Scenario {
  @Autowired People people;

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
  void movesAreShownLiveButNeverKeptOrRepeated() throws Exception {
    var chat = match(a, b);
    a.tab.send("chat.move", "{\"chatId\":\"%s\",\"move\":\"WAVE\"}".formatted(chat));
    assertThat(b.tab.await("chat.move").path("move").asString()).isEqualTo("WAVE");
    a.tab.send("chat.move", "{\"chatId\":\"%s\",\"move\":\"rude words\"}".formatted(chat));
    assertThat(a.tab.await("error").path("code").asString()).isEqualTo("invalid_request");
    c.tab.send("chat.move", "{\"chatId\":\"%s\",\"move\":\"WAVE\"}".formatted(chat));
    assertThat(c.tab.await("error").path("code").asString()).isEqualTo("stale_chat");
    for (int i = 0; i < 20; i++) {
      a.tab.send("chat.move", "{\"chatId\":\"%s\",\"move\":\"BOOP\"}".formatted(chat));
    }
    a.tab.drain();
    assertThat(b.tab.drainTypes()).as("the rest were dropped").hasSize(5);
    b.connect();
    b.tab.resume(chat, "", 0);
    assertThat(b.tab.drainTypes()).doesNotContain("chat.move");
  }

  @Test
  void reactionsBelongToTheOthersMessagesAndSurviveARefresh() throws Exception {
    var chat = match(a, b);
    var id = a.tab.say(chat, "a joke");
    b.tab.await("chat.message");
    b.tab.send("chat.react", react(chat, id, "\"LAUGH\""));
    assertThat(a.tab.await("chat.reaction").path("reaction").asString()).isEqualTo("LAUGH");
    assertThat(b.tab.await("chat.reaction").path("mine").asBoolean()).isTrue();
    a.tab.send("chat.react", react(chat, id, "\"HEART\"")); // Not to one's own message.
    assertThat(a.tab.drainTypes()).isEmpty();
    a.connect();
    a.tab.resume(chat, "", 0);
    assertThat(a.tab.await("chat.message").path("theirReaction").asString()).isEqualTo("LAUGH");
    var epoch = epochOf(a);
    a.tab.drain();
    // This page has the message already, but may have missed the reaction.
    a.tab.resume(chat, epoch, 1);
    assertThat(a.tab.await("chat.reaction").path("reaction").asString()).isEqualTo("LAUGH");
    b.tab.send("chat.react", react(chat, id, "null"));
    assertThat(a.tab.await("chat.reaction").path("reaction").isNull()).isTrue();
    b.tab.send("chat.react", react(chat, id, "\"rude words\""));
    assertThat(b.tab.await("error").path("code").asString()).isEqualTo("invalid_request");
  }

  @Test
  void theTableIsSharedButHiddenChoicesStayHidden() throws Exception {
    var chat = match(a, b);
    a.tab.send("table.start", "{\"chatId\":\"%s\",\"kind\":\"SNAP\"}".formatted(chat));
    int round = a.tab.await("chat.table").path("table").path("round").asInt();
    b.tab.await("chat.table");
    a.tab.send("table.play", choice(chat, round, 0));
    a.tab.await("chat.table");
    var peek = b.tab.await("chat.table").path("table");
    assertThat(peek.path("theyChose").asBoolean()).isTrue();
    assertThat(peek.path("theirs").isNull()).as("b cannot see what a chose").isTrue();
    b.tab.drop();
    b.connect();
    b.tab.resume(chat, "", 0);
    assertThat(b.tab.await("chat.table").path("table").path("round").asInt())
        .as("the game survives a refresh")
        .isEqualTo(round);
    b.tab.send("table.play", choice(chat, round, 1));
    assertThat(b.tab.await("chat.table").path("table").path("result").asInt()).isEqualTo(-1);
    b.tab.send("table.play", choice(chat, round, 1));
    assertThat(b.tab.await("chat.table").path("table").path("theirWins").asInt()).isEqualTo(1);
    c.tab.send("table.play", choice(chat, round, 1));
    assertThat(c.tab.await("error").path("code").asString()).isEqualTo("stale_chat");
    a.tab.send("table.clear", "{\"chatId\":\"%s\"}".formatted(chat));
    assertThat(b.tab.await("chat.table").path("table").isNull()).isTrue();
  }

  @Test
  void writingIsOnlyAHintToTheOtherPerson() throws Exception {
    var chat = match(a, b);
    a.tab.send("chat.writing", "{\"chatId\":\"%s\"}".formatted(chat));
    b.tab.await("chat.writing");
    assertThat(a.tab.drainTypes()).isEmpty();
  }

  private static String react(String chat, UUID message, String reaction) {
    return "{\"chatId\":\"%s\",\"messageId\":\"%s\",\"reaction\":%s}"
        .formatted(chat, message, reaction);
  }

  private static String choice(String chat, int round, int choice) {
    return "{\"chatId\":\"%s\",\"round\":%d,\"choice\":%d}".formatted(chat, round, choice);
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

  private String epochOf(Stranger stranger) throws Exception {
    stranger.connect();
    var chat = chats.currentFor(idOf(stranger)).orElseThrow();
    stranger.tab.resume(chat.chatId().toString(), chat.epoch(), 0);
    stranger.tab.await("chat.resumed");
    return chat.epoch();
  }

  private static String type(JsonNode event) {
    return event.path("type").asString();
  }
}
