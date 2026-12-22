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
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/** Three strangers with an open tab each, an empty database, and a clock that stands still. */
@DatabaseTest
abstract class Scenario {
  static final Duration MS = Duration.ofMillis(1);
  @LocalServerPort int port;
  @Autowired JdbcClient db;
  @Autowired TestClock clock;
  @Autowired RateLimiter limits;
  @Autowired Matching matching;
  @Autowired Chats chats;
  @Autowired Purge purge;
  @Autowired PlatformTransactionManager transactions;
  private final List<Stranger> strangers = new ArrayList<>();
  Stranger a;
  Stranger b;
  Stranger c;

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

  Stranger arrive(String name, String avatar) throws Exception {
    var stranger = new Stranger(port, name, avatar);
    strangers.add(stranger);
    assertThat(stranger.connect().path("state").asString()).isEqualTo("idle");
    return stranger;
  }

  String match(Stranger x, Stranger y) throws Exception {
    x.tab.send("queue.join", "{}");
    x.tab.await("queue.waiting");
    y.tab.send("queue.join", "{}");
    var chat = x.tab.await("chat.matched").path("chatId").asString();
    assertThat(y.tab.await("chat.matched").path("chatId").asString()).isEqualTo(chat);
    return chat;
  }

  /** A short conversation from beginning to end. Returns its id. */
  String chatAndPart(Stranger x, Stranger y) throws Exception {
    clock.advance(Params.MATCH_REMATCH_COOLDOWN.plus(MS));
    limits.clear();
    var chat = match(x, y);
    x.tab.say(chat, "hello");
    y.tab.await("chat.message");
    x.tab.end(chat, false);
    x.tab.await("chat.ended");
    y.tab.await("chat.ended");
    return chat;
  }

  UUID idOf(Stranger stranger) {
    try {
      var hash =
          java.security.MessageDigest.getInstance("SHA-256")
              .digest(stranger.cookie.split("=", 2)[1].getBytes());
      return db.sql("select id from principal where token_hash = ?")
          .param(hash)
          .query(UUID.class)
          .single();
    } catch (java.security.NoSuchAlgorithmException e) {
      throw new IllegalStateException(e);
    }
  }

  static int post(Stranger who, String path, String body) {
    try {
      return who.call("POST", path, body).statusCode();
    } catch (Exception e) {
      throw new IllegalStateException(e);
    }
  }

  static int block(Stranger who, String kind, String id) {
    return post(
        who, "/api/blocks", "{\"target\":{\"kind\":\"%s\",\"id\":\"%s\"}}".formatted(kind, id));
  }

  static int report(Stranger who, String kind, String id, UUID requestId, boolean alsoBlock) {
    return post(
        who,
        "/api/reports",
        """
        {"requestId":"%s","target":{"kind":"%s","id":"%s"},"category":"HARASSMENT",
         "note":"please look","block":%s}\
        """
            .formatted(requestId, kind, id, alsoBlock));
  }

  List<String> evidence() {
    return db.sql("select body from report_evidence order by report_id, position")
        .query(String.class)
        .list();
  }

  int activeSeats() {
    return db.sql("select count(*) from chat_member where active").query(Integer.class).single();
  }

  int count(String table) {
    return db.sql("select count(*) from " + table).query(Integer.class).single();
  }

  /** Makes both actions queue for the relationship lock in exactly this order. */
  void inLockOrder(Runnable first, Runnable second) throws Exception {
    var threads = new ArrayList<Thread>();
    new TransactionTemplate(transactions)
        .executeWithoutResult(status -> {
          db.sql("select pg_advisory_xact_lock(1)").query((r, n) -> 0).single();
          for (var action : List.of(first, second)) {
            threads.add(Thread.ofVirtual().start(action));
            awaitWaiting("locktype = 'advisory'", threads.size());
          }
        });
    for (var thread : threads) assertThat(thread.join(Duration.ofSeconds(10))).isTrue();
  }

  void awaitWaiting(String kind, int expected) {
    for (int i = 0; i < 500; i++) {
      int waiting =
          db.sql("select count(*) from pg_locks where not granted and " + kind)
              .query(Integer.class)
              .single();
      if (waiting >= expected) return;
      pause();
    }
    throw new AssertionError("nobody queued for the lock");
  }

  /** For effects of a dropped connection, which the server notices in its own time. */
  static void eventually(java.util.function.BooleanSupplier condition) {
    for (int i = 0; i < 200; i++) {
      if (condition.getAsBoolean()) return;
      pause();
    }
    throw new AssertionError("did not happen within 2 seconds");
  }

  private static void pause() {
    try {
      Thread.sleep(10);
    } catch (InterruptedException e) {
      throw new IllegalStateException(e);
    }
  }
}
