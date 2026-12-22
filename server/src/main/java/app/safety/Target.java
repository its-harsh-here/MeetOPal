package app.safety;

import java.util.UUID;

/**
 * Whom a block or report is about, named by where the person met them and never by who they are.
 */
record Target(Kind kind, UUID id) {
  enum Kind {
    CHAT,
    RECENT,
    REQUEST,
    CONNECTION
  }
}
