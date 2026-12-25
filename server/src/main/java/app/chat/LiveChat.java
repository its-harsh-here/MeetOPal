package app.chat;

import app.chat.ChatEvents.Accepted;
import app.chat.ChatEvents.Ended;
import app.chat.ChatEvents.Matched;
import app.chat.ChatEvents.Message;
import app.chat.ChatEvents.Moved;
import app.chat.ChatEvents.OnTable;
import app.chat.ChatEvents.Partner;
import app.chat.ChatEvents.Reacted;
import app.chat.ChatEvents.Rejected;
import app.chat.ChatEvents.Resumed;
import app.chat.ChatEvents.Writing;
import app.people.Identity;
import app.platform.ClientPush;
import app.platform.Params;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * One conversation in memory: the only place its text exists on the server. Every method holds the
 * chat's own lock, so events reach each person in the order things happened. Pushing never blocks.
 */
final class LiveChat {
  record Line(long seq, UUID messageId, UUID sender, String text, Instant at) {}

  record Member(UUID person, Identity identity) {}

  private static final class Seat {
    final Member member;
    // Only a tab that has the conversation on screen receives messages live.
    boolean attached;
    Instant deadline;
    final Map<UUID, Accepted> accepted =
        new LinkedHashMap<>() {
          @Override
          protected boolean removeEldestEntry(Map.Entry<UUID, Accepted> eldest) {
            return size() > 200;
          }
        };

    Seat(Member member) {
      this.member = member;
    }
  }

  static final int REAL_TURNS = 6;

  final UUID id;
  final Instant startedAt;
  private final String epoch;
  private final boolean restored;
  private final ClientPush push;
  private final Seat first;
  private final Seat second;
  private final ArrayDeque<Line> buffer = new ArrayDeque<>();
  private final Map<UUID, Reaction[]> reactions = new HashMap<>();
  private final Table table;
  private long seq;
  private int turns;
  private UUID lastSender;
  private Instant lastActivity;
  private int closers;
  private Instant endedAt;

  LiveChat(
      UUID id,
      Instant startedAt,
      List<Member> members,
      String epoch,
      boolean restored,
      Instant now,
      ClientPush push,
      Table.Texts texts) {
    this.table = new Table(texts, new SecureRandom());
    this.id = id;
    this.startedAt = startedAt;
    this.first = new Seat(members.get(0));
    this.second = new Seat(members.get(1));
    this.epoch = epoch;
    this.restored = restored;
    this.lastActivity = now;
    this.push = push;
  }

  boolean has(UUID person) {
    return first.member.person().equals(person) || second.member.person().equals(person);
  }

  /** Whether both really talked: the same measure that grows the plant on the page. */
  synchronized boolean wasReal() {
    return turns >= REAL_TURNS;
  }

  synchronized boolean hasWords() {
    return seq > 0;
  }

  UUID partnerOf(UUID person) {
    return other(person).member.person();
  }

  Matched describeFor(UUID person) {
    return new Matched(id, epoch, other(person).member.identity(), startedAt);
  }

  /** Tells both that they are matched. Someone whose tab vanished meanwhile gets a grace period. */
  synchronized void announce(Instant now) {
    for (var seat : List.of(first, second)) {
      var person = seat.member.person();
      seat.attached = push.isConnected(person);
      push.send(person, "chat.matched", describeFor(person));
    }
    for (var seat : List.of(first, second)) {
      if (!seat.attached) startGrace(seat, now, Params.CHAT_RECONNECT_GRACE);
    }
  }

  /** After a restart nobody is here yet. */
  synchronized void awaitBoth(Instant now, Duration grace) {
    startGrace(first, now, grace);
    startGrace(second, now, grace);
  }

  /** Returns true if this was the first message. */
  synchronized boolean send(UUID person, UUID clientMessageId, String text, Instant now) {
    if (!open()) {
      reject(person, clientMessageId, "chat_ended");
      return false;
    }
    var seat = seat(person);
    var earlier = seat.accepted.get(clientMessageId);
    if (earlier != null) {
      push.send(person, "chat.accepted", earlier);
      return false;
    }
    var line = new Line(++seq, clientMessageId, person, text, now);
    buffer.addLast(line);
    if (lastSender != null && !lastSender.equals(person)) turns++;
    lastSender = person;
    if (buffer.size() > Params.CHAT_BUFFER) reactions.remove(buffer.removeFirst().messageId());
    lastActivity = now;
    var accepted = new Accepted(id, clientMessageId, line.seq(), now);
    seat.accepted.put(clientMessageId, accepted);
    var partner = other(person);
    if (partner.attached) push.send(partner.member.person(), "chat.message", view(line, partner));
    push.send(person, "chat.accepted", accepted);
    return seq == 1;
  }

  /** Sets, changes or (with null) takes back a reaction to something the other person said. */
  synchronized void react(UUID person, UUID messageId, Reaction reaction) {
    if (!open()) return;
    boolean theirs =
        buffer.stream()
            .anyMatch(l -> l.messageId().equals(messageId) && !l.sender().equals(person));
    if (!theirs) return; // Their own message, or one that is too old to be kept.
    reactions.computeIfAbsent(messageId, id -> new Reaction[2])[index(person)] = reaction;
    for (var seat : List.of(first, second)) {
      if (!seat.attached) continue;
      var viewer = seat.member.person();
      boolean mine = viewer.equals(person);
      push.send(viewer, "chat.reaction", new Reacted(id, messageId, mine, reaction));
    }
  }

  /** Shown live and never kept, like a move. */
  synchronized void writing(UUID person) {
    var partner = other(person);
    if (open() && partner.attached) {
      push.send(partner.member.person(), "chat.writing", new Writing(id));
    }
  }

  /** Returns false if the chat is already over. */
  synchronized boolean startTable(UUID person, Table.Kind kind, Instant now) {
    if (!open()) return false;
    table.start(kind, index(person));
    showTable(now);
    return true;
  }

  /** A choice that is no longer possible gets the current table back instead of an error. */
  synchronized void playTable(UUID person, int round, int choice, Instant now) {
    if (!open()) return;
    if (table.play(index(person), round, choice)) {
      showTable(now);
    } else {
      push.send(person, "chat.table", new OnTable(id, table.viewFor(index(person))));
    }
  }

  synchronized void clearTable(Instant now) {
    if (!open()) return;
    table.clear();
    showTable(now);
  }

  private void showTable(Instant now) {
    lastActivity = now;
    for (var seat : List.of(first, second)) {
      if (!seat.attached) continue;
      var viewer = seat.member.person();
      push.send(viewer, "chat.table", new OnTable(id, table.viewFor(index(viewer))));
    }
  }

  private int index(UUID person) {
    return first.member.person().equals(person) ? 0 : 1;
  }

  /** Shown live to whoever is there, and never kept or repeated. */
  synchronized void move(UUID person, Move move, Instant now) {
    if (!open()) return;
    lastActivity = now;
    var partner = other(person);
    if (partner.attached) push.send(partner.member.person(), "chat.move", new Moved(id, move));
  }

  void reject(UUID person, UUID clientMessageId, String code) {
    push.send(person, "chat.rejected", new Rejected(id, clientMessageId, code));
  }

  /** Brings a new tab up to date, then lets it receive live. */
  synchronized void resume(UUID person, String knownEpoch, long lastSeq) {
    if (!open()) {
      push.send(person, "chat.ended", ended());
      return;
    }
    var seat = seat(person);
    var partner = other(person);
    boolean sameServer = epoch.equals(knownEpoch);
    long from = sameServer ? lastSeq : 0;
    boolean missing = !buffer.isEmpty() && buffer.getFirst().seq() > from + 1;
    push.send(person, "chat.resumed", new Resumed(id, epoch, missing || (!sameServer && restored)));
    for (var line : buffer) {
      if (line.seq() > from) {
        push.send(person, "chat.message", view(line, seat));
      } else if (reactions.containsKey(line.messageId())) {
        // They have the message, but may have missed what happened to it.
        var given = reactions.get(line.messageId());
        var theirs = given[1 - index(person)];
        push.send(person, "chat.reaction", new Reacted(id, line.messageId(), false, theirs));
      }
    }
    push.send(person, "chat.table", new OnTable(id, table.viewFor(index(person))));
    boolean returned = seat.deadline != null;
    seat.attached = true;
    seat.deadline = null;
    push.send(person, "chat.partner", status(partner));
    if (returned) push.send(partner.member.person(), "chat.partner", status(seat));
  }

  synchronized void detach(UUID person, Instant now) {
    // A new tab may already have taken over by the time the old one's end is handled.
    if (!open() || push.isConnected(person)) return;
    startGrace(seat(person), now, Params.CHAT_RECONNECT_GRACE);
  }

  private void startGrace(Seat seat, Instant now, Duration grace) {
    seat.attached = false;
    seat.deadline = now.plus(grace);
    push.send(other(seat.member.person()).member.person(), "chat.partner", status(seat));
  }

  /** Why this chat should end by itself now, or null. */
  synchronized EndReason overdue(Instant now) {
    if (!open()) return null;
    if (passed(first.deadline, now) || passed(second.deadline, now)) {
      return EndReason.LOST_CONNECTION;
    }
    return passed(lastActivity.plus(Params.CHAT_IDLE_END), now) ? EndReason.IDLE : null;
  }

  /**
   * Stops all relaying while the end is written to the database. Every call must be followed by
   * {@link #finishClosing}.
   */
  synchronized void beginClosing() {
    closers++;
  }

  /** Tells both sides if the chat really ended; otherwise lets it continue. */
  synchronized void finishClosing(boolean ended, Instant now) {
    closers--;
    if (!ended || endedAt != null) return;
    endedAt = now;
    push.send(first.member.person(), "chat.ended", ended());
    push.send(second.member.person(), "chat.ended", ended());
  }

  /** The held text is due to be dropped. */
  synchronized boolean forgettable(Instant now) {
    return endedAt != null && passed(endedAt.plus(Params.CHAT_REPORT_HOLD), now);
  }

  /** The last lines of this conversation, for a report only. */
  synchronized List<Line> evidence(Instant now) {
    if (forgettable(now)) return List.of();
    return buffer.stream().skip(Math.max(0, buffer.size() - Params.EVIDENCE_MAX)).toList();
  }

  private boolean open() {
    return closers == 0 && endedAt == null;
  }

  private Ended ended() {
    return new Ended(id, endedAt == null ? null : endedAt.plus(Params.CHAT_REPORT_HOLD));
  }

  private Partner status(Seat seat) {
    return seat.deadline == null
        ? new Partner(id, "connected", null)
        : new Partner(id, "reconnecting", seat.deadline);
  }

  private Message view(Line line, Seat viewer) {
    boolean mine = line.sender().equals(viewer.member.person());
    var given = reactions.getOrDefault(line.messageId(), new Reaction[2]);
    int me = index(viewer.member.person());
    return new Message(
        id, line.seq(), line.messageId(), mine, line.text(), line.at(), given[me], given[1 - me]);
  }

  private Seat seat(UUID person) {
    return first.member.person().equals(person) ? first : second;
  }

  private Seat other(UUID person) {
    return first.member.person().equals(person) ? second : first;
  }

  private static boolean passed(Instant deadline, Instant now) {
    return deadline != null && !now.isBefore(deadline);
  }
}
