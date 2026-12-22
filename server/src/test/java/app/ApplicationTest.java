package app;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.web.servlet.MockMvc;

@DatabaseTest
class ApplicationTest {
  @Autowired JdbcClient db;
  @Autowired MockMvc http;

  @Test
  void migratesPostgres18() {
    assertThat(db.sql("show server_version").query(String.class).single()).startsWith("18.");
    assertThat(db.sql("select count(*) from principal").query(Long.class).single()).isZero();
  }

  @Test
  void deniesUnknownRoutes() throws Exception {
    http.perform(get("/api/presence")).andExpect(status().isOk());
    http.perform(get("/anything")).andExpect(status().isForbidden());
  }
}
