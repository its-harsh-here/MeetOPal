package app.connections;

import app.chat.Recents;
import app.chat.Recents.Recent;
import app.people.Blocks;
import app.people.Identity;
import app.people.People;
import app.platform.ApiException;
import app.platform.ClientPush;
import app.platform.Pair;
import app.platform.Params;
import app.platform.Purge;
import app.platform.RelationshipLock;
import app.platform.Sql;
import app.platform.Stats;
import app.platform.Stats.Stat;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;

/** Requests to stay in touch, and the connections that exist only when both people want one. */
@Service
public class Connections implements Purge.Job {
  static final int MAX_WAITING = 20;

  /** A request someone else sent. */
  public record Incoming(
      UUID id, UUID sender, UUID encounterId, Identity from, Identity own, Instant expiresAt) {}

  public record Connection(UUID id, UUID partner, Identity partnerIdentity, Identity own) {}

  enum RecentState {
    NONE,
    REQUESTED,
    NO_RESPONSE,
    ASKS_YOU,
    CONNECTED
  }

  private record Request(
      UUID id,
      UUID sender,
      UUID encounterId,
      Identity senderIdentity,
      Identity recipientIdentity,
      Instant expiresAt) {
    static Request of(ResultSet row, int n) throws SQLException {
      return new Request(
          row.getObject("id", UUID.class),
          row.getObject("sender_id", UUID.class),
          row.getObject("encounter_id", UUID.class),
          new Identity(row.getString("sender_name"), row.getString("sender_avatar")),
          new Identity(row.getString("recipient_name"), row.getString("recipient_avatar")),
          Sql.instant(row, "expires_at"));
    }
  }

  private final JdbcClient db;
  private final RelationshipLock lock;
  private final Recents recents;
  private final People people;
  private final Blocks blocks;
  private final ClientPush push;
  private final Clock clock;
  private final Stats stats;

  Connections(
      JdbcClient db,
      RelationshipLock lock,
      Recents recents,
      People people,
      Blocks blocks,
      ClientPush push,
      Clock clock,
      Stats stats) {
    this.stats = stats;
    this.db = db;
    this.lock = lock;
    this.recents = recents;
    this.people = people;
    this.blocks = blocks;
    this.push = push;
    this.clock = clock;
  }

  // Requests

  /**
   * Asks someone from the recent list to connect. If they already asked, that is both people's
   * consent and connects them at once. Repeating a request changes nothing.
   */
  void ask(UUID me, UUID encounterId) {
    var partner =
        lock.locked(() -> {
          var recent = recents.find(me, encounterId).orElseThrow(Connections::notAvailable);
          requireActive(me);
          var other = recent.partner();
          if (people.find(other).isEmpty() || blocks.between(me, other)) throw notAvailable();
          if (between(me, other).isPresent()) return other;
          // Counts even if they declined earlier and have now changed their mind.
          var theirs = standing(other, me);
          if (theirs.isPresent()) {
            connect(theirs.get(), me);
          } else if (recent.requestedAt() == null) {
            insert(me, recent);
          }
          return other;
        });
    changed(me, partner);
  }

  private void insert(UUID me, Recent recent) {
    var now = clock.instant();
    if (incoming(recent.partner()).size() >= MAX_WAITING) throw notAvailable();
    var pair = Pair.of(me, recent.partner());
    // An expired row must not stand in the way of a new one.
    db.sql("delete from connection_request where low_id = ? and high_id = ? and expires_at <= ?")
        .params(pair.low(), pair.high(), Sql.at(now))
        .update();
    db.sql("insert into connection_request values (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, null, ?)")
        .params(
            UUID.randomUUID(),
            pair.low(),
            pair.high(),
            me,
            recent.encounterId(),
            recent.own().name(),
            recent.own().avatar(),
            recent.partnerIdentity().name(),
            recent.partnerIdentity().avatar(),
            Sql.at(now),
            Sql.at(now.plus(Params.REQUEST_TTL)))
        .update();
    recents.markRequested(me, recent.encounterId());
    stats.count(Stat.REQUESTS);
  }

  void accept(UUID me, UUID requestId) {
    var sender =
        lock.locked(() -> {
          requireActive(me);
          var request = addressed(me, requestId).orElseThrow(Connections::notAvailable);
          if (people.find(request.sender()).isEmpty() || blocks.between(me, request.sender())) {
            throw notAvailable();
          }
          connect(request, me);
          return request.sender();
        });
    changed(me, sender);
  }

  /** The sender is not told, and keeps seeing their request until it expires. */
  void decline(UUID me, UUID requestId) {
    lock.run(() -> {
      var request = addressed(me, requestId).orElseThrow(Connections::notAvailable);
      db.sql("update connection_request set declined_at = ? where id = ?")
          .params(Sql.at(clock.instant()), request.id())
          .update();
    });
    push.send(me, "home.changed");
  }

  private void connect(Request request, UUID recipient) {
    var pair = Pair.of(request.sender(), recipient);
    if (connectionCount(pair.low()) >= Params.CONNECTION_MAX
        || connectionCount(pair.high()) >= Params.CONNECTION_MAX) {
      throw ApiException.conflict("connection_limit");
    }
    boolean senderIsLow = pair.low().equals(request.sender());
    var low = senderIsLow ? request.senderIdentity() : request.recipientIdentity();
    var high = senderIsLow ? request.recipientIdentity() : request.senderIdentity();
    db.sql("insert into connection values (?, ?, ?, ?, ?, ?, ?, ?)")
        .params(
            UUID.randomUUID(),
            pair.low(),
            pair.high(),
            low.name(),
            low.avatar(),
            high.name(),
            high.avatar(),
            Sql.at(clock.instant()))
        .update();
    db.sql("delete from connection_request where low_id = ? and high_id = ?")
        .params(pair.low(), pair.high())
        .update();
    stats.count(Stat.CONNECTIONS);
  }

  /** Requests waiting for this person's answer, oldest first. */
  public List<Incoming> incoming(UUID me) {
    return db
        .sql(
            """
            select * from connection_request
            where :me in (low_id, high_id) and sender_id <> :me
              and declined_at is null and expires_at > :now
            order by created_at
            """)
        .param("me", me)
        .param("now", Sql.at(clock.instant()))
        .query(Request::of)
        .list()
        .stream()
        .map(r ->
            new Incoming(
                r.id(),
                r.sender(),
                r.encounterId(),
                r.senderIdentity(),
                r.recipientIdentity(),
                r.expiresAt()))
        .toList();
  }

  private Optional<Request> addressed(UUID me, UUID requestId) {
    return db.sql(
            """
            select * from connection_request
            where id = :id and :me in (low_id, high_id) and sender_id <> :me
              and declined_at is null and expires_at > :now
            """)
        .param("id", requestId)
        .param("me", me)
        .param("now", Sql.at(clock.instant()))
        .query(Request::of)
        .optional();
  }

  /** An unexpired request from one person to another, declined or not. */
  private Optional<Request> standing(UUID sender, UUID recipient) {
    var pair = Pair.of(sender, recipient);
    return db.sql(
            """
            select * from connection_request
            where low_id = ? and high_id = ? and sender_id = ? and expires_at > ?
            order by created_at desc limit 1
            """)
        .params(pair.low(), pair.high(), sender, Sql.at(clock.instant()))
        .query(Request::of)
        .optional();
  }

  /** What the owner of a recent entry may know about it. A decline looks the same as silence. */
  RecentState stateOf(UUID me, Recent recent) {
    var other = recent.partner();
    if (between(me, other).isPresent()) return RecentState.CONNECTED;
    if (incoming(me).stream().anyMatch(r -> r.sender().equals(other))) return RecentState.ASKS_YOU;
    if (recent.requestedAt() == null) return RecentState.NONE;
    return standing(me, other).isPresent() ? RecentState.REQUESTED : RecentState.NO_RESPONSE;
  }

  // Connections

  public List<Connection> of(UUID me) {
    return db.sql("select * from connection where :me in (low_id, high_id) order by created_at, id")
        .param("me", me)
        .query((row, n) -> view(row, me))
        .list();
  }

  public Optional<Connection> find(UUID me, UUID connectionId) {
    return db.sql("select * from connection where id = :id and :me in (low_id, high_id)")
        .param("id", connectionId)
        .param("me", me)
        .query((row, n) -> view(row, me))
        .optional();
  }

  private Optional<UUID> between(UUID a, UUID b) {
    var pair = Pair.of(a, b);
    return db.sql("select id from connection where low_id = ? and high_id = ?")
        .params(pair.low(), pair.high())
        .query(UUID.class)
        .optional();
  }

  void remove(UUID me, UUID connectionId) {
    var connection = find(me, connectionId).orElseThrow(ApiException::notFound);
    lock.run(() -> db.sql("delete from connection where id = ?").param(connectionId).update());
    changed(me, connection.partner());
  }

  /** Removes everything that links two people. Call inside the relationship lock. */
  public void sever(Pair pair) {
    for (var table : List.of("connection", "connection_request")) {
      db.sql("delete from " + table + " where low_id = ? and high_id = ?")
          .params(pair.low(), pair.high())
          .update();
    }
  }

  private int connectionCount(UUID person) {
    return db.sql("select count(*) from connection where :id in (low_id, high_id)")
        .param("id", person)
        .query(Integer.class)
        .single();
  }

  private void requireActive(UUID me) {
    var person = people.find(me).orElseThrow(ApiException::notFound);
    if (person.suspendedAt(clock.instant())) {
      throw new ApiException(HttpStatus.FORBIDDEN, "suspended");
    }
  }

  private void changed(UUID a, UUID b) {
    push.send(a, "home.changed");
    push.send(b, "home.changed");
  }

  private static Connection view(ResultSet row, UUID me) throws SQLException {
    var low = new Identity(row.getString("low_name"), row.getString("low_avatar"));
    var high = new Identity(row.getString("high_name"), row.getString("high_avatar"));
    var lowId = row.getObject("low_id", UUID.class);
    boolean iAmLow = lowId.equals(me);
    return new Connection(
        row.getObject("id", UUID.class),
        iAmLow ? row.getObject("high_id", UUID.class) : lowId,
        iAmLow ? high : low,
        iAmLow ? low : high);
  }

  static ApiException notAvailable() {
    return ApiException.conflict("not_available");
  }

  @Override
  public Map<String, Integer> purge(Instant now) {
    return Map.of(
        "connection_request",
        db.sql("delete from connection_request where expires_at <= ?").param(Sql.at(now)).update());
  }
}
