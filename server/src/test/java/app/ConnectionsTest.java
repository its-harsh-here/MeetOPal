package app;

import static org.assertj.core.api.Assertions.assertThat;

import app.people.People;
import app.platform.Params;
import java.sql.Timestamp;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.JsonNode;

class ConnectionsTest extends Scenario {
  @Autowired People people;

  // Recents

  @Test
  void aRecentKeepsTheIdentityFromThatChat() throws Exception {
    chatAndPart(a, b);
    a.call("PUT", "/api/session/identity", "{\"name\":\"Tiny Newt\",\"avatar\":\"newt\"}");
    assertThat(recentNames(b)).containsExactly("Cosmic Frog");
    assertThat(b.get("/api/recents").toString()).doesNotContain(idOf(a).toString());
  }

  @Test
  void aSixthPersonReplacesTheOldestAndARepeatMovesToTheTop() throws Exception {
    var met = new ArrayList<Stranger>();
    for (var name : List.of("Amber Bat", "Brave Bee", "Dusty Fern", "Fuzzy Fox", "Jolly Moth")) {
      met.add(arrive(name, "bat"));
      chatAndPart(met.getLast(), a);
    }
    assertThat(recentNames(a))
        .containsExactly("Jolly Moth", "Fuzzy Fox", "Dusty Fern", "Brave Bee", "Amber Bat");
    met.getFirst()
        .call("PUT", "/api/session/identity", "{\"name\":\"Amber Owl\",\"avatar\":\"owl\"}");
    chatAndPart(met.getFirst(), a);
    assertThat(recentNames(a))
        .as("a repeat takes no second place")
        .hasSize(5)
        .startsWith("Amber Owl");
    chatAndPart(b, a);
    assertThat(recentNames(a))
        .containsExactly("Zebra Fox", "Amber Owl", "Jolly Moth", "Fuzzy Fox", "Dusty Fern");
  }

  @Test
  void aChatWhereNobodySpokeIsNotRemembered() throws Exception {
    a.tab.end(match(a, b), false);
    a.tab.await("chat.ended");
    assertThat(recentNames(a)).isEmpty();
  }

  @Test
  void whatWasSaidBeforeARestartStillCounts() throws Exception {
    var chat = match(a, b);
    a.tab.say(chat, "hello");
    b.tab.await("chat.message");
    b.tab.drain();
    eventually(() -> count("chat where spoke") == 1);
    chats.leaseAcquired();
    chats.endCurrent(idOf(a), app.chat.EndReason.LEFT);
    assertThat(recentNames(b)).containsExactly("Cosmic Frog");
  }

  @Test
  void recentsExpireExactlyOnTime() throws Exception {
    chatAndPart(a, b);
    clock.advance(Params.RECENT_TTL.minus(MS));
    assertThat(recentNames(a)).hasSize(1);
    clock.advance(MS);
    assertThat(recentNames(a)).isEmpty();
    purge.run();
    assertThat(count("recent")).isZero();
  }

  // Requests

  @Test
  void bothMustAgreeBeforeTheyCanMessage() throws Exception {
    var chat = chatAndPart(a, b);
    a.tab.drain();
    b.tab.drain();
    assertThat(ask(a, chat)).isEqualTo(204);
    b.tab.await("home.changed");
    assertThat(recentState(a)).isEqualTo("requested");
    assertThat(recentState(b)).isEqualTo("asks_you");
    assertThat(b.get("/api/connections")).isEmpty();
    var request = b.get("/api/requests").get(0);
    assertThat(request.path("from").path("name").asString()).isEqualTo("Cosmic Frog");
    assertThat(answer(a, request, "accept"))
        .as("nobody can accept their own request")
        .isEqualTo(409);
    assertThat(answer(c, request, "accept")).isEqualTo(409);
    assertThat(answer(b, request, "accept")).isEqualTo(204);
    a.tab.await("home.changed");
    assertThat(a.get("/api/connections").get(0).path("partner").path("name").asString())
        .isEqualTo("Zebra Fox");
    assertThat(b.get("/api/requests")).isEmpty();
    assertThat(recentState(a)).isEqualTo("connected");
  }

  @Test
  void askingEachOtherConnects() throws Exception {
    var chat = chatAndPart(a, b);
    assertThat(ask(a, chat)).isEqualTo(204);
    assertThat(ask(b, chat)).isEqualTo(204);
    assertThat(count("connection")).isEqualTo(1);
    assertThat(count("connection_request")).isZero();
  }

  @Test
  void askingEachOtherAtTheSameMomentMakesOneConnection() throws Exception {
    var chat = chatAndPart(a, b);
    inLockOrder(() -> ask(a, chat), () -> ask(b, chat));
    assertThat(count("connection")).isEqualTo(1);
    assertThat(count("connection_request")).isZero();
  }

  @Test
  void aDeclineLooksLikeSilence() throws Exception {
    var chat = chatAndPart(a, b);
    ask(a, chat);
    a.tab.drain();
    assertThat(answer(b, b.get("/api/requests").get(0), "decline")).isEqualTo(204);
    assertThat(a.tab.drainTypes()).isEmpty();
    assertThat(recentState(a)).isEqualTo("requested");
    assertThat(b.get("/api/requests")).isEmpty();
    clock.advance(Params.REQUEST_TTL.minus(MS));
    assertThat(recentState(a)).isEqualTo("requested");
    clock.advance(MS);
    assertThat(recentState(a)).isEqualTo("no_response");
  }

  @Test
  void someoneWhoDeclinedCanChangeTheirMind() throws Exception {
    var chat = chatAndPart(a, b);
    ask(a, chat);
    answer(b, b.get("/api/requests").get(0), "decline");
    assertThat(ask(b, chat)).isEqualTo(204);
    assertThat(count("connection")).isEqualTo(1);
  }

  @Test
  void oneRequestPerEncounterEvenAfterItExpiredAndWasPurged() throws Exception {
    var chat = chatAndPart(a, b);
    ask(a, chat);
    assertThat(ask(a, chat)).as("repeating is harmless").isEqualTo(204);
    assertThat(count("connection_request")).isEqualTo(1);
    clock.advance(Params.REQUEST_TTL);
    var request = UUID.randomUUID();
    assertThat(b.get("/api/requests")).as("expired before any cleanup, %s", request).isEmpty();
    purge.run();
    assertThat(count("connection_request")).isZero();
    limits.clear();
    ask(a, chat);
    assertThat(count("connection_request")).isZero();
    var next = chatAndPart(a, b);
    ask(a, next);
    assertThat(count("connection_request")).as("a new encounter allows a new request").isEqualTo(1);
  }

  @Test
  void anExpiredRequestCannotBeAccepted() throws Exception {
    ask(a, chatAndPart(a, b));
    var request = b.get("/api/requests").get(0);
    clock.advance(Params.REQUEST_TTL);
    assertThat(answer(b, request, "accept")).isEqualTo(409);
    assertThat(count("connection")).isZero();
  }

  @Test
  void aRequestSurvivesWhenTheSenderDropsOffTheList() throws Exception {
    ask(a, chatAndPart(a, b));
    for (var name : List.of("Amber Bat", "Brave Bee", "Dusty Fern", "Fuzzy Fox", "Jolly Moth")) {
      chatAndPart(arrive(name, "bat"), b);
    }
    assertThat(recentNames(b)).doesNotContain("Cosmic Frog");
    assertThat(answer(b, b.get("/api/requests").get(0), "accept")).isEqualTo(204);
  }

  @Test
  void onlySomeoneYouMetCanBeAsked() throws Exception {
    var chat = chatAndPart(a, b);
    assertThat(ask(c, chat)).isEqualTo(409);
    assertThat(ask(a, UUID.randomUUID().toString())).isEqualTo(409);
  }

  @Test
  void whicheverComesFirstABlockAlwaysWinsOverAnAcceptance() throws Exception {
    for (boolean blockFirst : new boolean[] {true, false}) {
      var chat = chatAndPart(a, b);
      ask(a, chat);
      var request = b.get("/api/requests").get(0);
      Runnable accept = () -> answer(b, request, "accept");
      Runnable block = () -> assertThat(block(a, "CHAT", chat)).isEqualTo(204);
      inLockOrder(blockFirst ? block : accept, blockFirst ? accept : block);
      for (var table : List.of("connection", "connection_request", "recent")) {
        assertThat(count(table)).as("%s, block first: %s", table, blockFirst).isZero();
      }
      assertThat(ask(b, chat)).isEqualTo(409);
      db.sql("delete from block").update();
    }
  }

  @Test
  void twentyConnectionsAreTheLimit() throws Exception {
    for (int i = 0; i < Params.CONNECTION_MAX; i++) {
      var other = people.create(new app.people.Identity("Amber Bat", "bat")).person().id();
      var pair = app.platform.Pair.of(idOf(b), other);
      db.sql("insert into connection values (?, ?, ?, 'x', 'x', 'x', 'x', now())")
          .params(UUID.randomUUID(), pair.low(), pair.high())
          .update();
    }
    ask(a, chatAndPart(a, b));
    var request = b.get("/api/requests").get(0);
    assertThat(answer(b, request, "accept")).isEqualTo(409);
    assertThat(b.get("/api/requests")).as("still open").hasSize(1);
  }

  // Messages

  @Test
  void connectedPeopleMessageEachOtherAndNobodyElseCanLook() throws Exception {
    var connection = connect(a, b);
    a.tab.drain();
    b.tab.drain();
    var id = UUID.randomUUID();
    assertThat(write(a, connection, id, "see you tomorrow")).isEqualTo(200);
    var arrived = b.tab.await("connection.message");
    assertThat(arrived.path("text").asString()).isEqualTo("see you tomorrow");
    assertThat(write(a, connection, id, "see you tomorrow")).as("a retry").isEqualTo(200);
    assertThat(b.tab.drainTypes()).isEmpty();
    assertThat(texts(b, connection)).containsExactly("see you tomorrow");
    assertThat(c.call("GET", path(connection), null).statusCode()).isEqualTo(404);
    assertThat(write(c, connection, UUID.randomUUID(), "let me in")).isEqualTo(404);
    assertThat(b.get(path(connection)).toString())
        .doesNotContain(idOf(a).toString(), idOf(b).toString());
  }

  @Test
  void eachMessageExpiresByItselfEvenIfNothingCleansUp() throws Exception {
    var connection = connect(a, b);
    write(a, connection, UUID.randomUUID(), "first");
    clock.advance(Duration.ofHours(1));
    write(b, connection, UUID.randomUUID(), "second");
    clock.advance(Params.CONNECTION_MESSAGE_TTL.minusHours(1).minus(MS));
    assertThat(texts(a, connection)).containsExactly("first", "second");
    clock.advance(MS);
    assertThat(texts(a, connection)).containsExactly("second");
    a.connect();
    assertThat(texts(a, connection)).as("after reconnecting").containsExactly("second");
    assertThat(count("connection_message")).as("cleanup has not run").isEqualTo(2);
    clock.advance(Duration.ofHours(1));
    assertThat(texts(a, connection)).isEmpty();
    assertThat(a.get("/api/connections").get(0).path("lastAt").isNull()).isTrue();
    purge.run();
    assertThat(count("connection_message")).isZero();
  }

  @Test
  void messagesStayOutOfBackups() {
    assertThat(
            db.sql("select relpersistence::text from pg_class where relname = 'connection_message'")
                .query(String.class)
                .single())
        .as("u means unlogged")
        .isEqualTo("u");
  }

  @Test
  void onlyTheNewestTwoHundredAreKept() throws Exception {
    var connection = connect(a, b);
    var now = Timestamp.from(clock.instant());
    db.sql(
            """
            insert into connection_message
              (connection_id, sender_id, client_message_id, body, created_at, expires_at)
            select ?, ?, gen_random_uuid(), 'old ' || n, ?, ? from generate_series(1, 200) n
            """)
        .params(
            UUID.fromString(connection),
            idOf(a),
            now,
            Timestamp.from(clock.instant().plus(Params.CONNECTION_MESSAGE_TTL)))
        .update();
    write(b, connection, UUID.randomUUID(), "newest");
    assertThat(texts(a, connection)).hasSize(200).startsWith("old 2").endsWith("newest");
  }

  @Test
  void removingAConnectionEndsItForBoth() throws Exception {
    var connection = connect(a, b);
    write(a, connection, UUID.randomUUID(), "hello");
    assertThat(a.call("DELETE", "/api/connections/" + connection, null).statusCode())
        .isEqualTo(204);
    b.tab.await("home.changed");
    assertThat(write(b, connection, UUID.randomUUID(), "still there?")).isEqualTo(404);
    assertThat(b.call("GET", path(connection), null).statusCode()).isEqualTo(404);
    assertThat(count("connection_message")).isZero();
  }

  @Test
  void aMessageThatLosesTheRaceAgainstABlockIsRefused() throws Exception {
    var connection = connect(a, b);
    var status = new int[1];
    var writer =
        new TransactionTemplate(transactions)
            .execute(tx -> {
              db.sql("delete from connection").update();
              var thread =
                  Thread.ofVirtual()
                      .start(() -> status[0] = write(b, connection, UUID.randomUUID(), "too late"));
              awaitWaiting("locktype = 'transactionid'", 1);
              return thread;
            });
    assertThat(writer.join(Duration.ofSeconds(10))).isTrue();
    assertThat(status[0]).isEqualTo(404);
    assertThat(count("connection_message")).isZero();
  }

  @Test
  void blockingAConnectionRemovesEverythingBetweenThem() throws Exception {
    var connection = connect(a, b);
    write(b, connection, UUID.randomUUID(), "something awful");
    a.tab.drain();
    assertThat(report(a, "CONNECTION", connection, UUID.randomUUID(), true)).isEqualTo(204);
    assertThat(evidence()).containsExactly("something awful");
    for (var table : List.of("connection", "connection_message", "recent")) {
      assertThat(count(table)).as(table).isZero();
    }
    assertThat(write(b, connection, UUID.randomUUID(), "hey")).isEqualTo(404);
    assertThat(a.tab.drainTypes()).doesNotContain("connection.message");
  }

  @Test
  void aReportOnAConnectionCarriesOnlyWhatHasNotExpired() throws Exception {
    var connection = connect(a, b);
    write(b, connection, UUID.randomUUID(), "expired by then");
    clock.advance(Duration.ofHours(1));
    write(b, connection, UUID.randomUUID(), "still there");
    clock.advance(Params.CONNECTION_MESSAGE_TTL.minusHours(1));
    assertThat(report(a, "CONNECTION", connection, UUID.randomUUID(), false)).isEqualTo(204);
    assertThat(evidence()).containsExactly("still there");
  }

  @Test
  void peopleCanBeBlockedFromTheListAndFromARequest() throws Exception {
    var chat = chatAndPart(a, b);
    clock.advance(Params.ENDED_CHAT_TTL);
    purge.run(); // The chat record is gone; the recent entry is what is left.
    ask(a, chat);
    var request = b.get("/api/requests").get(0).path("id").asString();
    assertThat(block(b, "REQUEST", request)).isEqualTo(204);
    assertThat(recentNames(a)).isEmpty();
    var other = chatAndPart(a, c);
    clock.advance(Params.ENDED_CHAT_TTL);
    purge.run();
    assertThat(block(c, "RECENT", other)).isEqualTo(204);
    assertThat(recentNames(a)).isEmpty();
  }

  @Test
  void connectedPeopleAreNotMatchedAsStrangers() throws Exception {
    connect(a, b);
    clock.advance(Params.MATCH_REMATCH_COOLDOWN.plus(MS));
    a.tab.send("queue.join", "{}");
    a.tab.await("queue.waiting");
    b.tab.send("queue.join", "{}");
    b.tab.await("queue.waiting");
  }

  @Test
  void suspendedPeopleCannotReachAnyone() throws Exception {
    var connection = connect(a, b);
    var chat = chatAndPart(a, c);
    people.suspend(idOf(a), clock.instant().plus(Duration.ofHours(1)));
    assertThat(write(a, connection, UUID.randomUUID(), "hi")).isEqualTo(403);
    assertThat(ask(a, chat)).isEqualTo(403);
  }

  private String connect(Stranger x, Stranger y) throws Exception {
    var chat = chatAndPart(x, y);
    ask(x, chat);
    ask(y, chat);
    return x.get("/api/connections").get(0).path("id").asString();
  }

  private static int ask(Stranger who, String chat) {
    return post(who, "/api/requests", "{\"encounterId\":\"%s\"}".formatted(chat));
  }

  private static int answer(Stranger who, JsonNode request, String answer) {
    return post(who, "/api/requests/" + request.path("id").asString() + "/" + answer, "{}");
  }

  private static int write(Stranger who, String connection, UUID id, String text) {
    return post(
        who, path(connection), "{\"clientMessageId\":\"%s\",\"text\":\"%s\"}".formatted(id, text));
  }

  private static String path(String connection) {
    return "/api/connections/" + connection + "/messages";
  }

  private static List<String> texts(Stranger who, String connection) throws Exception {
    return who.get(path(connection))
        .path("messages")
        .valueStream()
        .map(m -> m.path("text").asString())
        .toList();
  }

  private static List<String> recentNames(Stranger who) throws Exception {
    return who.get("/api/recents")
        .valueStream()
        .map(r -> r.path("partner").path("name").asString())
        .toList();
  }

  private static String recentState(Stranger who) throws Exception {
    return who.get("/api/recents").get(0).path("state").asString();
  }
}
