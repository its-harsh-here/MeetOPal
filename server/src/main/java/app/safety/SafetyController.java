package app.safety;

import app.people.Me;
import app.platform.ApiException;
import app.platform.MessageText;
import app.platform.RateLimiter;
import app.platform.RateLimiter.Action;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
class SafetyController {
  static final int MAX_NOTE = 500;

  record BlockRequest(Target target) {}

  /**
   * @param requestId chosen by the page, so that a retry is not a second report
   */
  record ReportRequest(
      UUID requestId, Target target, Reports.Category category, String note, boolean block) {}

  private final Targets targets;
  private final Blocking blocking;
  private final Reports reports;
  private final RateLimiter limits;

  SafetyController(Targets targets, Blocking blocking, Reports reports, RateLimiter limits) {
    this.targets = targets;
    this.blocking = blocking;
    this.reports = reports;
    this.limits = limits;
  }

  @PostMapping("/api/blocks")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  void block(@AuthenticationPrincipal Me me, @RequestBody BlockRequest request) {
    blocking.block(me.id(), targets.resolve(me.id(), request.target()).partner());
  }

  @PostMapping("/api/reports")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  void report(@AuthenticationPrincipal Me me, @RequestBody ReportRequest request) {
    if (request.requestId() == null || request.category() == null) throw ApiException.invalid();
    var note = MessageText.clean(request.note()).orElse("");
    if (note.codePointCount(0, note.length()) > MAX_NOTE) throw ApiException.invalid();
    // Read what was said before blocking ends the chat.
    var encounter = targets.resolve(me.id(), request.target());
    boolean allowed = limits.allow(Action.REPORT, me.id());
    if (allowed) {
      reports.submit(
          me.id(), request.requestId(), request.target(), encounter, request.category(), note);
    }
    if (request.block()) blocking.block(me.id(), encounter.partner());
    if (!allowed) throw new ApiException(HttpStatus.TOO_MANY_REQUESTS, "report_limit");
  }
}
