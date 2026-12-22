package app.safety;

import app.chat.Chats;
import app.chat.EndReason;
import app.people.People;
import app.platform.ApiException;
import app.platform.Params;
import app.platform.Sql;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/** What a moderator can do. Every look and every decision is recorded under their name. */
@Service
class Moderation {
  enum Decision {
    DISMISS,
    SUSPEND_DAY,
    SUSPEND_SESSION
  }

  record Summary(UUID id, String category, Instant createdAt, boolean hasText, int openReporters) {}

  record Line(boolean fromReported, String text, Instant at) {}

  record Detail(
      UUID id,
      String category,
      String note,
      String state,
      Instant createdAt,
      String reporterName,
      String reportedName,
      int openReporters,
      Instant suspendedUntil,
      Instant textUntil,
      List<Line> lines) {}

  private record Report(
      UUID id,
      UUID reported,
      String category,
      String note,
      String state,
      Instant createdAt,
      String reporterName,
      String reportedName,
      boolean hasText) {
    static Report of(ResultSet row, int n) throws SQLException {
      return new Report(
          row.getObject("id", UUID.class),
          row.getObject("reported_id", UUID.class),
          row.getString("category"),
          row.getString("note"),
          row.getString("state"),
          Sql.instant(row, "created_at"),
          row.getString("reporter_name"),
          row.getString("reported_name"),
          row.getBoolean("has_text"));
    }
  }

  private final JdbcClient db;
  private final TransactionTemplate transactions;
  private final Reports reports;
  private final People people;
  private final Chats chats;
  private final Clock clock;

  Moderation(
      JdbcClient db,
      PlatformTransactionManager transactions,
      Reports reports,
      People people,
      Chats chats,
      Clock clock) {
    this.db = db;
    this.transactions = new TransactionTemplate(transactions);
    this.reports = reports;
    this.people = people;
    this.chats = chats;
    this.clock = clock;
  }

  /** Oldest first, without anything that was said. */
  List<Summary> open(String moderator) {
    var now = clock.instant();
    record(moderator, new UUID(0, 0), "LISTED", now);
    return db
        .sql(
            """
            select * from report where state = 'OPEN' and expires_at > ?
            order by created_at limit 100
            """)
        .param(Sql.at(now))
        .query(Report::of)
        .list()
        .stream()
        .map(r ->
            new Summary(
                r.id(),
                r.category(),
                r.createdAt(),
                r.hasText(),
                reports.openReporters(r.reported(), now)))
        .toList();
  }

  /** The record of the look is saved before anything is shown. */
  Detail read(String moderator, UUID id) {
    var now = clock.instant();
    var report = find(id, now);
    record(moderator, id, "READ", now);
    var lines =
        db.sql(
                """
                select * from report_evidence where report_id = ? and expires_at > ?
                order by position
                """)
            .params(id, Sql.at(now))
            .query((row, n) ->
                new Line(
                    row.getBoolean("from_reported"),
                    row.getString("body"),
                    Sql.instant(row, "sent_at")))
            .list();
    return new Detail(
        id,
        report.category(),
        report.note(),
        report.state(),
        report.createdAt(),
        report.reporterName(),
        report.reportedName(),
        reports.openReporters(report.reported(), now),
        people
            .find(report.reported())
            .filter(p -> p.suspendedAt(now))
            .map(p -> p.suspendedUntil())
            .orElse(null),
        report.createdAt().plus(Params.EVIDENCE_TTL),
        lines);
  }

  void decide(String moderator, UUID id, Decision decision) {
    var now = clock.instant();
    var report = find(id, now);
    transactions.executeWithoutResult(status -> {
      db.sql("update report set state = ? where id = ?")
          .params(decision == Decision.DISMISS ? "DISMISSED" : "SUSPENDED", id)
          .update();
      record(moderator, id, decision.name(), now);
      switch (decision) {
        case DISMISS -> {
          if (!stillJustified(report.reported(), now)) people.suspend(report.reported(), now);
        }
        case SUSPEND_DAY -> people.suspend(report.reported(), now.plus(Duration.ofDays(1)));
        case SUSPEND_SESSION ->
            people.suspend(report.reported(), now.plus(Params.SESSION_ABSOLUTE));
      }
    });
    if (decision != Decision.DISMISS) chats.endCurrent(report.reported(), EndReason.SUSPENDED);
  }

  /** Whether another report still supports a suspension after one was dismissed. */
  private boolean stillJustified(UUID person, Instant now) {
    boolean upheld =
        db.sql("select exists(select 1 from report where reported_id = ? and state = 'SUSPENDED')")
            .param(person)
            .query(Boolean.class)
            .single();
    return upheld || reports.openReporters(person, now) >= Reports.PAUSE_AT;
  }

  private Report find(UUID id, Instant now) {
    return db.sql("select * from report where id = ? and expires_at > ?")
        .params(id, Sql.at(now))
        .query(Report::of)
        .optional()
        .orElseThrow(ApiException::notFound);
  }

  private void record(String moderator, UUID report, String action, Instant now) {
    db.sql(
            """
            insert into report_audit (report_id, moderator, action, at, expires_at)
            values (?, ?, ?, ?, ?)
            """)
        .params(report, moderator, action, Sql.at(now), Sql.at(now.plus(Params.AUDIT_TTL)))
        .update();
  }
}
