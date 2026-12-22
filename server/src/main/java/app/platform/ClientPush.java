package app.platform;

import java.util.UUID;

/**
 * Sends events to a person's live tab. Never blocks, and keeps the order of calls. Does nothing if
 * they have no live tab.
 */
public interface ClientPush {
  void send(UUID person, String type, Object data);

  default void send(UUID person, String type) {
    send(person, type, java.util.Map.of());
  }

  boolean isConnected(UUID person);

  /** Closes the live tab because its session is over. */
  void endSession(UUID person);
}
