package app.realtime;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
class PresenceController {
  record Presence(boolean shown, int count) {}

  @GetMapping("/api/presence")
  Presence presence() {
    return new Presence(false, 0);
  }
}
