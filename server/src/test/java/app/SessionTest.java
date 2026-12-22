package app;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import app.platform.Params;
import app.platform.Purge;
import app.platform.RateLimiter;
import jakarta.servlet.http.Cookie;
import java.time.Duration;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

@DatabaseTest
class SessionTest {
  private static final Duration MS = Duration.ofMillis(1);
  private static final String FROG = "{\"name\":\"Cosmic Frog\",\"avatar\":\"frog\"}";
  @Autowired MockMvc http;
  @Autowired JdbcClient db;
  @Autowired TestClock clock;
  @Autowired Purge purge;
  @Autowired RateLimiter limits;

  @BeforeEach
  void reset() {
    limits.clear();
    db.sql("delete from principal").update();
  }

  @Test
  void startCreatesASessionThatIsRemembered() throws Exception {
    var cookie = start();
    assertThat(cookie.isHttpOnly()).isTrue();
    assertThat(cookie.getSecure()).isTrue();
    assertThat(cookie.getPath()).isEqualTo("/");
    http.perform(get("/api/session").cookie(cookie))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.identity.name").value("Cosmic Frog"))
        .andExpect(jsonPath("$.state").value("idle"));
  }

  @Test
  void startingAgainKeepsTheSameSession() throws Exception {
    var cookie = start();
    var before = people();
    http.perform(
            json(post("/api/session"), "{\"name\":\"Zebra Fox\",\"avatar\":\"fox\"}")
                .cookie(cookie))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.identity.name").value("Cosmic Frog"));
    assertThat(people()).isEqualTo(before);
  }

  @Test
  void onlyAHashOfTheTokenIsStored() throws Exception {
    var token = start().getValue();
    assertThat(
            db.sql("select count(*) from principal where token_hash = convert_to(?, 'UTF8')")
                .param(token)
                .query(Integer.class)
                .single())
        .isZero();
  }

  @ParameterizedTest
  @ValueSource(
      strings = {
        "{\"name\":\"Rude Word\",\"avatar\":\"frog\"}",
        "{\"name\":\"Cosmic Frog\",\"avatar\":\"dragon\"}",
        "{\"name\":\"Cosmic  Frog\",\"avatar\":\"frog\"}",
        "{\"name\":\"Cosmic\",\"avatar\":\"frog\"}",
        "{}",
        "not json"
      })
  void refusesIdentitiesOutsideTheList(String body) throws Exception {
    http.perform(json(post("/api/session"), body))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("invalid_request"));
  }

  @Test
  void identityCanBeChanged() throws Exception {
    var cookie = start();
    http.perform(
            json(put("/api/session/identity"), "{\"name\":\"Zebra Fox\",\"avatar\":\"fox\"}")
                .cookie(cookie))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.identity.name").value("Zebra Fox"));
  }

  @Test
  void idleSessionEndsExactlyAtTheLimit() throws Exception {
    var cookie = start();
    clock.advance(Params.SESSION_IDLE.minus(MS));
    // Look without using the session, because use would renew it.
    assertThat(readable(cookie)).isTrue();
    clock.advance(MS);
    assertThat(readable(cookie)).isFalse();
    http.perform(get("/api/session").cookie(cookie)).andExpect(status().isUnauthorized());
  }

  @Test
  void useRenewsTheIdleLimitButNeverTheAbsoluteOne() throws Exception {
    var cookie = start();
    var used = Duration.ZERO;
    var step = Duration.ofDays(29);
    while (used.plus(step).compareTo(Params.SESSION_ABSOLUTE) < 0) {
      clock.advance(step);
      used = used.plus(step);
      http.perform(get("/api/session").cookie(cookie)).andExpect(status().isOk());
    }
    clock.advance(Params.SESSION_ABSOLUTE.minus(used).minus(MS));
    http.perform(get("/api/session").cookie(cookie)).andExpect(status().isOk());
    clock.advance(MS);
    http.perform(get("/api/session").cookie(cookie)).andExpect(status().isUnauthorized());
  }

  @Test
  void purgeDeletesOnlyExpiredPeople() throws Exception {
    start();
    clock.advance(Params.SESSION_IDLE.minus(MS));
    var fresh = start();
    purge.run();
    assertThat(people()).isEqualTo(2);
    clock.advance(MS);
    purge.run();
    assertThat(people()).isEqualTo(1);
    http.perform(get("/api/session").cookie(fresh)).andExpect(status().isOk());
  }

  @Test
  void aCampusBehindOneAddressCanStartButAFloodCannot() throws Exception {
    for (int i = 0; i < 100; i++) start();
    http.perform(json(post("/api/session"), FROG)).andExpect(status().isTooManyRequests());
    clock.advance(Duration.ofSeconds(12));
    start();
  }

  private Cookie start() throws Exception {
    return http.perform(json(post("/api/session"), FROG))
        .andExpect(status().isCreated())
        .andReturn()
        .getResponse()
        .getCookie("__Host-sid");
  }

  private boolean readable(Cookie cookie) throws Exception {
    var hash =
        java.security.MessageDigest.getInstance("SHA-256").digest(cookie.getValue().getBytes());
    return db.sql("select idle_expires_at > ? from principal where token_hash = ?")
        .param(java.sql.Timestamp.from(clock.instant()))
        .param(hash)
        .query(Boolean.class)
        .single();
  }

  private int people() {
    return db.sql("select count(*) from principal").query(Integer.class).single();
  }

  private static MockHttpServletRequestBuilder json(
      MockHttpServletRequestBuilder request, String body) {
    return request
        .header("Origin", "https://test.example")
        .contentType("application/json")
        .content(body);
  }
}
