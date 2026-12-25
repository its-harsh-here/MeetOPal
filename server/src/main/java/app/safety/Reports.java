package app.safety;

import app.chat.Chats;
import app.chat.Encounter;
import app.chat.EndReason;
import app.people.People;
import app.platform.Params;
import app.platform.Purge;
import app.platform.Sql;
import app.platform.Stats;
import app.platform.Stats.Stat;
import io.micrometer.core.instrument.MeterRegistry;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/** Takes reports. What was said comes from the server's own copy, never from the reporter. */
@Service
class Reports implements Purge.Job {
  enum Category {
    HARASSMENT,
    SEXUAL,
    SPAM,
    UNDERAGE,
    ILLEGAL,
    OTHER
  }

  static final int PAUSE_AT = 3;
  static final Duration PAUSE_WINDOW = Duration.ofHours(24);
  static final Duration PAUSE = Duration.ofHours(24);

  private final JdbcClient db;
  private final TransactionTemplate transactions;
  private final People people;
  private final Chats chats;
  private final Clock clock;
  private final MeterRegistry metrics;
  private final Stats stats;
  private final AtomicLong open = new AtomicLong();
  private final AtomicLong oldestHours = new AtomicLong();

  Reports(
      JdbcClient db,
      PlatformTransactionManager transactions,
      People people,
      Chats chats,
      Clock clock,
      MeterRegistry metrics,
      Stats stats) {
    this.stats = stats;
    this.db = db;
    this.transactions = new TransactionTemplate(transactions);
    this.people = people;
    this.chats = chats;
    this.clock = clock;
    this.metrics = metrics;
    metrics.gauge("reports.open", open);
    metrics.gauge("reports.oldest.hours", oldestHours);
  }

  /** Stores the report and its evidence together. A repeated request changes nothing. */
  void submit(
      UUID me, UUID requestId, Target target, Encounter encounter, Category category, String note) {
    var now = clock.instant();
    boolean pause =
        Boolean.TRUE.equals(
            transactions.execute(
                status -> save(me, requestId, target, encounter, category, note, now)));
    if (pause) {
      people.suspend(encounter.partner(), now.plus(PAUSE));
      chats.endCurrent(encounter.partner(), EndReason.SUSPENDED);
      metrics.counter("reports.pauses").increment();
    }
  }

  private boolean save(
      UUID me,
      UUID requestId,
      Target target,
      Encounter encounter,
      Category category,
      String note,
      Instant now) {
    var id = UUID.randomUUID();
    int added =
        db.sql(
                """
                insert into report (id, reporter_id, request_id, reported_id, source, source_id,
                  category, note, reporter_name, reported_name, has_text, created_at, expires_at)
                values (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                on conflict (reporter_id, request_id) do nothing
                """)
            .params(
                id,
                me,
                requestId,
                encounter.partner(),
                target.kind().name(),
                target.id(),
                category.name(),
                note,
                encounter.own().name(),
                encounter.partnerIdentity().name(),
                !encounter.lines().isEmpty(),
                Sql.at(now),
                Sql.at(now.plus(Params.REPORT_TTL)))
            .update();
    if (added == 0) return false;
    int position = 0;
    for (var line : encounter.lines()) {
      db.sql("insert into report_evidence values (?, ?, ?, ?, ?, ?)")
          .params(
              id,
              position++,
              line.sender().equals(encounter.partner()),
              line.text(),
              Sql.at(line.at()),
              Sql.at(now.plus(Params.EVIDENCE_TTL)))
          .update();
    }
    stats.count(Stat.REPORTS);
    metrics.counter("reports.received", "category", category.name()).increment();
    return openReporters(encounter.partner(), now) >= PAUSE_AT
        && people.find(encounter.partner()).filter(p -> !p.suspendedAt(now)).isPresent();
  }

  /** How many different people have a report open against this one from the last day. */
  int openReporters(UUID person, Instant now) {
    return db.sql(
            """
            select count(distinct reporter_id) from report
            where reported_id = ? and state = 'OPEN' and created_at > ?
            """)
        .params(person, Sql.at(now.minus(PAUSE_WINDOW)))
        .query(Integer.class)
        .single();
  }

  @Scheduled(fixedDelay = 60_000)
  void measure() {
    var now = clock.instant();
    open.set(
        db.sql("select count(*) from report where state = 'OPEN' and expires_at > ?")
            .param(Sql.at(now))
            .query(Long.class)
            .single());
    oldestHours.set(
        db.sql("select min(created_at) at_ from report where state = 'OPEN' and expires_at > ?")
            .param(Sql.at(now))
            .query((row, n) -> java.util.Optional.ofNullable(Sql.instant(row, "at_")))
            .single()
            .map(oldest -> Duration.between(oldest, now).toHours())
            .orElse(0L));
  }

  @Override
  public Map<String, Integer> purge(Instant now) {
    return Map.of(
        "report_evidence", expire("report_evidence", now),
        "report", expire("report", now),
        "report_audit", expire("report_audit", now));
  }

  private int expire(String table, Instant now) {
    return db.sql("delete from " + table + " where expires_at <= ?").param(Sql.at(now)).update();
  }
}
