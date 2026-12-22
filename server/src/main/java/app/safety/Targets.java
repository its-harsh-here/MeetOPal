package app.safety;

import app.chat.Chats;
import app.chat.Encounter;
import app.platform.ApiException;
import java.util.UUID;
import org.springframework.stereotype.Component;

/** Finds the person behind a target, or says it does not exist if it is not the caller's. */
@Component
class Targets {
  private final Chats chats;

  Targets(Chats chats) {
    this.chats = chats;
  }

  Encounter resolve(UUID me, Target target) {
    if (target == null || target.kind() == null || target.id() == null) {
      throw ApiException.invalid();
    }
    return switch (target.kind()) {
      case CHAT -> chats.encounter(me, target.id()).orElseThrow(ApiException::notFound);
    };
  }
}
