package app;

import static org.assertj.core.api.Assertions.assertThat;

import app.people.Identity;
import app.people.People;
import app.platform.RateLimiter;
import app.platform.RateLimiter.Action;
import java.time.Duration;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;

/** The table in ARCHITECTURE.md section 12. */
class LimitsTest extends Scenario {
  @Autowired RateLimiter limiter;
  @Autowired People people;

  @ParameterizedTest
  @CsvSource({
    "SESSION_CREATE_PER_IP, 100, 12000",
    "API_PER_IP, 1200, 50",
    "API, 60, 500",
    "SOCKET_OPEN, 10, 6000",
    "JOIN, 10, 6000",
    "STRANGER_MESSAGE, 8, 1000",
    "CHAT_MOVE, 6, 1500",
    "CHAT_REACTION, 10, 1000",
    "CHAT_WRITING, 6, 2000",
    "CHAT_TABLE, 12, 700",
    "CONNECTED_MESSAGE, 8, 1000",
    "CONNECTION_REQUEST, 10, 8640000",
    "REPORT, 5, 720000",
  })
  void eachLimitHoldsExactlyAndRefills(Action action, int burst, long refillMillis) {
    var someone = UUID.randomUUID();
    for (int i = 0; i < burst; i++) assertThat(limiter.allow(action, someone)).isTrue();
    assertThat(limiter.allow(action, someone)).isFalse();
    assertThat(limiter.allow(action, UUID.randomUUID())).as("nobody else is affected").isTrue();
    clock.advance(Duration.ofMillis(refillMillis - 1));
    assertThat(limiter.allow(action, someone)).isFalse();
    clock.advance(Duration.ofMillis(1));
    assertThat(limiter.allow(action, someone)).isTrue();
    assertThat(limiter.allow(action, someone)).isFalse();
  }

  @Test
  void joiningTooOftenIsRefusedWithAReason() throws Exception {
    for (int i = 0; i < 10; i++) a.tab.send("queue.join", "{}");
    a.tab.send("queue.join", "{}");
    assertThat(a.tab.await("error").path("code").asString()).isEqualTo("slow_down");
    clock.advance(Duration.ofSeconds(6));
    a.tab.drain();
    a.tab.send("queue.join", "{}");
    a.tab.await("queue.waiting");
  }

  @Test
  void aLectureHallBehindOneAddressCanUseTheApp() throws Exception {
    // 200 people arrive within about 20 minutes and each loads the page and its lists.
    for (int i = 0; i < 200; i++) {
      var session = people.create(new Identity("Amber Bat", "bat"));
      for (var path : new String[] {"/api/session", "/api/recents", "/api/requests"}) {
        var response =
            Stranger.HTTP.send(
                java.net.http.HttpRequest.newBuilder(
                        java.net.URI.create("http://localhost:" + port + path))
                    .header("Cookie", "__Host-sid=" + session.token())
                    .build(),
                java.net.http.HttpResponse.BodyHandlers.discarding());
        assertThat(response.statusCode()).as("person %d, %s", i, path).isEqualTo(200);
      }
    }
  }
}
