package app.realtime;

import app.people.RemovalListener;
import app.platform.ClientPush;
import java.util.UUID;
import org.springframework.stereotype.Component;

/** Closes the socket of a person whose session is about to be deleted. */
@Component
class SessionEnd implements RemovalListener {
  private final ClientPush push;

  SessionEnd(ClientPush push) {
    this.push = push;
  }

  @Override
  public void beforeRemoval(UUID person) {
    push.endSession(person);
  }
}
