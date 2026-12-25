package app.matching;

import app.chat.Chats;
import app.people.Activity;
import app.people.People;
import app.platform.ApiException;
import app.platform.AppProperties;
import app.platform.ClientPush;
import app.platform.InstanceLease;
import app.platform.Params;
import app.platform.RelationshipLock;
import app.platform.Sql;
import app.platform.Stats;
import app.platform.Stats.Stat;
import io.micrometer.core.instrument.MeterRegistry;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

/** Pairs people first come, first served. Every decision is made inside the relationship lock. */
@Service
@Order(10)
public class Matching implements Activity, InstanceLease.Listener {
  private sealed interface Outcome {
    record Waiting(Instant since) implements Outcome {}

    record AlreadyChatting() implements Outcome {}

    record Matched(UUID chatId) implements Outcome {}
  }

  private record Entry(UUID person, Instant since) {}

  private final JdbcClient db;
  private final RelationshipLock lock;
  private final InstanceLease lease;
  private final People people;
  private final Chats chats;
  private final ClientPush push;
  private final Clock clock;
  private final AppProperties properties;
  private final MeterRegistry metrics;
  private final Stats stats;

  Matching(
      JdbcClient db,
      RelationshipLock lock,
      InstanceLease lease,
      People people,
      Chats chats,
      ClientPush push,
      Clock clock,
      AppProperties properties,
      MeterRegistry metrics,
      Stats stats) {
    this.stats = stats;
    this.db = db;
    this.lock = lock;
    this.lease = lease;
    this.people = people;
    this.chats = chats;
    this.push = push;
    this.clock = clock;
    this.properties = properties;
    this.metrics = metrics;
  }

  /** Looks for a partner now, or waits for one. Safe to repeat. */
  public void join(UUID person) {
    if (!lease.isHeld() || properties.matchingPaused()) {
      throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "try_again");
    }
    var outcome = lock.locked(() -> decide(person));
    switch (outcome) {
      case Outcome.Matched(var chatId) -> chats.open(chatId);
      case Outcome.AlreadyChatting() ->
          chats.currentFor(person).ifPresent(chat -> push.send(person, "chat.matched", chat));
      case Outcome.Waiting(var since) -> {
        push.send(person, "queue.waiting", Map.of("since", since));
        // Their tab may have closed while we were deciding, after the close was handled.
        disconnected(person);
      }
    }
  }

  private Outcome decide(UUID person) {
    var me = people.find(person).orElseThrow(ApiException::notFound);
    if (me.suspendedAt(clock.instant())) {
      throw new ApiException(HttpStatus.FORBIDDEN, "suspended");
    }
    if (chats.activeChatOf(person).isPresent()) return new Outcome.AlreadyChatting();
    // Joining again while already waiting is not another search.
    if (waitingSince(person).isEmpty()) stats.count(Stat.SEARCHES);
    var matched = pair(person);
    if (matched.isPresent()) return new Outcome.Matched(matched.get());
    var now = clock.instant();
    db.sql("insert into queue_entry values (?, ?) on conflict do nothing")
        .params(person, Sql.at(now))
        .update();
    return new Outcome.Waiting(waitingSince(person).orElse(now));
  }

  /** Pairs this person with whoever has waited longest and is eligible. */
  private Optional<UUID> pair(UUID person) {
    var now = clock.instant();
    while (true) {
      var candidate =
          db.sql(
                  """
                  select q.principal_id from queue_entry q
                  join principal p on p.id = q.principal_id
                  where q.principal_id <> :me
                    and p.idle_expires_at > :now and p.absolute_expires_at > :now
                    and (p.suspended_until is null or p.suspended_until <= :now)
                    and not exists (
                      select 1 from block b
                      where b.low_id = least(q.principal_id, :me)
                        and b.high_id = greatest(q.principal_id, :me))
                    and not exists (
                      select 1 from connection c
                      where c.low_id = least(q.principal_id, :me)
                        and c.high_id = greatest(q.principal_id, :me))
                    and not exists (
                      select 1 from chat c
                      where c.low_id = least(q.principal_id, :me)
                        and c.high_id = greatest(q.principal_id, :me)
                        and c.ended_at > :cooldown)
                  order by q.enqueued_at, q.principal_id
                  limit 1
                  """)
              .param("me", person)
              .param("now", Sql.at(now))
              .param("cooldown", Sql.at(now.minus(Params.MATCH_REMATCH_COOLDOWN)))
              .query(UUID.class)
              .optional();
      if (candidate.isEmpty()) return Optional.empty();
      var partner = candidate.get();
      waitingSince(partner)
          .ifPresent(since -> metrics.timer("matching.wait").record(Duration.between(since, now)));
      remove(partner);
      if (!push.isConnected(partner)) continue;
      remove(person);
      return Optional.of(
          chats.create(people.find(person).orElseThrow(), people.find(partner).orElseThrow()));
    }
  }

  public void leave(UUID person) {
    lock.run(() -> remove(person));
  }

  /** Their tab closed. Does nothing if a new tab has already taken over. */
  public void disconnected(UUID person) {
    lock.run(() -> {
      if (!push.isConnected(person)) remove(person);
    });
  }

  /** When this person started waiting, if they are. */
  public Optional<Instant> waitingSince(UUID person) {
    return db.sql("select enqueued_at from queue_entry where principal_id = ?")
        .param(person)
        .query((row, n) -> Sql.instant(row, "enqueued_at"))
        .optional();
  }

  @Override
  public State stateOf(UUID person) {
    if (chats.activeChatOf(person).isPresent()) return State.CHATTING;
    return waitingSince(person).isPresent() ? State.WAITING : State.IDLE;
  }

  /**
   * Tells people who waited too long, and pairs people who became eligible for each other while
   * waiting, such as after a rematch cooldown.
   */
  @Scheduled(fixedDelay = 2_000)
  public void tick() {
    if (!lease.isHeld()) return;
    if (waiting().isEmpty()) return;
    var deadline = clock.instant().minus(Params.QUEUE_MAX_WAIT);
    var timedOut =
        lock.locked(() -> {
          var late = waiting().stream().filter(e -> !e.since().isAfter(deadline)).toList();
          for (var entry : late) {
            remove(entry.person());
            stats.count(Stat.SEARCHES_EMPTY);
          }
          return late;
        });
    timedOut.forEach(e -> push.send(e.person(), "queue.timed_out"));
    if (properties.matchingPaused()) return;
    for (var entry : waiting()) {
      lock.locked(() ->
              waitingSince(entry.person()).isPresent() && push.isConnected(entry.person())
                  ? pair(entry.person())
                  : Optional.<UUID>empty())
          .ifPresent(chats::open);
    }
  }

  /** Nobody is connected to a new process, so nobody is waiting. Pages join again by themselves. */
  @Override
  public void leaseAcquired() {
    db.sql("delete from queue_entry").update();
  }

  private void remove(UUID person) {
    db.sql("delete from queue_entry where principal_id = ?").param(person).update();
  }

  private List<Entry> waiting() {
    return db.sql("select * from queue_entry order by enqueued_at, principal_id")
        .query((row, n) ->
            new Entry(row.getObject("principal_id", UUID.class), Sql.instant(row, "enqueued_at")))
        .list();
  }
}
