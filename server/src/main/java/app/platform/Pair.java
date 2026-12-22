package app.platform;

import java.util.UUID;

/**
 * Two people in the order PostgreSQL sorts them, so that a pair has one row however it is named.
 * {@link UUID#compareTo} sorts differently; the text form sorts the same way as the database.
 */
public record Pair(UUID low, UUID high) {
  public static Pair of(UUID a, UUID b) {
    int order = a.toString().compareTo(b.toString());
    if (order == 0) throw new IllegalArgumentException("a person cannot pair with themselves");
    return order < 0 ? new Pair(a, b) : new Pair(b, a);
  }
}
