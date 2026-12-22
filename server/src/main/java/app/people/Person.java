package app.people;

import java.time.Instant;
import java.util.UUID;

/** A browser profile we recognise. Its id never leaves the server. */
public record Person(UUID id, Identity identity, Instant expiresAt, Instant suspendedUntil) {
  public boolean suspendedAt(Instant now) {
    return suspendedUntil != null && now.isBefore(suspendedUntil);
  }
}
