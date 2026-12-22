package app;

import static org.assertj.core.api.Assertions.assertThat;

import app.chat.Chats;
import app.matching.Matching;
import app.platform.Params;
import app.platform.Purge;
import app.platform.RateLimiter;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CyclicBarrier;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

@DatabaseTest
class SafetyTest {
  @LocalServerPort int port;
  @Autowired JdbcClient db;
  @Autowired TestClock clock;
  @Autowired RateLimiter limits;
  @Autowired Matching matching;
  @Autowired Chats chats;
  @Autowired Purge purge;
  @Autowired PlatformTransactionManager transactions;
  private final List<Stranger> strangers = new ArrayList<>();
  private Stranger a;
  private Stranger b;
  private Stranger c;

  @BeforeEach
  void threeStrangersArrive() throws Exception {
    limits.clear();
    for (var table : List.of("report", "report_audit", "chat", "principal")) {
      db.sql("delete from " + table).update();
    }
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
    stranger.connect();
    return stranger;
  }

  private String match(Stranger x, Stranger y) throws Exception {
    x.tab.send("queue.join", "{}");
    x.tab.await("queue.waiting");
    y.tab.send("queue.join", "{}");
    y.tab.await("chat.matched");
    return x.tab.await("chat.matched").path("chatId").asString();
  }

  // Blocking

  @Test
  void blockingEndsTheChatAndKeepsThemApart() throws Exception {
    var chat = match(a, b);
    assertThat(block(a, chat)).isEqualTo(204);
    b.tab.await("chat.ended");
    assertThat(block(a, chat)).as("repeating is harmless").isEqualTo(204);
    b.tab.say(chat, "still there?");
    assertThat(b.tab.await("chat.rejected").path("code").asString()).isEqualTo("chat_ended");
    a.tab.drain();
    chats.leaseAcquired(); // A restart forgets nothing about blocks.
    clock.advance(Params.MATCH_REMATCH_COOLDOWN.plusSeconds(1));
    a.tab.send("queue.join", "{}");
    a.tab.await("queue.waiting");
    b.tab.send("queue.join", "{}");
    b.tab.await("queue.waiting");
  }

  @Test
  void onlyPeopleInAChatCanActOnIt() throws Exception {
    var chat = match(a, b);
    assertThat(block(c, chat)).isEqualTo(404);
    assertThat(report(c, chat, UUID.randomUUID(), false)).isEqualTo(404);
    assertThat(block(a, UUID.randomUUID().toString())).isEqualTo(404);
  }

  @Test
  void whicheverComesFirstABlockAlwaysWinsOverAMatch() throws Exception {
    for (boolean blockFirst : new boolean[] {true, false}) {
      var chat = match(a, b);
      a.tab.end(chat, false);
      a.tab.await("chat.ended");
      b.tab.await("chat.ended");
      clock.advance(Params.MATCH_REMATCH_COOLDOWN.plusSeconds(1));
      matching.join(idOf(b));

      Runnable join = () -> matching.join(idOf(a));
      Runnable block = () -> assertThat(block(a, chat)).isEqualTo(204);
      inLockOrder(blockFirst ? block : join, blockFirst ? join : block);

      assertThat(activeSeats()).as("block first: %s", blockFirst).isZero();
      assertThat(count("block")).isEqualTo(1);
      matching.leave(idOf(a));
      matching.leave(idOf(b));
      db.sql("delete from block").update();
      clock.advance(Params.MATCH_REMATCH_COOLDOWN.plusSeconds(1));
      a.tab.drain();
      b.tab.drain();
      limits.clear();
    }
  }

  @Test
  void blocksRacingWithMatchesNeverLeaveABlockedPairTogether() throws Exception {
    var chat = match(a, b);
    a.tab.end(chat, false);
    a.tab.await("chat.ended");
    for (int round = 0; round < 25; round++) {
      clock.advance(Params.MATCH_REMATCH_COOLDOWN.plusSeconds(1));
      db.sql("update chat set ended_at = ?")
          .param(java.sql.Timestamp.from(clock.instant().minus(Params.MATCH_REMATCH_COOLDOWN)))
          .update();
      limits.clear();
      together(
          () -> matching.join(idOf(a)),
          () -> matching.join(idOf(b)),
          () -> assertThat(block(a, chat)).isEqualTo(204));
      assertThat(activeSeats()).as("round %d", round).isZero();
      matching.leave(idOf(a));
      matching.leave(idOf(b));
      db.sql("delete from block").update();
    }
  }

  // Reporting

  @Test
  void aReportKeepsTheLastTwentyMessagesOfThatChatOnly() throws Exception {
    var d = arrive("Tiny Newt", "newt");
    var other = match(c, d);
    c.tab.say(other, "MARKER-OTHER-CHAT");
    var chat = match(a, b);
    for (int i = 1; i <= 25; i++) {
      (i % 2 == 0 ? a : b).tab.say(chat, "line " + i);
      (i % 2 == 0 ? a : b).tab.await("chat.accepted");
      clock.advance(Duration.ofSeconds(1));
    }
    assertThat(report(a, chat, UUID.randomUUID(), true)).isEqualTo(204);
    b.tab.await("chat.ended");
    var evidence = evidence();
    assertThat(evidence).hasSize(20).startsWith("line 6").endsWith("line 25");
    assertThat(
            db.sql("select from_reported from report_evidence order by position limit 2")
                .query(Boolean.class)
                .list())
        .containsExactly(false, true);
    assertThat(count("block")).isEqualTo(1);
  }

  @Test
  void reportAndEndInEitherOrderKeepTheSameEvidence() throws Exception {
    for (boolean reportFirst : new boolean[] {true, false}) {
      var x = arrive("Merry Mole", "bat");
      var y = arrive("Jolly Finch", "bee");
      var chat = match(x, y);
      y.tab.say(chat, "something awful");
      x.tab.await("chat.message");
      if (reportFirst) {
        assertThat(report(x, chat, UUID.randomUUID(), false)).isEqualTo(204);
        y.tab.end(chat, false);
        x.tab.await("chat.ended");
      } else {
        y.tab.end(chat, false);
        x.tab.await("chat.ended");
        clock.advance(Params.CHAT_REPORT_HOLD.minusMillis(1));
        chats.tick();
        assertThat(report(x, chat, UUID.randomUUID(), false)).isEqualTo(204);
      }
      assertThat(evidence()).as("report first: %s", reportFirst).containsExactly("something awful");
      db.sql("delete from report").update();
    }
  }

  @Test
  void whenTheHoldEndsAReportHasNoText() throws Exception {
    var chat = match(a, b);
    b.tab.say(chat, "something awful");
    a.tab.await("chat.message");
    b.tab.end(chat, false);
    a.tab.await("chat.ended");
    clock.advance(Params.CHAT_REPORT_HOLD);
    assertThat(chats.encounter(idOf(a), UUID.fromString(chat)).orElseThrow().lines()).isEmpty();
    assertThat(report(a, chat, UUID.randomUUID(), false)).isEqualTo(204);
    assertThat(evidence()).isEmpty();
    assertThat(db.sql("select has_text from report").query(Boolean.class).single()).isFalse();
  }

  @Test
  void aRetriedReportIsOneReport() throws Exception {
    var chat = match(a, b);
    a.tab.say(chat, "hello");
    a.tab.await("chat.accepted");
    var id = UUID.randomUUID();
    assertThat(report(a, chat, id, false)).isEqualTo(204);
    assertThat(report(a, chat, id, false)).isEqualTo(204);
    assertThat(count("report")).isEqualTo(1);
    assertThat(evidence()).hasSize(1);
  }

  @Test
  void beyondTheReportLimitBlockingStillWorks() throws Exception {
    var chat = match(a, b);
    for (int i = 0; i < 5; i++) report(a, chat, UUID.randomUUID(), false);
    assertThat(report(a, chat, UUID.randomUUID(), true)).isEqualTo(429);
    b.tab.await("chat.ended");
    assertThat(count("report")).isEqualTo(5);
    assertThat(count("block")).isEqualTo(1);
  }

  @Test
  void reportsFromThreePeoplePauseSomeone() throws Exception {
    for (int i = 0; i < 3; i++) {
      var witness = arrive("Quiet Vole", "moth");
      var chat = match(witness, b);
      assertThat(report(witness, chat, UUID.randomUUID(), true)).isEqualTo(204);
      b.tab.await("chat.ended");
      // One person reporting twice does not count twice.
      assertThat(report(witness, chat, UUID.randomUUID(), false)).isEqualTo(204);
      b.tab.send("queue.join", "{}");
      if (i < 2) {
        b.tab.await("queue.waiting");
        b.tab.send("queue.leave", "{}");
      } else {
        assertThat(b.tab.await("error").path("code").asString()).isEqualTo("suspended");
      }
      db.sql("update principal set name = 'Gone' where name = 'Quiet Vole'").update();
    }
    clock.advance(Duration.ofHours(24));
    b.tab.send("queue.join", "{}");
    b.tab.await("queue.waiting");
  }

  @Test
  void reportDataIsDeletedOnSchedule() throws Exception {
    var chat = match(a, b);
    a.tab.say(chat, "hello");
    a.tab.await("chat.accepted");
    report(a, chat, UUID.randomUUID(), false);
    clock.advance(Params.EVIDENCE_TTL.minusMillis(1));
    purge.run();
    assertThat(count("report_evidence")).isEqualTo(1);
    clock.advance(Duration.ofMillis(1));
    purge.run();
    assertThat(count("report_evidence")).isZero();
    assertThat(count("report")).isEqualTo(1);
    clock.advance(Params.REPORT_TTL.minus(Params.EVIDENCE_TTL));
    purge.run();
    assertThat(count("report")).isZero();
  }

  // Presence

  @Test
  void theCountAppearsOnlyWhenItMeansSomething() throws Exception {
    clock.advance(Duration.ofMinutes(2));
    for (int i = 0; i < 6; i++) arrive("Rusty Hare", "snail");
    a.connect(); // A second tab of someone already counted.
    assertThat(a.get("/api/presence").toString()).isEqualTo("{\"shown\":false,\"count\":0}");
    arrive("Rusty Hare", "snail");
    assertThat(a.get("/api/presence").toString()).isEqualTo("{\"shown\":true,\"count\":10}");
  }

  private int block(Stranger who, String chat) {
    return post(
        who, "/api/blocks", "{\"target\":{\"kind\":\"CHAT\",\"id\":\"%s\"}}".formatted(chat));
  }

  private int report(Stranger who, String chat, UUID requestId, boolean alsoBlock) {
    return post(
        who,
        "/api/reports",
        """
        {"requestId":"%s","target":{"kind":"CHAT","id":"%s"},"category":"HARASSMENT",
         "note":"please look","block":%s}\
        """
            .formatted(requestId, chat, alsoBlock));
  }

  private static int post(Stranger who, String path, String body) {
    try {
      return who.call("POST", path, body).statusCode();
    } catch (Exception e) {
      throw new IllegalStateException(e);
    }
  }

  /** Makes both actions queue for the relationship lock in exactly this order. */
  private void inLockOrder(Runnable first, Runnable second) throws Exception {
    var threads = new ArrayList<Thread>();
    new TransactionTemplate(transactions)
        .executeWithoutResult(status -> {
          db.sql("select pg_advisory_xact_lock(1)").query((r, n) -> 0).single();
          for (var action : List.of(first, second)) {
            threads.add(Thread.ofVirtual().start(action));
            awaitWaiting(threads.size());
          }
        });
    for (var thread : threads) assertThat(thread.join(Duration.ofSeconds(10))).isTrue();
  }

  private void awaitWaiting(int expected) {
    for (int i = 0; i < 500; i++) {
      int waiting =
          db.sql("select count(*) from pg_locks where locktype = 'advisory' and not granted")
              .query(Integer.class)
              .single();
      if (waiting == expected) return;
      try {
        Thread.sleep(10);
      } catch (InterruptedException e) {
        throw new IllegalStateException(e);
      }
    }
    throw new AssertionError("nobody queued for the lock");
  }

  private static void together(Runnable... actions) throws Exception {
    var start = new CyclicBarrier(actions.length);
    var threads = new ArrayList<Thread>();
    for (var action : actions) {
      threads.add(
          Thread.ofVirtual()
              .start(() -> {
                try {
                  start.await();
                } catch (Exception e) {
                  throw new IllegalStateException(e);
                }
                action.run();
              }));
    }
    for (var thread : threads) assertThat(thread.join(Duration.ofSeconds(10))).isTrue();
  }

  private UUID idOf(Stranger stranger) {
    try {
      var name = stranger.get("/api/session").path("identity").path("name").asString();
      return db.sql("select id from principal where name = ?")
          .param(name)
          .query(UUID.class)
          .single();
    } catch (Exception e) {
      throw new IllegalStateException(e);
    }
  }

  private List<String> evidence() {
    return db.sql("select body from report_evidence order by report_id, position")
        .query(String.class)
        .list();
  }

  private int activeSeats() {
    return db.sql("select count(*) from chat_member where active").query(Integer.class).single();
  }

  private int count(String table) {
    return db.sql("select count(*) from " + table).query(Integer.class).single();
  }
}
