package app;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.URI;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.test.web.server.LocalManagementPort;

/** Sends marker text down every path, then looks for it where it must not be. */
@ExtendWith(OutputCaptureExtension.class)
class PrivacyTest extends Scenario {
  @LocalManagementPort int managementPort;

  @Test
  void whatPeopleWriteStaysOutOfLogsAndMetrics(CapturedOutput output) throws Exception {
    var chat = match(a, b);
    a.tab.say(chat, "MARKER-STRANGER");
    b.tab.await("chat.message");
    a.tab.send("chat.send", "{\"chatId\":\"MARKER-BROKEN\"}");
    a.tab.socket.sendText("{MARKER-NOT-JSON", true).join();
    a.tab.await("error");
    a.tab.await("error");
    a.tab.end(chat, false);
    b.tab.await("chat.ended");
    for (var person : List.of(a, b)) {
      post(person, "/api/requests", "{\"encounterId\":\"%s\"}".formatted(chat));
    }
    var connection = a.get("/api/connections").get(0).path("id").asString();
    var path = "/api/connections/" + connection + "/messages";
    var message = "{\"clientMessageId\":\"%s\",\"text\":\"MARKER-CONNECTED\"}";
    assertThat(post(a, path, message.formatted(UUID.randomUUID()))).isEqualTo(200);
    post(a, path, "{\"clientMessageId\":\"MARKER-BAD-ID\",\"text\":\"MARKER-CONNECTED\"}");
    post(a, "/api/nothing?q=MARKER-QUERY", "{\"x\":\"MARKER-BODY\"}");
    post(
        a,
        "/api/reports",
        """
        {"requestId":"%s","target":{"kind":"CONNECTION","id":"%s"},"category":"SPAM",
         "note":"MARKER-NOTE","block":true}\
        """
            .formatted(UUID.randomUUID(), connection));

    // A real failure inside the database, whose own message would quote the stored values.
    db.sql("alter table recent add constraint broken check (own_name <> 'Cosmic Frog')").update();
    try {
      var other = match(a, c);
      a.tab.say(other, "MARKER-FAILING");
      c.tab.await("chat.message");
      a.tab.end(other, false);
      a.tab.await("error");
    } finally {
      db.sql("alter table recent drop constraint broken").update();
    }
    assertThat(output.getAll()).as("the failure itself was logged").contains("event failed");

    var metrics =
        Stranger.HTTP
            .send(
                HttpRequest.newBuilder(
                        URI.create("http://localhost:" + managementPort + "/actuator/prometheus"))
                    .build(),
                HttpResponse.BodyHandlers.ofString())
            .body();
    assertThat(metrics).contains("chats_started", "sockets_live", "reports_received");
    for (var secret :
        List.of(
            "MARKER", a.cookie.split("=", 2)[1], "Cosmic Frog", "127.0.0.1", idOf(a).toString())) {
      assertThat(metrics).doesNotContain(secret);
      if (!secret.equals("127.0.0.1")) assertThat(output.getAll()).doesNotContain(secret);
    }
  }

  @Test
  void onlyAReportWritesStrangerTextToTheDatabase() throws Exception {
    var chat = match(a, b);
    b.tab.say(chat, "MARKER-REPORTED");
    a.tab.await("chat.message");
    assertThat(tablesContaining("MARKER-REPORTED")).isEmpty();
    report(a, "CHAT", chat, UUID.randomUUID(), true);
    assertThat(tablesContaining("MARKER-REPORTED")).containsExactly("report_evidence");
  }

  private List<String> tablesContaining(String marker) {
    return db
        .sql("select tablename from pg_tables where schemaname = 'public' order by tablename")
        .query(String.class)
        .list()
        .stream()
        .filter(table ->
            db.sql("select count(*) from " + table + " t where t::text like ?")
                    .param("%" + marker + "%")
                    .query(Integer.class)
                    .single()
                > 0)
        .toList();
  }
}
