package app.people;

import java.util.UUID;

/** What a person is doing. Implemented by matching, which this package must not depend on. */
public interface Activity {
  enum State {
    IDLE,
    WAITING,
    CHATTING
  }

  /** Call inside the relationship lock when the answer decides something. */
  State stateOf(UUID person);
}
