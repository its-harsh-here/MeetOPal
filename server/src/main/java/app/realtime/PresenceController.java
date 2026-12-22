package app.realtime;

import app.platform.Params;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/** How many people have the app open, or nothing when the number would mislead. */
@RestController
class PresenceController {
  record Presence(boolean shown, int count) {}

  private final SocketRegistry registry;

  PresenceController(SocketRegistry registry) {
    this.registry = registry;
  }

  @GetMapping("/api/presence")
  Presence presence() {
    int count = registry.count();
    boolean meaningful = registry.isSettled() && count >= Params.PRESENCE_MIN_SHOWN;
    return new Presence(meaningful, meaningful ? count : 0);
  }
}
