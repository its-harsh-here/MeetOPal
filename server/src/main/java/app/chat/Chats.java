package app.chat;

import app.chat.LiveChat.Member;
import app.people.Identity;
import app.people.Person;
import app.people.RemovalListener;
import app.platform.ApiException;
import app.platform.ClientPush;
import app.platform.InstanceLease;
import app.platform.MessageText;
import app.platform.Pair;
import app.platform.Params;
import app.platform.Purge;
import app.platform.RelationshipLock;
import app.platform.SafeLog;
import app.platform.Sql;
import app.platform.Stats;
import app.platform.Stats.Stat;
import io.micrometer.core.instrument.MeterRegistry;
import java.io.IOException;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.annotation.Order;
import org.springframework.core.io.ClassPathResource;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import tools.jackson.databind.json.JsonMapper;

/** Conversations between strangers. The database knows who is paired; memory holds the words. */
@Service
@Order(20)
public class Chats implements InstanceLease.Listener, Purge.Job, RemovalListener {
  private static final Logger log = LoggerFactory.getLogger(Chats.class);

  private final Map<UUID, LiveChat> live = new ConcurrentHashMap<>();
  // Names the process that holds the text, so a page can tell that message numbers restarted.
  private final String epoch = UUID.randomUUID().toString().substring(0, 8);
  private final JdbcClient db;
  private final RelationshipLock lock;
  private final Recents recents;
  private final ClientPush push;
  private final Clock clock;
  private final MeterRegistry metrics;
  private final Stats stats;
  private final Table.Texts texts;

  Chats(
      JdbcClient db,
      RelationshipLock lock,
      Recents recents,
      ClientPush push,
      Clock clock,
      MeterRegistry metrics,
      Stats stats,
      JsonMapper json)
      throws IOException {
    try (var in = new ClassPathResource("play.json").getInputStream()) {
      texts = json.readValue(in, Table.Texts.class);
    }
    this.stats = stats;
    this.db = db;
    this.lock = lock;
    this.recents = recents;
    this.push = push;
    this.clock = clock;
    this.metrics = metrics;
    metrics.gaugeMapSize("chats.live", List.of(), live);
  }

  /** Call inside the relationship lock, then {@link #open} after it commits. */
  public UUID create(Person a, Person b) {
    var id = UUID.randomUUID();
    var pair = Pair.of(a.id(), b.id());
    db.sql("insert into chat (id, low_id, high_id, started_at) values (?, ?, ?, ?)")
        .params(id, pair.low(), pair.high(), Sql.at(clock.instant()))
        .update();
    for (var person : List.of(a, b)) {
      db.sql(
              """
              insert into chat_member (chat_id, principal_id, name, avatar, active)
              values (?, ?, ?, ?, true)
              """)
          .params(id, person.id(), person.identity().name(), person.identity().avatar())
          .update();
    }
    stats.count(Stat.CHATS);
    return id;
  }

  public void open(UUID chatId) {
    find(chatId, false).ifPresent(chat -> chat.announce(clock.instant()));
    metrics.counter("chats.started").increment();
  }

  public Optional<UUID> activeChatOf(UUID person) {
    return db.sql("select chat_id from chat_member where principal_id = ? and active")
        .param(person)
        .query(UUID.class)
        .optional();
  }

  /** What a returning tab needs in order to resume, if this person is chatting. */
  public Optional<ChatEvents.Matched> currentFor(UUID person) {
    return activeChatOf(person).flatMap(id -> find(id, false)).map(c -> c.describeFor(person));
  }

  public void send(UUID person, UUID chatId, UUID clientMessageId, String rawText) {
    var chat = require(person, chatId);
    var text = MessageText.clean(rawText).orElse(null);
    if (text == null) {
      chat.reject(person, clientMessageId, "empty");
    } else if (MessageText.tooLong(text)) {
      chat.reject(person, clientMessageId, "too_long");
    } else if (chat.send(person, clientMessageId, text, clock.instant())) {
      db.sql("update chat set spoke = true where id = ?").param(chatId).update();
    }
  }

  public void reject(UUID person, UUID chatId, UUID clientMessageId, String code) {
    require(person, chatId).reject(person, clientMessageId, code);
  }

  public void move(UUID person, UUID chatId, Move move) {
    require(person, chatId).move(person, move, clock.instant());
  }

  public void react(UUID person, UUID chatId, UUID messageId, Reaction reaction) {
    require(person, chatId).react(person, messageId, reaction);
  }

  public void writing(UUID person, UUID chatId) {
    require(person, chatId).writing(person);
  }

  /** Puts a question or a game on the table. The name must be one of {@link Table.Kind}. */
  public void startTable(UUID person, UUID chatId, String kind) {
    var chosen = Table.Kind.valueOf(kind);
    if (require(person, chatId).startTable(person, chosen, clock.instant())) {
      stats.count(Stat.GAMES);
    }
  }

  public void playTable(UUID person, UUID chatId, int round, int choice) {
    require(person, chatId).playTable(person, round, choice, clock.instant());
  }

  public void clearTable(UUID person, UUID chatId) {
    require(person, chatId).clearTable(clock.instant());
  }

  public void resume(UUID person, UUID chatId, String knownEpoch, long lastSeq) {
    require(person, chatId).resume(person, knownEpoch, lastSeq);
  }

  public void end(UUID person, UUID chatId, EndReason reason) {
    require(person, chatId);
    endWith(chatId, reason, () -> {});
  }

  /** Ends whatever chat this person is in, if any. */
  public void endCurrent(UUID person, EndReason reason) {
    activeChatOf(person).ifPresent(id -> endWith(id, reason, () -> {}));
  }

  /**
   * Ends a chat together with another change. Relaying stops first, so once anyone is told that the
   * chat ended, nothing more can arrive from it. If the change fails, the chat continues.
   */
  public void endWith(UUID chatId, EndReason reason, Runnable alsoInsideLock) {
    var chat = find(chatId, false).orElse(null);
    if (chat != null) chat.beginClosing();
    boolean ended = false;
    try {
      ended =
          lock.locked(() -> {
            alsoInsideLock.run();
            markEnded(chatId, reason, chat);
            return true;
          });
    } catch (DataAccessException e) {
      // The connection may have failed after the commit, so ask before letting the chat continue.
      ended = confirmedEnded(chatId);
      if (!ended) throw e;
    } finally {
      if (chat != null) chat.finishClosing(ended, clock.instant());
    }
  }

  private void markEnded(UUID chatId, EndReason reason, LiveChat chat) {
    var now = clock.instant();
    // The saved flag covers words said before a restart; memory covers one said just now.
    var spoke =
        db.sql(
                """
                update chat set ended_at = ?, end_reason = ?
                where id = ? and ended_at is null returning spoke
                """)
            .params(Sql.at(now), reason.name(), chatId)
            .query(Boolean.class)
            .optional();
    if (spoke.isEmpty()) return;
    if (spoke.get() || (chat != null && chat.hasWords())) recents.remember(chatId, now);
    db.sql("update chat_member set active = false where chat_id = ?").param(chatId).update();
    if (chat != null && chat.wasReal()) stats.count(Stat.CHATS_REAL);
    metrics.counter("chats.ended", "reason", reason.name()).increment();
  }

  private boolean confirmedEnded(UUID chatId) {
    try {
      return db.sql("select ended_at is not null from chat where id = ?")
          .param(chatId)
          .query(Boolean.class)
          .optional()
          .orElse(false);
    } catch (DataAccessException e) {
      return false;
    }
  }

  /** The chat these two people are in right now, if any. */
  public Optional<UUID> activeBetween(UUID a, UUID b) {
    var pair = Pair.of(a, b);
    return db.sql("select id from chat where low_id = ? and high_id = ? and ended_at is null")
        .params(pair.low(), pair.high())
        .query(UUID.class)
        .optional();
  }

  /**
   * One person's view of a chat that is going on or ended within the last hour. The words are
   * included only while memory still holds them.
   */
  public Optional<Encounter> encounter(UUID person, UUID chatId) {
    var chat = live.get(chatId);
    var lines =
        chat == null
            ? List.<Encounter.Line>of()
            : chat.evidence(clock.instant()).stream()
                .map(l -> new Encounter.Line(l.sender(), l.text(), l.at()))
                .toList();
    record Seat(UUID person, Identity identity) {}
    var seats =
        db.sql("select principal_id, name, avatar from chat_member where chat_id = ?")
            .param(chatId)
            .query((row, n) ->
                new Seat(
                    row.getObject("principal_id", UUID.class),
                    new Identity(row.getString("name"), row.getString("avatar"))))
            .list();
    var mine = seats.stream().filter(s -> s.person().equals(person)).findFirst();
    var other = seats.stream().filter(s -> !s.person().equals(person)).findFirst();
    if (mine.isEmpty() || other.isEmpty()) return Optional.empty();
    return Optional.of(
        new Encounter(
            chatId, other.get().person(), mine.get().identity(), other.get().identity(), lines));
  }

  /** Their tab closed or lost its connection. */
  public void detached(UUID person) {
    var now = clock.instant();
    live.values().stream().filter(c -> c.has(person)).forEach(c -> c.detach(person, now));
  }

  @Scheduled(fixedDelay = 1_000)
  public void tick() {
    var now = clock.instant();
    for (var chat : live.values()) {
      if (chat.forgettable(now)) {
        live.remove(chat.id);
        continue;
      }
      var reason = chat.overdue(now);
      if (reason == null) continue;
      try {
        endWith(chat.id, reason, () -> {});
      } catch (RuntimeException e) {
        SafeLog.error(log, "ending an overdue chat failed", e);
      }
    }
  }

  /** A new process has no text. Everyone gets time to come back and carry on. */
  @Override
  public void leaseAcquired() {
    live.clear();
    var active = db.sql("select id from chat where ended_at is null").query(UUID.class).list();
    for (var id : active) {
      find(id, true)
          .ifPresentOrElse(
              chat -> chat.awaitBoth(clock.instant(), Params.CHAT_RESTART_GRACE),
              () -> endWith(id, EndReason.SESSION_OVER, () -> {}));
    }
  }

  @Override
  public void beforeRemoval(UUID person) {
    endCurrent(person, EndReason.SESSION_OVER);
  }

  @Override
  public Map<String, Integer> purge(Instant now) {
    int rows =
        db.sql("delete from chat where ended_at <= ?")
            .param(Sql.at(now.minus(Params.ENDED_CHAT_TTL)))
            .update();
    return Map.of("chat", rows);
  }

  private LiveChat require(UUID person, UUID chatId) {
    var chat = live.get(chatId);
    if (chat == null || !chat.has(person)) throw ApiException.conflict("stale_chat");
    return chat;
  }

  private Optional<LiveChat> find(UUID chatId, boolean restored) {
    var known = live.get(chatId);
    if (known != null) return Optional.of(known);
    record Row(Instant startedAt, Member member) {}
    var rows =
        db.sql(
                """
                select c.started_at, m.principal_id, m.name, m.avatar
                from chat c join chat_member m on m.chat_id = c.id
                where c.id = ? and c.ended_at is null
                """)
            .param(chatId)
            .query((row, n) ->
                new Row(
                    Sql.instant(row, "started_at"),
                    new Member(
                        row.getObject("principal_id", UUID.class),
                        new Identity(row.getString("name"), row.getString("avatar")))))
            .list();
    if (rows.size() != 2) return Optional.empty();
    var members = rows.stream().map(Row::member).toList();
    return Optional.of(
        live.computeIfAbsent(
            chatId,
            id ->
                new LiveChat(
                    id,
                    rows.getFirst().startedAt(),
                    members,
                    epoch,
                    restored,
                    clock.instant(),
                    push,
                    texts)));
  }
}
