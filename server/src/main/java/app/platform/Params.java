package app.platform;

import java.time.Duration;

/** The named parameters of ARCHITECTURE.md section 3. Change them there first. */
public final class Params {
  public static final Duration SESSION_IDLE = Duration.ofDays(30);
  public static final Duration SESSION_ABSOLUTE = Duration.ofDays(180);
  public static final Duration SOCKET_PING = Duration.ofSeconds(20);
  public static final Duration SOCKET_DEAD = Duration.ofSeconds(50);
  public static final Duration CHAT_RECONNECT_GRACE = Duration.ofSeconds(60);
  public static final Duration CHAT_RESTART_GRACE = Duration.ofSeconds(120);
  public static final Duration CHAT_IDLE_END = Duration.ofMinutes(15);
  public static final int CHAT_BUFFER = 50;
  public static final Duration CHAT_REPORT_HOLD = Duration.ofMinutes(5);
  public static final Duration QUEUE_MAX_WAIT = Duration.ofMinutes(3);
  public static final Duration MATCH_REMATCH_COOLDOWN = Duration.ofMinutes(5);
  public static final int RECENT_MAX = 5;
  public static final Duration RECENT_TTL = Duration.ofDays(7);
  public static final Duration REQUEST_TTL = Duration.ofHours(48);
  public static final int CONNECTION_MAX = 20;
  public static final Duration CONNECTION_MESSAGE_TTL = Duration.ofHours(24);
  public static final int CONNECTION_MESSAGE_MAX = 200;
  public static final int MESSAGE_MAX = 1_000;
  public static final int FRAME_MAX_BYTES = 16 * 1024;
  public static final int EVIDENCE_MAX = 20;
  public static final Duration EVIDENCE_TTL = Duration.ofDays(30);
  public static final Duration REPORT_TTL = Duration.ofDays(90);
  public static final Duration AUDIT_TTL = Duration.ofDays(180);
  public static final Duration ENDED_CHAT_TTL = Duration.ofHours(1);
  public static final int PRESENCE_MIN_SHOWN = 10;

  private Params() {}
}
