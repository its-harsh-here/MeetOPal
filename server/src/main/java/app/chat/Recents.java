package app.chat;

import app.people.Identity;
import app.platform.Pair;
import app.platform.Params;
import app.platform.Purge;
import app.platform.Sql;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;

/** The last few people someone talked to, as they appeared then. */
@Service
public class Recents implements Purge.Job {
  public record Recent(
      UUID encounterId,
      UUID partner,
      Identity partnerIdentity,
      Identity own,
      Instant requestedAt,
      Instant endedAt) {
    static Recent of(ResultSet row, int n) throws SQLException {
      return new Recent(
          row.getObject("encounter_id", UUID.class),
          row.getObject("partner_id", UUID.class),
          new Identity(row.getString("partner_name"), row.getString("partner_avatar")),
          new Identity(row.getString("own_name"), row.getString("own_avatar")),
          Sql.instant(row, "requested_at"),
          Sql.instant(row, "ended_at"));
    }
  }

  private final JdbcClient db;
  private final Clock clock;

  Recents(JdbcClient db, Clock clock) {
    this.db = db;
    this.clock = clock;
  }

  /** Newest first. */
  public List<Recent> of(UUID owner) {
    return db.sql(
            """
            select * from recent where owner_id = ? and expires_at > ?
            order by ended_at desc, encounter_id limit ?
            """)
        .params(owner, Sql.at(clock.instant()), Params.RECENT_MAX)
        .query(Recent::of)
        .list();
  }

  public Optional<Recent> find(UUID owner, UUID encounterId) {
    return db.sql("select * from recent where owner_id = ? and encounter_id = ? and expires_at > ?")
        .params(owner, encounterId, Sql.at(clock.instant()))
        .query(Recent::of)
        .optional();
  }

  public void markRequested(UUID owner, UUID encounterId) {
    db.sql("update recent set requested_at = ? where owner_id = ? and encounter_id = ?")
        .params(Sql.at(clock.instant()), owner, encounterId)
        .update();
  }

  /** Removes both people from each other's lists. */
  public void forget(Pair pair) {
    db.sql("delete from recent where (owner_id, partner_id) in ((?, ?), (?, ?))")
        .params(pair.low(), pair.high(), pair.high(), pair.low())
        .update();
  }

  /** Call inside the relationship lock, when a chat in which something was said ends. */
  void remember(UUID chatId, Instant endedAt) {
    // Meeting someone again moves them to the top, as they appeared this time.
    db.sql(
            """
            insert into recent
            select me.principal_id, other.principal_id, me.chat_id, other.name, other.avatar,
              me.name, me.avatar, null, :ended, :expires
            from chat_member me
            join chat_member other
              on other.chat_id = me.chat_id and other.principal_id <> me.principal_id
            where me.chat_id = :chat and not exists (
              select 1 from block b
              where b.low_id = least(me.principal_id, other.principal_id)
                and b.high_id = greatest(me.principal_id, other.principal_id))
            on conflict (owner_id, partner_id) do update set
              encounter_id = excluded.encounter_id,
              partner_name = excluded.partner_name, partner_avatar = excluded.partner_avatar,
              own_name = excluded.own_name, own_avatar = excluded.own_avatar,
              requested_at = null, ended_at = excluded.ended_at, expires_at = excluded.expires_at
            """)
        .param("chat", chatId)
        .param("ended", Sql.at(endedAt))
        .param("expires", Sql.at(endedAt.plus(Params.RECENT_TTL)))
        .update();
    db.sql(
            """
            delete from recent where (owner_id, partner_id) in (
              select owner_id, partner_id from (
                select owner_id, partner_id, row_number() over (
                  partition by owner_id order by ended_at desc, encounter_id) as place
                from recent
                where owner_id in (select principal_id from chat_member where chat_id = ?)
              ) ranked where place > ?)
            """)
        .params(chatId, Params.RECENT_MAX)
        .update();
  }

  @Override
  public Map<String, Integer> purge(Instant now) {
    return Map.of(
        "recent", db.sql("delete from recent where expires_at <= ?").param(Sql.at(now)).update());
  }
}
