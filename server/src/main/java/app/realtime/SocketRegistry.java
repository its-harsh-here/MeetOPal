package app.realtime;

import app.platform.ClientPush;
import app.platform.InstanceLease;
import app.platform.Params;
import io.micrometer.core.instrument.MeterRegistry;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.context.SmartLifecycle;
import org.springframework.core.annotation.Order;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.CloseStatus;
import tools.jackson.databind.json.JsonMapper;

/** The one live tab of each connected person. */
@Component
@Order(100)
class SocketRegistry implements ClientPush, InstanceLease.Listener, SmartLifecycle {
  static final CloseStatus SESSION_OVER = new CloseStatus(4001, "session_over");
  static final CloseStatus OPENED_ELSEWHERE = new CloseStatus(4009, "opened_elsewhere");
  static final int MAX_PER_NETWORK = 600;

  private record Event(String type, Object data) {}

  private final Map<UUID, ClientSocket> live = new ConcurrentHashMap<>();
  private static final Duration SETTLING = Duration.ofMinutes(2);

  private final JsonMapper json;
  private final Clock clock;
  private volatile Instant startedAt;
  private volatile boolean running;

  SocketRegistry(JsonMapper json, Clock clock, MeterRegistry metrics) {
    this.json = json;
    this.clock = clock;
    metrics.gaugeMapSize("sockets.live", List.of(), live);
  }

  /** The newest tab takes over. An older one is told so, and does not come back by itself. */
  void register(ClientSocket socket) {
    var older = live.put(socket.person, socket);
    if (older != null) older.close(OPENED_ELSEWHERE);
  }

  /** Returns false if another tab had already taken over. */
  boolean unregister(ClientSocket socket) {
    socket.stop();
    return live.remove(socket.person, socket);
  }

  boolean isCurrent(ClientSocket socket) {
    return live.get(socket.person) == socket;
  }

  boolean hasRoomFor(String network) {
    return live.values().stream()
            .filter(s -> s.network.equals(network))
            .limit(MAX_PER_NETWORK)
            .count()
        < MAX_PER_NETWORK;
  }

  int count() {
    return live.size();
  }

  @Override
  public void send(UUID person, String type, Object data) {
    var socket = live.get(person);
    if (socket != null) socket.send(json.writeValueAsString(new Event(type, data)));
  }

  @Override
  public boolean isConnected(UUID person) {
    return live.containsKey(person);
  }

  @Override
  public void endSession(UUID person) {
    var socket = live.get(person);
    if (socket != null) socket.close(SESSION_OVER);
  }

  /** Browsers answer pings even in background tabs, where page timers are slowed down. */
  @Scheduled(fixedRate = 20_000)
  void ping() {
    for (var socket : live.values()) {
      if (socket.nanosSinceSeen() > Params.SOCKET_DEAD.toNanos()) {
        socket.closeNow(CloseStatus.SESSION_NOT_RELIABLE);
      } else {
        socket.ping();
      }
    }
  }

  @Override
  public void leaseAcquired() {
    startedAt = clock.instant();
  }

  /** False just after a restart, while people are still reconnecting. */
  boolean isSettled() {
    return startedAt != null && !clock.instant().isBefore(startedAt.plus(SETTLING));
  }

  @Override
  public void leaseLost() {
    live.values().forEach(socket -> socket.close(CloseStatus.SERVICE_RESTARTED));
  }

  @Override
  public void start() {
    running = true;
  }

  /** Runs before anything else shuts down, while chats and the database still work. */
  @Override
  public void stop() {
    running = false;
    var sockets = List.copyOf(live.values());
    for (var socket : sockets) {
      send(socket.person, "server.draining", Map.of());
      socket.close(CloseStatus.SERVICE_RESTARTED);
    }
    try {
      for (var socket : sockets) socket.awaitClosed(100);
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
    }
  }

  @Override
  public boolean isRunning() {
    return running;
  }

  @Override
  public int getPhase() {
    return Integer.MAX_VALUE;
  }
}
