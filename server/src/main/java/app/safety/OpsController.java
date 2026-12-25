package app.safety;

import app.platform.ApiException;
import app.platform.Stats;
import app.safety.OpsSecurity.Moderator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.Resource;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** The moderator page and its data. Reachable only through {@link OpsSecurity}. */
@RestController
@RequestMapping("/ops")
class OpsController {
  private static final Map<String, MediaType> FILES =
      Map.of(
          "index.html", MediaType.TEXT_HTML,
          "ops.js", MediaType.valueOf("text/javascript"),
          "ops.css", MediaType.valueOf("text/css"));

  record DecisionRequest(Moderation.Decision decision) {}

  private final Moderation moderation;
  private final Stats stats;

  OpsController(Moderation moderation, Stats stats) {
    this.moderation = moderation;
    this.stats = stats;
  }

  @GetMapping({"", "/"})
  ResponseEntity<Resource> page() {
    return file("index.html");
  }

  @GetMapping("/{name:ops\\.(?:js|css)}")
  ResponseEntity<Resource> file(@PathVariable String name) {
    return ResponseEntity.ok()
        .contentType(FILES.get(name))
        .body(new ClassPathResource("ops/" + name));
  }

  /** Totals for the last 30 days. */
  @GetMapping("/api/stats")
  List<Stats.Day> stats() {
    return stats.since(stats.today().minusDays(29));
  }

  @GetMapping("/api/reports")
  List<Moderation.Summary> open(@AuthenticationPrincipal Moderator moderator) {
    return moderation.open(moderator.email());
  }

  @GetMapping("/api/reports/{id}")
  Moderation.Detail read(@AuthenticationPrincipal Moderator moderator, @PathVariable UUID id) {
    return moderation.read(moderator.email(), id);
  }

  @PostMapping("/api/reports/{id}/decision")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  void decide(
      @AuthenticationPrincipal Moderator moderator,
      @PathVariable UUID id,
      @RequestBody DecisionRequest request) {
    if (request.decision() == null) throw ApiException.invalid();
    moderation.decide(moderator.email(), id, request.decision());
  }
}
