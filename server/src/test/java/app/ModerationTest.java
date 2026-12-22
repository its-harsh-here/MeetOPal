package app;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import app.people.Identity;
import app.people.People;
import app.platform.Params;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.RSASSASigner;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jose.jwk.gen.RSAKeyGenerator;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import com.sun.net.httpserver.HttpServer;
import java.net.InetSocketAddress;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.Date;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

@DatabaseTest
class ModerationTest {
  private static final String HOST = "ops.test.example";
  private static final RSAKey KEY = key("k1");
  private static final RSAKey FORGED = key("k1");
  private static String issuer;
  @Autowired MockMvc http;
  @Autowired JdbcClient db;
  @Autowired TestClock clock;
  @Autowired People people;
  @Autowired app.platform.Purge purge;
  private UUID reported;
  private UUID report;

  /** Stands in for the sign-in service's public key address. */
  @DynamicPropertySource
  static void signInService(DynamicPropertyRegistry registry) throws Exception {
    var server = HttpServer.create(new InetSocketAddress("localhost", 0), 0);
    var keys = new JWKSet(KEY.toPublicJWK()).toString().getBytes();
    server.createContext(
        "/cdn-cgi/access/certs",
        exchange -> {
          exchange.sendResponseHeaders(200, keys.length);
          try (var body = exchange.getResponseBody()) {
            body.write(keys);
          }
        });
    server.start();
    issuer = "http://localhost:" + server.getAddress().getPort();
    registry.add("app.ops.hostname", () -> HOST);
    registry.add("app.ops.issuer", () -> issuer);
    registry.add("app.ops.audience", () -> "this-page");
  }

  @BeforeEach
  void oneReportIsWaiting() {
    for (var table : List.of("report", "report_audit", "principal")) {
      db.sql("delete from " + table).update();
    }
    reported = people.create(new Identity("Zebra Fox", "fox")).person().id();
    report = addReport("<script>alert(1)</script>");
  }

  @Test
  void aModeratorReadsAndDecidesAndEveryStepIsRecorded() throws Exception {
    http.perform(ops(get("/ops/api/reports")))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$[0].id").value(report.toString()))
        .andExpect(jsonPath("$[0].lines").doesNotExist());
    http.perform(ops(get("/ops/api/reports/" + report)))
        .andExpect(jsonPath("$.lines[0].text").value("<script>alert(1)</script>"))
        .andExpect(jsonPath("$.reportedName").value("Zebra Fox"))
        .andExpect(
            content()
                .string(
                    org.hamcrest.Matchers.not(
                        org.hamcrest.Matchers.containsString(reported.toString()))));
    http.perform(decide("SUSPEND_DAY")).andExpect(status().isNoContent());
    assertThat(people.find(reported).orElseThrow().suspendedAt(clock.instant())).isTrue();
    http.perform(ops(get("/ops/api/reports"))).andExpect(jsonPath("$").isEmpty());
    assertThat(
            db.sql("select moderator || ' ' || action from report_audit order by id")
                .query(String.class)
                .list())
        .containsExactly(
            "mod@test.example LISTED",
            "mod@test.example READ",
            "mod@test.example SUSPEND_DAY",
            "mod@test.example LISTED");
  }

  @Test
  void dismissingTheLastReasonLiftsAnAutomaticPause() throws Exception {
    people.suspend(reported, clock.instant().plus(Duration.ofHours(24)));
    http.perform(decide("DISMISS")).andExpect(status().isNoContent());
    assertThat(people.find(reported).orElseThrow().suspendedAt(clock.instant())).isFalse();
  }

  @Test
  void dismissingOneReportKeepsASuspensionAnotherSupports() throws Exception {
    http.perform(decide("SUSPEND_SESSION")).andExpect(status().isNoContent());
    report = addReport("again");
    http.perform(decide("DISMISS")).andExpect(status().isNoContent());
    assertThat(people.find(reported).orElseThrow().suspendedAt(clock.instant())).isTrue();
  }

  @Test
  void expiredTextCannotBeReadEvenBeforeItIsPurged() throws Exception {
    clock.advance(Params.EVIDENCE_TTL.minusMillis(1));
    http.perform(ops(get("/ops/api/reports/" + report))).andExpect(jsonPath("$.lines[0]").exists());
    clock.advance(Duration.ofMillis(1));
    http.perform(ops(get("/ops/api/reports/" + report)))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.lines").isEmpty());
    clock.advance(Params.REPORT_TTL.minus(Params.EVIDENCE_TTL));
    http.perform(ops(get("/ops/api/reports/" + report))).andExpect(status().isNotFound());
  }

  @Test
  void theAccessRecordIsKeptForItsFullTimeAndThenDeleted() throws Exception {
    http.perform(ops(get("/ops/api/reports"))).andExpect(status().isOk());
    clock.advance(Params.AUDIT_TTL.minusMillis(1));
    purge.run();
    assertThat(db.sql("select count(*) from report_audit").query(Integer.class).single()).isOne();
    clock.advance(Duration.ofMillis(1));
    purge.run();
    assertThat(db.sql("select count(*) from report_audit").query(Integer.class).single()).isZero();
  }

  @Test
  void nobodyElseGetsIn() throws Exception {
    var hour = Instant.now().plusSeconds(3600);
    var bad =
        List.of(
            token(FORGED, issuer, "this-page", hour),
            token(KEY, "http://other.example", "this-page", hour),
            token(KEY, issuer, "another-page", hour),
            token(KEY, issuer, "this-page", Instant.now().minusSeconds(3600)),
            "nonsense");
    for (var path : List.of("/ops/", "/ops/api/reports", "/ops/api/reports/" + report)) {
      http.perform(onOpsHost(get(path))).andExpect(status().isForbidden());
      for (var token : bad) {
        http.perform(onOpsHost(get(path)).header("Cf-Access-Jwt-Assertion", token))
            .andExpect(status().isForbidden());
      }
      // A valid token on the public host name opens nothing.
      http.perform(get(path).header("Cf-Access-Jwt-Assertion", validToken()))
          .andExpect(status().is4xxClientError());
    }
    assertThat(db.sql("select count(*) from report_audit").query(Integer.class).single()).isZero();
  }

  @Test
  void decisionsNeedTheModeratorPagesOwnOrigin() throws Exception {
    http.perform(
            ops(post("/ops/api/reports/" + report + "/decision"))
                .header("Origin", "https://test.example")
                .contentType("application/json")
                .content("{\"decision\":\"DISMISS\"}"))
        .andExpect(status().isForbidden());
  }

  @Test
  void theOpsHostServesNothingButItsPage() throws Exception {
    http.perform(ops(get("/ops/"))).andExpect(status().isOk());
    http.perform(ops(get("/ops/ops.js"))).andExpect(status().isOk());
    http.perform(ops(get("/api/presence"))).andExpect(status().is4xxClientError());
  }

  private MockHttpServletRequestBuilder decide(String decision) {
    return ops(post("/ops/api/reports/" + report + "/decision"))
        .header("Origin", "https://" + HOST)
        .contentType("application/json")
        .content("{\"decision\":\"%s\"}".formatted(decision));
  }

  private static MockHttpServletRequestBuilder ops(MockHttpServletRequestBuilder request) {
    return onOpsHost(request).header("Cf-Access-Jwt-Assertion", validToken());
  }

  private static MockHttpServletRequestBuilder onOpsHost(MockHttpServletRequestBuilder request) {
    return request.with(r -> {
      r.setServerName(HOST);
      return r;
    });
  }

  private UUID addReport(String text) {
    var id = UUID.randomUUID();
    var now = clock.instant();
    db.sql(
            """
            insert into report values (?, ?, ?, ?, 'CHAT', ?, 'SPAM', '', 'Cosmic Frog',
              'Zebra Fox', true, 'OPEN', ?, ?)
            """)
        .params(
            id,
            UUID.randomUUID(),
            UUID.randomUUID(),
            reported,
            UUID.randomUUID(),
            Timestamp.from(now),
            Timestamp.from(now.plus(Params.REPORT_TTL)))
        .update();
    db.sql("insert into report_evidence values (?, 0, true, ?, ?, ?)")
        .params(id, text, Timestamp.from(now), Timestamp.from(now.plus(Params.EVIDENCE_TTL)))
        .update();
    return id;
  }

  private static String validToken() {
    return token(KEY, issuer, "this-page", Instant.now().plusSeconds(3600));
  }

  private static String token(RSAKey key, String from, String audience, Instant expires) {
    try {
      var jwt =
          new SignedJWT(
              new JWSHeader.Builder(JWSAlgorithm.RS256).keyID(key.getKeyID()).build(),
              new JWTClaimsSet.Builder()
                  .issuer(from)
                  .audience(audience)
                  .claim("email", "mod@test.example")
                  .expirationTime(Date.from(expires))
                  .build());
      jwt.sign(new RSASSASigner(key));
      return jwt.serialize();
    } catch (Exception e) {
      throw new IllegalStateException(e);
    }
  }

  private static RSAKey key(String id) {
    try {
      return new RSAKeyGenerator(2048).keyID(id).generate();
    } catch (Exception e) {
      throw new IllegalStateException(e);
    }
  }
}
