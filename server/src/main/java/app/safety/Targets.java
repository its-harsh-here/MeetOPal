package app.safety;

import app.chat.Chats;
import app.chat.Encounter;
import app.chat.Recents;
import app.connections.ConnectionMessages;
import app.connections.Connections;
import app.platform.ApiException;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Component;

/** Finds the person behind a target, or says it does not exist if it is not the caller's. */
@Component
class Targets {
  private final Chats chats;
  private final Recents recents;
  private final Connections connections;
  private final ConnectionMessages messages;

  Targets(Chats chats, Recents recents, Connections connections, ConnectionMessages messages) {
    this.chats = chats;
    this.recents = recents;
    this.connections = connections;
    this.messages = messages;
  }

  Encounter resolve(UUID me, Target target) {
    if (target == null || target.kind() == null || target.id() == null) {
      throw ApiException.invalid();
    }
    return switch (target.kind()) {
      case CHAT, RECENT -> met(me, target.id()).orElseThrow(ApiException::notFound);
      case REQUEST ->
          connections.incoming(me).stream()
              .filter(r -> r.id().equals(target.id()))
              .findFirst()
              .map(r ->
                  new Encounter(
                      r.encounterId(), r.sender(), r.own(), r.from(), words(me, r.encounterId())))
              .orElseThrow(ApiException::notFound);
      case CONNECTION ->
          connections
              .find(me, target.id())
              .map(c ->
                  new Encounter(
                      c.id(),
                      c.partner(),
                      c.own(),
                      c.partnerIdentity(),
                      messages.evidence(c.id()).stream()
                          .map(m -> new Encounter.Line(m.sender(), m.text(), m.at()))
                          .toList()))
              .orElseThrow(ApiException::notFound);
    };
  }

  /** The chat itself while its record exists, and the recent entry after that. */
  private Optional<Encounter> met(UUID me, UUID chatId) {
    return chats
        .encounter(me, chatId)
        .or(() ->
            recents
                .find(me, chatId)
                .map(r ->
                    new Encounter(chatId, r.partner(), r.own(), r.partnerIdentity(), List.of())));
  }

  private List<Encounter.Line> words(UUID me, UUID chatId) {
    return chats.encounter(me, chatId).map(Encounter::lines).orElse(List.of());
  }
}
