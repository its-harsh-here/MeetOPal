package app;

import static org.assertj.core.api.Assertions.assertThat;

import app.platform.Params;
import app.platform.Stats;
import app.platform.Stats.Stat;
import java.time.Duration;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

class StatsTest extends Scenario {
  @Autowired Stats stats;

  @BeforeEach
  void forget() {
    db.sql("delete from daily_stat").update();
  }

  @Test
  void eachThingIsCountedOnce() throws Exception {
    arrive("Tiny Newt", "newt");
    a.tab.send("queue.join", "{}");
    a.tab.send("queue.join", "{}"); // A retry is not another search.
    a.tab.await("queue.waiting");
    a.tab.await("queue.waiting");
    clock.advance(Params.QUEUE_MAX_WAIT);
    matching.tick();
    a.tab.await("queue.timed_out");

    var small = match(a, b);
    a.tab.say(small, "hi");
    a.tab.say(small, "anyone?");
    a.tab.await("chat.accepted");
    a.tab.send("table.start", "{\"chatId\":\"%s\",\"kind\":\"TRIO\"}".formatted(small));
    a.tab.await("chat.table");
    a.tab.end(small, false);
    b.tab.await("chat.ended");

    var real = match(a, c);
    for (int i = 0; i <= 6; i++) {
      (i % 2 == 0 ? a : c).tab.say(real, "turn " + i);
      (i % 2 == 0 ? a : c).tab.await("chat.accepted");
      clock.advance(Duration.ofSeconds(1));
    }
    a.tab.end(real, false);
    c.tab.await("chat.ended");
    for (var person : new Stranger[] {a, c}) {
      post(person, "/api/requests", "{\"encounterId\":\"%s\"}".formatted(real));
    }
    var id = UUID.randomUUID();
    report(b, "CHAT", small, id, false);
    report(b, "CHAT", small, id, false);

    assertThat(today())
        .containsExactlyInAnyOrderEntriesOf(
            Map.of(
                Stat.PEOPLE_NEW, 1L,
                Stat.GAMES, 1L,
                Stat.SEARCHES, 5L,
                Stat.SEARCHES_EMPTY, 1L,
                Stat.CHATS, 2L,
                Stat.CHATS_REAL, 1L,
                Stat.REQUESTS, 1L,
                Stat.CONNECTIONS, 1L,
                Stat.REPORTS, 1L));
  }

  @Test
  void comingBackCountsOnceADayAndOnlyOnAnotherDay() throws Exception {
    a.get("/api/session");
    assertThat(today()).isEmpty();
    clock.advance(Duration.ofDays(1));
    for (int i = 0; i < 3; i++) {
      a.get("/api/session");
      clock.advance(Duration.ofSeconds(1));
    }
    assertThat(today()).containsOnly(Map.entry(Stat.PEOPLE_RETURNED, 1L));
  }

  private Map<Stat, Long> today() {
    var days = stats.since(stats.today());
    return days.isEmpty() ? Map.of() : days.getFirst().counts();
  }
}
