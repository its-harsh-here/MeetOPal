package app.people;

import app.platform.ApiException;
import app.platform.Params;
import app.platform.Purge;
import app.platform.RelationshipLock;
import app.platform.Sql;
import app.platform.Stats;
import app.platform.Stats.Stat;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;

/** Anonymous people and their sessions. */
@Service
public class People implements Purge.Job {
  /** The only moment the credential exists outside the cookie. */
  public record NewSession(String token, Person person) {
    @Override
    public String toString() {
      return "NewSession";
    }
  }

  private static final Duration RENEW_AFTER = Duration.ofHours(1);
  private static final RowMapper<Person> PERSON =
      (row, n) -> {
        var idle = Sql.instant(row, "idle_expires_at");
        var absolute = Sql.instant(row, "absolute_expires_at");
        return new Person(
            row.getObject("id", UUID.class),
            new Identity(row.getString("name"), row.getString("avatar")),
            idle.isBefore(absolute) ? idle : absolute,
            Sql.instant(row, "suspended_until"));
      };

  private final JdbcClient db;
  private final Clock clock;
  private final RelationshipLock lock;
  private final IdentityCatalog catalog;
  private final ObjectProvider<Activity> activity;
  private final ObjectProvider<RemovalListener> removalListeners;
  private final Stats stats;
  private final SecureRandom random = new SecureRandom();

  People(
      JdbcClient db,
      Clock clock,
      RelationshipLock lock,
      IdentityCatalog catalog,
      ObjectProvider<Activity> activity,
      ObjectProvider<RemovalListener> removalListeners,
      Stats stats) {
    this.stats = stats;
    this.db = db;
    this.clock = clock;
    this.lock = lock;
    this.catalog = catalog;
    this.activity = activity;
    this.removalListeners = removalListeners;
  }

  public NewSession create(Identity identity) {
    requireListed(identity);
    var bytes = new byte[32];
    random.nextBytes(bytes);
    var token = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    var now = clock.instant();
    var person =
        db.sql(
                """
                insert into principal
                  (id, token_hash, name, avatar, created_at, idle_expires_at, absolute_expires_at)
                values (:id, :hash, :name, :avatar, :now, :idle, :absolute)
                returning *
                """)
            .param("id", UUID.randomUUID())
            .param("hash", hash(token))
            .param("name", identity.name())
            .param("avatar", identity.avatar())
            .param("now", Sql.at(now))
            .param("idle", Sql.at(now.plus(Params.SESSION_IDLE)))
            .param("absolute", Sql.at(now.plus(Params.SESSION_ABSOLUTE)))
            .query(PERSON)
            .single();
    stats.count(Stat.PEOPLE_NEW);
    return new NewSession(token, person);
  }

  /** Finds the person for a cookie value and renews the idle limit, at most hourly. */
  public Optional<Person> authenticate(String token) {
    if (token == null || token.length() != 43) return Optional.empty();
    var now = clock.instant();
    var person =
        db.sql(
                """
                select * from principal
                where token_hash = :hash and idle_expires_at > :now and absolute_expires_at > :now
                """)
            .param("hash", hash(token))
            .param("now", Sql.at(now))
            .query(PERSON)
            .optional();
    person.ifPresent(p -> renew(p.id()));
    return person;
  }

  public void renew(UUID person) {
    var now = clock.instant();
    var before =
        db.sql(
                """
                update principal set idle_expires_at = :idle
                where id = :id and idle_expires_at > :now and idle_expires_at < :stale
                returning old.idle_expires_at as before
                """)
            .param("id", person)
            .param("now", Sql.at(now))
            .param("idle", Sql.at(now.plus(Params.SESSION_IDLE)))
            .param("stale", Sql.at(now.plus(Params.SESSION_IDLE).minus(RENEW_AFTER)))
            .query((row, n) -> Sql.instant(row, "before"))
            .optional();
    // The old limit tells when they were last here.
    before
        .map(limit -> LocalDate.ofInstant(limit.minus(Params.SESSION_IDLE), ZoneOffset.UTC))
        .filter(lastDay -> lastDay.isBefore(stats.today()))
        .ifPresent(lastDay -> stats.count(Stat.PEOPLE_RETURNED));
  }

  public Optional<Person> find(UUID person) {
    return db.sql(
            """
            select * from principal
            where id = :id and idle_expires_at > :now and absolute_expires_at > :now
            """)
        .param("id", person)
        .param("now", Sql.at(clock.instant()))
        .query(PERSON)
        .optional();
  }

  public Activity.State stateOf(UUID person) {
    var source = activity.getIfAvailable();
    return source == null ? Activity.State.IDLE : source.stateOf(person);
  }

  public void changeIdentity(UUID person, Identity identity) {
    requireListed(identity);
    lock.run(() -> {
      if (stateOf(person) != Activity.State.IDLE) throw ApiException.conflict("busy");
      db.sql("update principal set name = :name, avatar = :avatar where id = :id")
          .param("name", identity.name())
          .param("avatar", identity.avatar())
          .param("id", person)
          .update();
    });
  }

  public void suspend(UUID person, Instant until) {
    db.sql("update principal set suspended_until = :until where id = :id")
        .param("until", Sql.at(until))
        .param("id", person)
        .update();
  }

  @Override
  public Map<String, Integer> purge(Instant now) {
    List<UUID> expired =
        db.sql(
                """
                select id from principal
                where idle_expires_at <= :now or absolute_expires_at <= :now
                """)
            .param("now", Sql.at(now))
            .query(UUID.class)
            .list();
    for (var person : expired) {
      removalListeners.orderedStream().forEach(l -> l.beforeRemoval(person));
      db.sql("delete from principal where id = ?").param(person).update();
    }
    return Map.of("person", expired.size());
  }

  private void requireListed(Identity identity) {
    if (!catalog.contains(identity)) throw ApiException.invalid();
  }

  private static byte[] hash(String token) {
    try {
      return MessageDigest.getInstance("SHA-256")
          .digest(token.getBytes(java.nio.charset.StandardCharsets.US_ASCII));
    } catch (NoSuchAlgorithmException e) {
      throw new IllegalStateException(e);
    }
  }
}
