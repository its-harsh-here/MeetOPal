package app.chat;

import app.people.Identity;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** Who one person met, as both appeared at the time, and what was said if still held. */
public record Encounter(
    UUID id, UUID partner, Identity own, Identity partnerIdentity, List<Line> lines) {
  public record Line(UUID sender, String text, Instant at) {
    @Override
    public String toString() {
      return "Line";
    }
  }
}
