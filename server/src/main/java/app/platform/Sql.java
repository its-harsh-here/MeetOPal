package app.platform;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;

/** Conversions the JDBC driver does not do for {@link Instant}. */
public final class Sql {
  private Sql() {}

  public static Timestamp at(Instant instant) {
    return Timestamp.from(instant);
  }

  public static Instant instant(ResultSet row, String column) throws SQLException {
    var value = row.getTimestamp(column);
    return value == null ? null : value.toInstant();
  }
}
