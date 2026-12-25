package app.realtime;

import app.chat.Move;
import app.chat.Reaction;
import java.util.UUID;
import tools.jackson.databind.JsonNode;

/** Everything a page may send. See ARCHITECTURE.md section 11. */
sealed interface ClientEvent {
  record Join() implements ClientEvent {}

  record Leave() implements ClientEvent {}

  record Send(UUID chatId, UUID clientMessageId, String text) implements ClientEvent {}

  record Act(UUID chatId, Move move) implements ClientEvent {}

  record React(UUID chatId, UUID messageId, Reaction reaction) implements ClientEvent {}

  record Writing(UUID chatId) implements ClientEvent {}

  record StartTable(UUID chatId, String kind) implements ClientEvent {}

  record PlayTable(UUID chatId, int round, int choice) implements ClientEvent {}

  record ClearTable(UUID chatId) implements ClientEvent {}

  record End(UUID chatId, boolean requeue) implements ClientEvent {}

  record Resume(UUID chatId, String epoch, long lastSeq) implements ClientEvent {}

  record Ping() implements ClientEvent {}

  /** Throws {@link IllegalArgumentException} for anything malformed or unknown. */
  static ClientEvent parse(JsonNode event) {
    var data = event.path("data");
    return switch (event.path("type").asString("")) {
      case "queue.join" -> new Join();
      case "queue.leave" -> new Leave();
      case "chat.send" ->
          new Send(id(data, "chatId"), id(data, "clientMessageId"), data.path("text").asString(""));
      case "chat.move" -> new Act(id(data, "chatId"), Move.valueOf(data.path("move").asString("")));
      case "chat.react" -> {
        var reaction = data.path("reaction");
        yield new React(
            id(data, "chatId"),
            id(data, "messageId"),
            reaction.isNull() ? null : Reaction.valueOf(reaction.asString("")));
      }
      case "chat.writing" -> new Writing(id(data, "chatId"));
      case "table.start" -> new StartTable(id(data, "chatId"), data.path("kind").asString(""));
      case "table.play" ->
          new PlayTable(
              id(data, "chatId"), data.path("round").asInt(-1), data.path("choice").asInt(-1));
      case "table.clear" -> new ClearTable(id(data, "chatId"));
      case "chat.end" -> new End(id(data, "chatId"), data.path("requeue").asBoolean(false));
      case "chat.resume" ->
          new Resume(
              id(data, "chatId"),
              data.path("epoch").asString(""),
              Math.max(0, data.path("lastSeq").asLong(0)));
      case "ping" -> new Ping();
      default -> throw new IllegalArgumentException("unknown event");
    };
  }

  private static UUID id(JsonNode data, String field) {
    return UUID.fromString(data.path(field).asString(""));
  }
}
