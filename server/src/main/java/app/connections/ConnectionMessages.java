package app.connections;

import app.people.People;
import app.platform.ApiException;
import app.platform.ClientPush;
import app.platform.Params;
import app.platform.Purge;
import app.platform.Sql;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/** Messages between connected people. Each expires by itself, whether or not it was read. */
@Service
public class ConnectionMessages implements Purge.Job {
  public record Stored(UUID messageId, UUID sender, String text, Instant at, Instant expiresAt) {
    static Stored of(ResultSet row, int n) throws SQLException {
      return new Stored(
          row.getObject("client_message_id", UUID.class),
          row.getObject("sender_id", UUID.class),
          row.getString("body"),
          Sql.instant(row, "created_at"),
          Sql.instant(row, "expires_at"));
    }

    @Override
    public String toString() {
      return "Stored";
    }
  }

  record Arrived(UUID connectionId, UUID messageId, String text, Instant at, Instant expiresAt) {}

  private final JdbcClient db;
  private final TransactionTemplate transactions;
  private final Connections connections;
  private final People people;
  private final ClientPush push;
  private final Clock clock;

  ConnectionMessages(
      JdbcClient db,
      PlatformTransactionManager transactions,
      Connections connections,
      People people,
      ClientPush push,
      Clock clock) {
    this.db = db;
    this.transactions = new TransactionTemplate(transactions);
    this.connections = connections;
    this.people = people;
    this.push = push;
    this.clock = clock;
  }

  /** Stores and delivers a message. A repeated id returns the message stored the first time. */
  Stored send(UUID me, UUID connectionId, UUID messageId, String text) {
    var connection = connections.find(me, connectionId).orElseThrow(ApiException::notFound);
    var now = clock.instant();
    if (people.find(me).filter(p -> !p.suspendedAt(now)).isEmpty()) {
      throw new ApiException(HttpStatus.FORBIDDEN, "suspended");
    }
    try {
      return transactions.execute(status -> {
        int added =
            db.sql(
                    """
                    insert into connection_message
                      (connection_id, sender_id, client_message_id, body, created_at, expires_at)
                    values (?, ?, ?, ?, ?, ?)
                    on conflict (connection_id, sender_id, client_message_id) do nothing
                    """)
                .params(
                    connectionId,
                    me,
                    messageId,
                    text,
                    Sql.at(now),
                    Sql.at(now.plus(Params.CONNECTION_MESSAGE_TTL)))
                .update();
        var stored =
            db.sql(
                    """
                    select * from connection_message
                    where connection_id = ? and sender_id = ? and client_message_id = ?
                    """)
                .params(connectionId, me, messageId)
                .query(Stored::of)
                .single();
        if (added > 0) {
          dropOldest(connectionId);
          // Before the commit on purpose. This transaction holds the connection, so a block
          // waits for it, and nothing can arrive after a block has been confirmed.
          push.send(
              connection.partner(),
              "connection.message",
              new Arrived(connectionId, messageId, text, stored.at(), stored.expiresAt()));
        }
        return stored;
      });
    } catch (DataIntegrityViolationException e) {
      throw ApiException.notFound(); // Removed or blocked in this very moment.
    }
  }

  private void dropOldest(UUID connectionId) {
    db.sql(
            """
            delete from connection_message where connection_id = ? and id <= (
              select id from connection_message where connection_id = ?
              order by id desc offset ? limit 1)
            """)
        .params(connectionId, connectionId, Params.CONNECTION_MESSAGE_MAX)
        .update();
  }

  /** Oldest first, and only what has not expired at this moment. */
  List<Stored> read(UUID me, UUID connectionId) {
    connections.find(me, connectionId).orElseThrow(ApiException::notFound);
    return unexpired(connectionId, Params.CONNECTION_MESSAGE_MAX);
  }

  /** The last messages of a connection, for a report only. */
  public List<Stored> evidence(UUID connectionId) {
    return unexpired(connectionId, Params.EVIDENCE_MAX);
  }

  private List<Stored> unexpired(UUID connectionId, int last) {
    return db.sql(
            """
            select * from connection_message where connection_id = ? and expires_at > ?
            order by id desc limit ?
            """)
        .params(connectionId, Sql.at(clock.instant()), last)
        .query(Stored::of)
        .list()
        .reversed();
  }

  /** When something was last said, if it can still be read. */
  Instant lastAt(UUID connectionId) {
    var last = unexpired(connectionId, 1);
    return last.isEmpty() ? null : last.getFirst().at();
  }

  @Override
  public Map<String, Integer> purge(Instant now) {
    return Map.of(
        "connection_message",
        db.sql("delete from connection_message where expires_at <= ?").param(Sql.at(now)).update());
  }
}
