package app;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.URI;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Base64;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

/** Everything in one container: pages, server and a password for moderators. */
@DatabaseTest
class TrialTest {
  private static final String PASSWORD = "a-long-password-for-the-tests";
  @LocalServerPort int port;

  @DynamicPropertySource
  static void oneContainer(DynamicPropertyRegistry registry) throws Exception {
    var outside = Files.createTempDirectory("outside");
    var web = Files.createDirectory(outside.resolve("web"));
    Files.writeString(outside.resolve("secret.html"), "SECRET");
    Files.writeString(web.resolve("index.html"), "<title>page</title>");
    Files.writeString(web.resolve("notes.txt"), "SECRET");
    Files.createDirectory(web.resolve("assets"));
    Files.writeString(web.resolve("assets/app.js"), "code");
    Files.copy(Path.of("../web/public/_headers"), web.resolve("_headers"));
    registry.add("app.web-root", web::toString);
    registry.add("app.ops.password", () -> PASSWORD);
  }

  @Test
  void servesTheWebAppWithTheSameHeadersAsTheEdge() throws Exception {
    for (var path : new String[] {"/", "/chat", "/connections/abc", "/rules"}) {
      var page = get(path, null);
      assertThat(page.statusCode()).as(path).isEqualTo(200);
      assertThat(page.body()).contains("<title>page</title>");
      assertThat(header(page, "Content-Security-Policy")).startsWith("default-src 'none'");
      assertThat(header(page, "Cache-Control")).isEqualTo("no-cache");
      assertThat(header(page, "Content-Type")).startsWith("text/html");
    }
    var script = get("/assets/app.js", null);
    assertThat(script.body()).isEqualTo("code");
    assertThat(header(script, "Cache-Control")).contains("immutable");
    assertThat(header(script, "Content-Type")).startsWith("text/javascript");
    assertThat(get("/assets/old.js", null).statusCode()).isEqualTo(404);
  }

  @Test
  void servesNothingElseFromTheDisk() throws Exception {
    for (var path :
        new String[] {
          "/../secret.html",
          "/%2e%2e/secret.html",
          "/assets/..%2f..%2fsecret.html",
          "/assets/%2e%2e/%2e%2e/secret.html",
          "/notes.txt",
          "/_headers",
          "//etc/passwd"
        }) {
      assertThat(get(path, null).body()).as(path).doesNotContain("SECRET", "root:", "Content-Sec");
    }
  }

  @Test
  void theServerStillAnswersItsOwnPaths() throws Exception {
    assertThat(get("/api/presence", null).body()).contains("shown");
    assertThat(header(get("/api/presence", null), "Cache-Control")).isEqualTo("no-store");
    assertThat(get("/api/nothing", null).statusCode()).isEqualTo(401);
  }

  @Test
  void moderatorsNeedThePassword() throws Exception {
    for (var path : new String[] {"/ops", "/ops/", "/ops/api/reports", "/ops/api/stats"}) {
      var refused = get(path, null);
      assertThat(refused.statusCode()).as(path).isEqualTo(401);
      assertThat(header(refused, "WWW-Authenticate")).startsWith("Basic");
      assertThat(get(path, "mod:wrong-password-wrong-password").statusCode()).isEqualTo(401);
      assertThat(get(path, ":" + PASSWORD).statusCode()).as("a name is needed").isEqualTo(401);
      assertThat(get(path, "asha:" + PASSWORD).statusCode()).as(path).isEqualTo(200);
    }
    assertThat(get("/ops/", "asha:" + PASSWORD).body()).contains("Open reports");
  }

  private HttpResponse<String> get(String path, String signIn) throws Exception {
    var request = HttpRequest.newBuilder(URI.create("http://localhost:" + port + path));
    if (signIn != null) {
      request.header(
          "Authorization", "Basic " + Base64.getEncoder().encodeToString(signIn.getBytes()));
    }
    return Stranger.HTTP.send(request.build(), HttpResponse.BodyHandlers.ofString());
  }

  private static String header(HttpResponse<?> response, String name) {
    return response.headers().firstValue(name).orElse("");
  }
}
