package app;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import app.platform.InstanceLease;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.jdbc.autoconfigure.JdbcConnectionDetails;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.web.servlet.MockMvc;

@DatabaseTest
class ApplicationTest {
  @Autowired JdbcClient db;
  @Autowired MockMvc http;
  @Autowired InstanceLease lease;
  @Autowired JdbcConnectionDetails database;

  @Test
  void runsOnPostgres18() {
    assertThat(db.sql("show server_version").query(String.class).single()).startsWith("18.");
  }

  @Test
  void everyResponseIsPrivateAndUnknownRoutesLookMissing() throws Exception {
    for (var path : List.of("/api/presence", "/api/session", "/api/nothing", "/anything")) {
      http.perform(get(path)).andExpect(header().string("Cache-Control", "no-store"));
    }
    http.perform(get("/api/nothing"))
        .andExpect(status().isUnauthorized())
        .andExpect(jsonPath("$.code").value("no_session"));
  }

  @ParameterizedTest
  @ValueSource(strings = {"https://evil.example", "https://test.example.evil.example", "null"})
  void refusesChangesFromOtherSites(String origin) throws Exception {
    http.perform(
            post("/api/session")
                .header("Origin", origin)
                .contentType("application/json")
                .content("{}"))
        .andExpect(status().isForbidden())
        .andExpect(jsonPath("$.code").value("bad_origin"));
  }

  @Test
  void refusesChangesWithoutOriginOrJson() throws Exception {
    http.perform(post("/api/session").contentType("application/json").content("{}"))
        .andExpect(status().isForbidden());
    http.perform(
            post("/api/session")
                .header("Origin", "https://test.example")
                .contentType("text/plain")
                .content("{}"))
        .andExpect(status().isUnsupportedMediaType());
    http.perform(
            post("/api/session")
                .header("Origin", "https://test.example")
                .contentType("application/json")
                .content("x".repeat(40_000)))
        .andExpect(status().isContentTooLarge());
  }

  @Test
  void aSecondInstanceWaitsUntilTheFirstStops() throws Exception {
    assertThat(lease.isHeld()).isTrue();
    var constructor =
        InstanceLease.class.getDeclaredConstructor(JdbcConnectionDetails.class, List.class);
    constructor.setAccessible(true);
    var activated = new java.util.concurrent.CountDownLatch(1);
    var second =
        constructor.newInstance(
            database, List.<InstanceLease.Listener>of(() -> activated.countDown()));
    second.start();
    try {
      assertThat(second.isHeld()).isFalse();
      lease.stop();
      assertThat(activated.await(5, java.util.concurrent.TimeUnit.SECONDS)).isTrue();
    } finally {
      second.stop();
      lease.start();
    }
    for (int i = 0; i < 50 && !lease.isHeld(); i++) Thread.sleep(100);
    assertThat(lease.isHeld()).isTrue();
  }
}
