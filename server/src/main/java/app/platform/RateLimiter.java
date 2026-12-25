package app.platform;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import io.micrometer.core.instrument.MeterRegistry;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import org.springframework.stereotype.Component;

/** Token buckets in memory. The limits are the table in ARCHITECTURE.md section 12. */
@Component
public class RateLimiter {
  public enum Action {
    SESSION_CREATE_PER_IP(100, Duration.ofSeconds(12)),
    API_PER_IP(1_200, Duration.ofMillis(50)),
    API(60, Duration.ofMillis(500)),
    SOCKET_OPEN(10, Duration.ofSeconds(6)),
    JOIN(10, Duration.ofSeconds(6)),
    STRANGER_MESSAGE(8, Duration.ofSeconds(1)),
    CHAT_MOVE(6, Duration.ofMillis(1_500)),
    CHAT_REACTION(10, Duration.ofSeconds(1)),
    CHAT_WRITING(6, Duration.ofSeconds(2)),
    CHAT_TABLE(12, Duration.ofMillis(700)),
    CONNECTED_MESSAGE(8, Duration.ofSeconds(1)),
    CONNECTION_REQUEST(10, Duration.ofMinutes(144)),
    REPORT(5, Duration.ofMinutes(12));

    final int burst;
    final Duration perToken;

    Action(int burst, Duration perToken) {
      this.burst = burst;
      this.perToken = perToken;
    }
  }

  private record Key(Action action, Object subject) {}

  private static final class Bucket {
    double tokens;
    Instant updated;
  }

  // Long enough for the slowest bucket to refill completely, so eviction never grants extra tokens.
  private final Cache<Key, Bucket> buckets =
      Caffeine.newBuilder().maximumSize(500_000).expireAfterAccess(Duration.ofHours(25)).build();
  private final Cache<Key, Bucket> networkBuckets =
      Caffeine.newBuilder().maximumSize(100_000).expireAfterAccess(Duration.ofHours(1)).build();
  private final Clock clock;
  private final MeterRegistry metrics;

  RateLimiter(Clock clock, MeterRegistry metrics) {
    this.clock = clock;
    this.metrics = metrics;
  }

  /** Takes one token if there is one. */
  public boolean allow(Action action, Object subject) {
    var cache = action.name().endsWith("_PER_IP") ? networkBuckets : buckets;
    var bucket = cache.get(new Key(action, subject), k -> new Bucket());
    var now = clock.instant();
    boolean allowed;
    synchronized (bucket) {
      if (bucket.updated == null) {
        bucket.tokens = action.burst;
      } else {
        var elapsed = Math.max(0, Duration.between(bucket.updated, now).toMillis());
        bucket.tokens =
            Math.min(action.burst, bucket.tokens + (double) elapsed / action.perToken.toMillis());
      }
      bucket.updated = now;
      allowed = bucket.tokens >= 1;
      if (allowed) bucket.tokens -= 1;
    }
    if (!allowed) metrics.counter("limits.refused", "action", action.name()).increment();
    return allowed;
  }

  public void require(Action action, Object subject) {
    if (!allow(action, subject)) throw ApiException.slowDown();
  }

  /** For tests. */
  public void clear() {
    buckets.invalidateAll();
    networkBuckets.invalidateAll();
  }
}
