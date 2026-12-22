package app.people;

import app.platform.ApiException;
import app.platform.AppProperties;
import app.platform.ClientIp;
import app.platform.Params;
import app.platform.RateLimiter;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseCookie;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/session")
class SessionController {
  record Session(Identity identity, String state) {}

  private final People people;
  private final AppProperties properties;
  private final RateLimiter limits;
  private final ClientIp clientIp;

  SessionController(
      People people, AppProperties properties, RateLimiter limits, ClientIp clientIp) {
    this.people = people;
    this.properties = properties;
    this.limits = limits;
    this.clientIp = clientIp;
  }

  /** Creates a session, or returns the existing one unchanged so that a retry is harmless. */
  @PostMapping
  ResponseEntity<Session> start(
      @AuthenticationPrincipal Me me, @RequestBody Identity identity, HttpServletRequest request) {
    if (me != null) return ResponseEntity.ok(current(me));
    limits.require(RateLimiter.Action.SESSION_CREATE_PER_IP, clientIp.of(request));
    var created = people.create(identity);
    var cookie =
        ResponseCookie.from(properties.cookieName(), created.token())
            .httpOnly(true)
            .secure(properties.secureCookie())
            .sameSite("Lax")
            .path("/")
            .maxAge(Params.SESSION_ABSOLUTE)
            .build();
    return ResponseEntity.status(HttpStatus.CREATED)
        .header("Set-Cookie", cookie.toString())
        .body(new Session(created.person().identity(), "idle"));
  }

  /** Answers 204 to a browser we do not know, which is a normal first visit and not an error. */
  @GetMapping
  ResponseEntity<Session> look(@AuthenticationPrincipal Me me) {
    return me == null ? ResponseEntity.noContent().build() : ResponseEntity.ok(current(me));
  }

  private Session current(@AuthenticationPrincipal Me me) {
    var person = people.find(me.id()).orElseThrow(SessionController::noSession);
    return new Session(person.identity(), people.stateOf(me.id()).name().toLowerCase());
  }

  @PutMapping("/identity")
  Session change(@AuthenticationPrincipal Me me, @RequestBody Identity identity) {
    people.changeIdentity(me.id(), identity);
    return current(me);
  }

  private static ApiException noSession() {
    return new ApiException(HttpStatus.UNAUTHORIZED, "no_session");
  }
}
