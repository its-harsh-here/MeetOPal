package app.platform;

import java.util.Arrays;
import java.util.stream.Collectors;
import org.slf4j.Logger;

/**
 * Logs where a failure happened without its message, because exception messages can quote user
 * input or stored values.
 */
public final class SafeLog {
  private SafeLog() {}

  public static void error(Logger log, String event, Throwable e) {
    log.error("{} {}", event, describe(e));
  }

  static String describe(Throwable e) {
    var text = new StringBuilder();
    for (var cause = e; cause != null && text.length() < 4_000; cause = cause.getCause()) {
      text.append("type=").append(cause.getClass().getName()).append(" at=");
      text.append(
          Arrays.stream(cause.getStackTrace())
              .limit(6)
              .map(f -> f.getClassName() + ":" + f.getLineNumber())
              .collect(Collectors.joining(",")));
      text.append(' ');
    }
    return text.toString().trim();
  }
}
