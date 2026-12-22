package app.realtime;

import java.io.IOException;
import java.util.UUID;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.PingMessage;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketMessage;
import org.springframework.web.socket.WebSocketSession;

/**
 * One browser tab. A thread of its own writes to it, so a slow network never holds up anyone else,
 * and events leave in the order they were queued.
 */
final class ClientSocket {
  private static final int MAX_QUEUED = 64 * 1024;

  private sealed interface Item {
    record Send(WebSocketMessage<?> message, int size) implements Item {}

    record Close(CloseStatus status) implements Item {}
  }

  final UUID person;
  final String network;
  private final WebSocketSession session;
  private final LinkedBlockingQueue<Item> queue = new LinkedBlockingQueue<>();
  private final AtomicInteger queued = new AtomicInteger();
  private final AtomicBoolean closing = new AtomicBoolean();
  private final Thread writer;
  private volatile long lastSeen = System.nanoTime();

  ClientSocket(UUID person, String network, WebSocketSession session) {
    this.person = person;
    this.network = network;
    this.session = session;
    this.writer = Thread.ofVirtual().name("socket-writer").start(this::write);
  }

  void send(String json) {
    if (closing.get()) return;
    if (queued.addAndGet(json.length()) > MAX_QUEUED) {
      closeNow(CloseStatus.SESSION_NOT_RELIABLE);
      return;
    }
    queue.add(new Item.Send(new TextMessage(json), json.length()));
  }

  void ping() {
    if (!closing.get()) queue.add(new Item.Send(new PingMessage(), 0));
  }

  /** Closes after everything already queued has been written. */
  void close(CloseStatus status) {
    if (closing.compareAndSet(false, true)) queue.add(new Item.Close(status));
  }

  /** For a tab that is not reading, so waiting for it would never end. */
  void closeNow(CloseStatus status) {
    closing.set(true);
    queue.add(new Item.Close(status)); // In case the writer is idle.
    Thread.ofVirtual().start(() -> closeSession(status)); // In case it is stuck writing.
  }

  void seen() {
    lastSeen = System.nanoTime();
  }

  long nanosSinceSeen() {
    return System.nanoTime() - lastSeen;
  }

  void awaitClosed(long millis) throws InterruptedException {
    writer.join(millis);
  }

  /**
   * Lets the writer finish. Never interrupts it: the writer may itself be running the cleanup that
   * follows a close, and an interrupt there would break its database connection.
   */
  void stop() {
    closing.set(true);
    queue.add(new Item.Close(CloseStatus.NORMAL));
  }

  private void write() {
    try {
      while (true) {
        switch (queue.take()) {
          case Item.Send(var message, var size) -> {
            session.sendMessage(message);
            queued.addAndGet(-size);
          }
          case Item.Close(var status) -> {
            closeSession(status);
            return;
          }
        }
      }
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
    } catch (IOException | IllegalStateException e) {
      closing.set(true);
      closeSession(CloseStatus.SESSION_NOT_RELIABLE);
    }
  }

  private void closeSession(CloseStatus status) {
    try {
      session.close(status);
    } catch (IOException | IllegalStateException e) {
      // Already gone, which is what we wanted.
    }
  }
}
