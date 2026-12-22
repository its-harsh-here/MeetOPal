package app.platform;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.time.Duration;
import java.util.function.Supplier;
import java.util.stream.Stream;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.health.contributor.Health;
import org.springframework.boot.health.contributor.HealthIndicator;
import org.springframework.boot.jdbc.autoconfigure.JdbcConnectionDetails;
import org.springframework.context.SmartLifecycle;
import org.springframework.stereotype.Component;

/**
 * Lets exactly one instance hold sockets and match people. The lease is a session-level advisory
 * lock on a connection of its own, so it must never go through a transaction pooler.
 */
@Component("lease")
public class InstanceLease implements SmartLifecycle, HealthIndicator {
  /** Called in {@link org.springframework.core.annotation.Order} order. */
  public interface Listener {
    /** Before the instance reports ready. */
    void leaseAcquired();

    default void leaseLost() {}
  }

  private static final Logger log = LoggerFactory.getLogger(InstanceLease.class);
  private static final long KEY = 2;
  private static final Duration RETRY = Duration.ofSeconds(1);
  private static final Duration CHECK = Duration.ofSeconds(5);
  private static final Duration RECOVERY = Duration.ofSeconds(30);

  private final JdbcConnectionDetails database;
  private final Supplier<Stream<Listener>> listeners;
  private volatile boolean running;
  private volatile boolean held;
  private Connection connection;
  private Thread thread;

  /** Looks listeners up late, because some of them need the lease themselves. */
  @Autowired
  InstanceLease(JdbcConnectionDetails database, ObjectProvider<Listener> listeners) {
    this(database, listeners::orderedStream);
  }

  InstanceLease(JdbcConnectionDetails database, Supplier<Stream<Listener>> listeners) {
    this.database = database;
    this.listeners = listeners;
  }

  public boolean isHeld() {
    return held;
  }

  @Override
  public void start() {
    running = true;
    if (tryAcquire()) activate();
    thread = Thread.ofVirtual().name("instance-lease").start(this::maintain);
  }

  private void maintain() {
    try {
      while (running) {
        if (held) {
          Thread.sleep(CHECK);
          if (!connectionWorks()) recover();
        } else {
          Thread.sleep(RETRY);
          if (tryAcquire()) activate();
        }
      }
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
    }
  }

  private void activate() {
    try {
      listeners.get().forEach(Listener::leaseAcquired);
      held = true;
      log.info("lease acquired");
    } catch (RuntimeException e) {
      SafeLog.error(log, "activation failed", e);
      release();
    }
  }

  /** Matching stops at once; existing chats keep relaying while we try to get the lease back. */
  private void recover() throws InterruptedException {
    held = false;
    log.warn("lease connection lost");
    release();
    var deadline = System.nanoTime() + RECOVERY.toNanos();
    while (running && System.nanoTime() < deadline) {
      if (tryAcquire()) {
        held = true;
        log.info("lease recovered");
        return;
      }
      Thread.sleep(RETRY);
    }
    listeners.get().forEach(Listener::leaseLost);
  }

  private boolean tryAcquire() {
    try {
      connection =
          DriverManager.getConnection(
              database.getJdbcUrl(), database.getUsername(), database.getPassword());
      connection.setNetworkTimeout(Runnable::run, 3_000);
      try (var statement = connection.createStatement()) {
        // Without these, the server could keep a dead instance's lock for hours.
        statement.execute(
            "set tcp_keepalives_idle = 5; set tcp_keepalives_interval = 5;"
                + " set tcp_keepalives_count = 3");
        try (var row = statement.executeQuery("select pg_try_advisory_lock(" + KEY + ")")) {
          row.next();
          if (row.getBoolean(1)) return true;
        }
      }
    } catch (SQLException e) {
      log.warn("lease attempt failed state={}", e.getSQLState());
    }
    release();
    return false;
  }

  private boolean connectionWorks() {
    try (var statement = connection.createStatement()) {
      statement.execute("select 1");
      return true;
    } catch (SQLException e) {
      return false;
    }
  }

  private void release() {
    try {
      if (connection != null) connection.close();
    } catch (SQLException e) {
      log.debug("closing the lease connection failed");
    }
    connection = null;
  }

  @Override
  public void stop() {
    running = false;
    held = false;
    if (thread != null) thread.interrupt();
    release();
  }

  @Override
  public boolean isRunning() {
    return running;
  }

  /** Stops after the web server, so the next instance waits until this one has drained. */
  @Override
  public int getPhase() {
    return 0;
  }

  @Override
  public Health health() {
    return held ? Health.up().build() : Health.down().build();
  }
}
