package app;

import static org.assertj.core.api.Assertions.assertThat;

import app.platform.Params;
import java.time.Duration;
import java.util.ArrayList;
import java.util.UUID;
import java.util.concurrent.CyclicBarrier;
import org.junit.jupiter.api.Test;

class SafetyTest extends Scenario {

  // Blocking

  @Test
  void blockingEndsTheChatAndKeepsThemApart() throws Exception {
    var chat = match(a, b);
    assertThat(block(a, "CHAT", chat)).isEqualTo(204);
    b.tab.await("chat.ended");
    assertThat(block(a, "CHAT", chat)).as("repeating is harmless").isEqualTo(204);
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
    assertThat(block(c, "CHAT", chat)).isEqualTo(404);
    assertThat(report(c, "CHAT", chat, UUID.randomUUID(), false)).isEqualTo(404);
    assertThat(block(a, "CHAT", UUID.randomUUID().toString())).isEqualTo(404);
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
      Runnable block = () -> assertThat(block(a, "CHAT", chat)).isEqualTo(204);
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
          () -> assertThat(block(a, "CHAT", chat)).isEqualTo(204));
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
    assertThat(report(a, "CHAT", chat, UUID.randomUUID(), true)).isEqualTo(204);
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
        assertThat(report(x, "CHAT", chat, UUID.randomUUID(), false)).isEqualTo(204);
        y.tab.end(chat, false);
        x.tab.await("chat.ended");
      } else {
        y.tab.end(chat, false);
        x.tab.await("chat.ended");
        clock.advance(Params.CHAT_REPORT_HOLD.minusMillis(1));
        chats.tick();
        assertThat(report(x, "CHAT", chat, UUID.randomUUID(), false)).isEqualTo(204);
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
    assertThat(report(a, "CHAT", chat, UUID.randomUUID(), false)).isEqualTo(204);
    assertThat(evidence()).isEmpty();
    assertThat(db.sql("select has_text from report").query(Boolean.class).single()).isFalse();
  }

  @Test
  void aRetriedReportIsOneReport() throws Exception {
    var chat = match(a, b);
    a.tab.say(chat, "hello");
    a.tab.await("chat.accepted");
    var id = UUID.randomUUID();
    assertThat(report(a, "CHAT", chat, id, false)).isEqualTo(204);
    assertThat(report(a, "CHAT", chat, id, false)).isEqualTo(204);
    assertThat(count("report")).isEqualTo(1);
    assertThat(evidence()).hasSize(1);
  }

  @Test
  void beyondTheReportLimitBlockingStillWorks() throws Exception {
    var chat = match(a, b);
    for (int i = 0; i < 5; i++) report(a, "CHAT", chat, UUID.randomUUID(), false);
    assertThat(report(a, "CHAT", chat, UUID.randomUUID(), true)).isEqualTo(429);
    b.tab.await("chat.ended");
    assertThat(count("report")).isEqualTo(5);
    assertThat(count("block")).isEqualTo(1);
  }

  @Test
  void reportsFromThreePeoplePauseSomeone() throws Exception {
    for (int i = 0; i < 3; i++) {
      var witness = arrive("Quiet Vole", "moth");
      var chat = match(witness, b);
      assertThat(report(witness, "CHAT", chat, UUID.randomUUID(), true)).isEqualTo(204);
      b.tab.await("chat.ended");
      // One person reporting twice does not count twice.
      assertThat(report(witness, "CHAT", chat, UUID.randomUUID(), false)).isEqualTo(204);
      b.tab.send("queue.join", "{}");
      if (i < 2) {
        b.tab.await("queue.waiting");
        b.tab.send("queue.leave", "{}");
      } else {
        assertThat(b.tab.await("error").path("code").asString()).isEqualTo("suspended");
      }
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
    report(a, "CHAT", chat, UUID.randomUUID(), false);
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
}
