package app.platform;

import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/** Counts what happened each day, to judge whether the product works. Never who, only how many. */
@Component
public class Stats {
  public enum Stat {
    /** New browsers that pressed Start. */
    PEOPLE_NEW,
    /** Browsers from an earlier day that came back. Each counts once a day. */
    PEOPLE_RETURNED,
    SEARCHES,
    /** Searches that ended after the full wait with nobody found. */
    SEARCHES_EMPTY,
    CHATS,
    /** Chats in which both people took turns at least six times. */
    CHATS_REAL,
    /** Questions and rounds of games that people put on the table. */
    GAMES,
    REQUESTS,
    CONNECTIONS,
    REPORTS
  }

  public record Day(LocalDate day, Map<Stat, Long> counts) {}

  private final JdbcClient db;
  private final Clock clock;

  Stats(JdbcClient db, Clock clock) {
    this.db = db;
    this.clock = clock;
  }

  public LocalDate today() {
    return LocalDate.ofInstant(clock.instant(), ZoneOffset.UTC);
  }

  public void count(Stat stat) {
    db.sql(
            """
            insert into daily_stat values (?, ?, 1)
            on conflict (day, name) do update set value = daily_stat.value + 1
            """)
        .params(today(), stat.name())
        .update();
  }

  /** Newest first. */
  public List<Day> since(LocalDate from) {
    record Row(LocalDate day, Stat stat, long value) {}
    var days = new TreeMap<LocalDate, Map<Stat, Long>>();
    db.sql("select * from daily_stat where day >= ?")
        .param(from)
        .query((row, n) ->
            new Row(
                row.getObject("day", LocalDate.class),
                Stat.valueOf(row.getString("name")),
                row.getLong("value")))
        .list()
        .forEach(r -> days.computeIfAbsent(r.day(), d -> new TreeMap<>()).put(r.stat(), r.value()));
    return days.descendingMap().entrySet().stream()
        .map(e -> new Day(e.getKey(), e.getValue()))
        .toList();
  }
}
