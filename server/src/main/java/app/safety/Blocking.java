package app.safety;

import app.chat.Chats;
import app.chat.EndReason;
import app.chat.Recents;
import app.connections.Connections;
import app.platform.ClientPush;
import app.platform.Pair;
import app.platform.RelationshipLock;
import app.platform.Sql;
import java.time.Clock;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;

/** Keeps two people apart for as long as both are recognised. */
@Service
class Blocking {
  private final JdbcClient db;
  private final RelationshipLock lock;
  private final Chats chats;
  private final Recents recents;
  private final Connections connections;
  private final ClientPush push;
  private final Clock clock;

  Blocking(
      JdbcClient db,
      RelationshipLock lock,
      Chats chats,
      Recents recents,
      Connections connections,
      ClientPush push,
      Clock clock) {
    this.recents = recents;
    this.connections = connections;
    this.push = push;
    this.db = db;
    this.lock = lock;
    this.chats = chats;
    this.clock = clock;
  }

  /** When this returns, nothing more can pass between them. Safe to repeat. */
  void block(UUID me, UUID other) {
    var chat = chats.activeBetween(me, other);
    if (chat.isPresent()) {
      chats.endWith(chat.get(), EndReason.BLOCKED, () -> separate(me, other));
    } else {
      lock.run(() -> separate(me, other));
    }
    // They may have been matched just before the block was saved. That cannot happen again now.
    chats
        .activeBetween(me, other)
        .ifPresent(late -> chats.endWith(late, EndReason.BLOCKED, () -> {}));
    push.send(me, "home.changed");
    push.send(other, "home.changed");
  }

  private void separate(UUID me, UUID other) {
    var pair = Pair.of(me, other);
    db.sql("insert into block values (?, ?, ?, ?) on conflict do nothing")
        .params(pair.low(), pair.high(), me, Sql.at(clock.instant()))
        .update();
    recents.forget(pair);
    connections.sever(pair);
  }
}
