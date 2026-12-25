package app.chat;

import app.people.Identity;
import java.time.Instant;
import java.util.UUID;

/** Payloads of the chat events in ARCHITECTURE.md section 11. */
public final class ChatEvents {
  public record Matched(UUID chatId, String epoch, Identity partner, Instant startedAt) {}

  record Accepted(UUID chatId, UUID clientMessageId, long seq, Instant at) {}

  record Rejected(UUID chatId, UUID clientMessageId, String code) {}

  record Message(
      UUID chatId,
      long seq,
      UUID messageId,
      boolean mine,
      String text,
      Instant at,
      Reaction myReaction,
      Reaction theirReaction) {}

  /** A null reaction means it was taken back. */
  record Reacted(UUID chatId, UUID messageId, boolean mine, Reaction reaction) {}

  record Writing(UUID chatId) {}

  /** A null table means it was cleared. */
  record OnTable(UUID chatId, Table.View table) {}

  record Partner(UUID chatId, String status, Instant deadline) {}

  record Moved(UUID chatId, Move move) {}

  record Resumed(UUID chatId, String epoch, boolean gap) {}

  record Ended(UUID chatId, Instant reportUntil) {}

  private ChatEvents() {}
}
