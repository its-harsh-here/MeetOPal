package app;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.WebSocket;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** One person using the real HTTP and WebSocket interfaces. */
public class Stranger implements AutoCloseable {
  static final String ORIGIN = "https://test.example";
  static final HttpClient HTTP = HttpClient.newHttpClient();
  static final JsonMapper JSON = JsonMapper.builder().build();

  /** One browser tab. */
  public static class Tab implements WebSocket.Listener {
    private final LinkedBlockingQueue<JsonNode> events = new LinkedBlockingQueue<>();
    private final StringBuilder partial = new StringBuilder();
    final CompletableFuture<Integer> closed = new CompletableFuture<>();
    WebSocket socket;

    @Override
    public CompletionStage<?> onText(WebSocket ws, CharSequence data, boolean last) {
      partial.append(data);
      if (last) {
        events.add(JSON.readTree(partial.toString()));
        partial.setLength(0);
      }
      ws.request(1);
      return null;
    }

    @Override
    public CompletionStage<?> onClose(WebSocket ws, int status, String reason) {
      closed.complete(status);
      return null;
    }

    @Override
    public void onError(WebSocket ws, Throwable error) {
      closed.completeExceptionally(error);
    }

    public void send(String type, String data) {
      socket.sendText("{\"type\":\"%s\",\"data\":%s}".formatted(type, data), true).join();
    }

    /** The next event of this type; anything before it is skipped. */
    public JsonNode await(String type) throws InterruptedException {
      var skipped = new ArrayList<String>();
      while (true) {
        var event = events.poll(5, TimeUnit.SECONDS);
        assertThat(event)
            .as("waiting for %s after %s, socket %s", type, skipped, closed)
            .isNotNull();
        if (event.path("type").asString().equals(type)) return event.path("data");
        skipped.add(event.toString());
      }
    }

    /**
     * Everything that has arrived. The server answers a ping only after everything it queued
     * earlier, so this proves absence without waiting for time to pass.
     */
    public List<JsonNode> drain() throws InterruptedException {
      send("ping", "{}");
      var all = new ArrayList<JsonNode>();
      while (true) {
        var event = events.poll(5, TimeUnit.SECONDS);
        assertThat(event).as("waiting for pong, socket %s", closed).isNotNull();
        if (event.path("type").asString().equals("pong")) return all;
        all.add(event);
      }
    }

    public List<String> drainTypes() throws InterruptedException {
      return drain().stream().map(e -> e.path("type").asString()).toList();
    }

    /** Vanishes without a goodbye. */
    public void drop() {
      socket.abort();
    }

    public UUID say(String chatId, String text) {
      var id = UUID.randomUUID();
      say(chatId, id, text);
      return id;
    }

    public void say(String chatId, UUID id, String text) {
      send(
          "chat.send",
          "{\"chatId\":\"%s\",\"clientMessageId\":\"%s\",\"text\":%s}"
              .formatted(chatId, id, JSON.writeValueAsString(text)));
    }

    public void end(String chatId, boolean requeue) {
      send("chat.end", "{\"chatId\":\"%s\",\"requeue\":%s}".formatted(chatId, requeue));
    }

    public void resume(String chatId, String epoch, long lastSeq) {
      send(
          "chat.resume",
          "{\"chatId\":\"%s\",\"epoch\":\"%s\",\"lastSeq\":%d}".formatted(chatId, epoch, lastSeq));
    }
  }

  private final int port;
  public final String cookie;
  public Tab tab;

  public Stranger(int port, String name, String avatar) throws Exception {
    this.port = port;
    var response =
        call("POST", "/api/session", "{\"name\":\"%s\",\"avatar\":\"%s\"}".formatted(name, avatar));
    assertThat(response.statusCode()).isEqualTo(201);
    cookie = response.headers().firstValue("Set-Cookie").orElseThrow().split(";")[0];
  }

  public HttpResponse<String> call(String method, String path, String body) throws Exception {
    var request =
        HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
            .header("Origin", ORIGIN)
            .method(
                method,
                body == null
                    ? HttpRequest.BodyPublishers.noBody()
                    : HttpRequest.BodyPublishers.ofString(body));
    if (body != null) request.header("Content-Type", "application/json");
    if (cookie != null) request.header("Cookie", cookie);
    return HTTP.send(request.build(), HttpResponse.BodyHandlers.ofString());
  }

  public JsonNode get(String path) throws Exception {
    var response = call("GET", path, null);
    assertThat(response.statusCode()).as(path).isEqualTo(200);
    return JSON.readTree(response.body());
  }

  /** Opens a tab and returns its greeting. */
  public JsonNode connect() throws Exception {
    tab = new Tab();
    tab.socket =
        HTTP.newWebSocketBuilder()
            .header("Origin", ORIGIN)
            .header("Cookie", cookie)
            .buildAsync(URI.create("ws://localhost:" + port + "/ws"), tab)
            .join();
    return tab.await("session.ready");
  }

  @Override
  public void close() {
    if (tab != null) tab.drop();
  }
}
