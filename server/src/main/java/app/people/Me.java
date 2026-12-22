package app.people;

import java.security.Principal;
import java.util.UUID;

/** Whoever holds the session cookie of the current request or socket. */
public record Me(UUID id) implements Principal {
  @Override
  public String getName() {
    return id.toString();
  }
}
