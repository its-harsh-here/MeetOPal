package app.people;

import java.util.UUID;

/** Told just before a person's data is deleted, so that live chats and sockets can end first. */
public interface RemovalListener {
  void beforeRemoval(UUID person);
}
