package app.platform;

import io.micrometer.core.instrument.MeterRegistry;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicLong;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.annotation.Order;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Physically deletes expired rows. This only frees space: readers must already refuse expired rows
 * themselves.
 */
@Component
@Order(0)
public class Purge implements InstanceLease.Listener {
  public interface Job {
    /** Deletes what has expired at {@code now} and returns row counts by kind. */
    Map<String, Integer> purge(Instant now);
  }

  private static final Logger log = LoggerFactory.getLogger(Purge.class);
  private final List<Job> jobs;
  private final Clock clock;
  private final MeterRegistry metrics;
  private final AtomicLong lastSuccess = new AtomicLong();
  private volatile boolean active;

  Purge(List<Job> jobs, Clock clock, MeterRegistry metrics) {
    this.jobs = jobs;
    this.clock = clock;
    this.metrics = metrics;
    metrics.gauge("purge.last.success.seconds", lastSuccess);
  }

  @Override
  public void leaseAcquired() {
    run();
    active = true;
  }

  @Override
  public void leaseLost() {
    active = false;
  }

  @Scheduled(fixedDelay = 60_000, initialDelay = 60_000)
  void scheduled() {
    if (!active) return;
    try {
      run();
    } catch (RuntimeException e) {
      SafeLog.error(log, "purge failed", e);
    }
  }

  public void run() {
    var now = clock.instant();
    for (var job : jobs) {
      job.purge(now)
          .forEach((kind, rows) -> metrics.counter("purge.rows", "kind", kind).increment(rows));
    }
    lastSuccess.set(now.getEpochSecond());
  }
}
