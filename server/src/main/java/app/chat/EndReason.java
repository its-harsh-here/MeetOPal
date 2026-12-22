package app.chat;

/** Kept with the chat record for an hour. The other person is never told which it was. */
public enum EndReason {
  LEFT,
  BLOCKED,
  LOST_CONNECTION,
  IDLE,
  SUSPENDED,
  SESSION_OVER
}
