package app.people;

import app.platform.ApiErrors;
import app.platform.AppProperties;
import app.platform.ClientIp;
import app.platform.RateLimiter;
import app.platform.RateLimiter.Action;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.List;
import org.springframework.dao.DataAccessException;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.web.util.WebUtils;

/** Turns the session cookie into the current {@link Me} and applies the general request limits. */
class SessionFilter extends OncePerRequestFilter {
  private final People people;
  private final AppProperties properties;
  private final RateLimiter limits;
  private final ClientIp clientIp;

  SessionFilter(People people, AppProperties properties, RateLimiter limits, ClientIp clientIp) {
    this.people = people;
    this.properties = properties;
    this.limits = limits;
    this.clientIp = clientIp;
  }

  @Override
  protected void doFilterInternal(
      HttpServletRequest request, HttpServletResponse response, FilterChain chain)
      throws ServletException, IOException {
    if (!limits.allow(Action.API_PER_IP, clientIp.of(request))) {
      ApiErrors.write(response, HttpStatus.TOO_MANY_REQUESTS, "slow_down");
      return;
    }
    var cookie = WebUtils.getCookie(request, properties.cookieName());
    Person person;
    try {
      person = cookie == null ? null : people.authenticate(cookie.getValue()).orElse(null);
    } catch (DataAccessException e) {
      // Too many people at once for the database. The page tries again by itself.
      ApiErrors.write(response, HttpStatus.SERVICE_UNAVAILABLE, "try_again");
      return;
    }
    if (person != null) {
      if (!limits.allow(Action.API, person.id())) {
        ApiErrors.write(response, HttpStatus.TOO_MANY_REQUESTS, "slow_down");
        return;
      }
      SecurityContextHolder.getContext()
          .setAuthentication(
              UsernamePasswordAuthenticationToken.authenticated(
                  new Me(person.id()), null, List.of()));
    }
    chain.doFilter(request, response);
  }
}
