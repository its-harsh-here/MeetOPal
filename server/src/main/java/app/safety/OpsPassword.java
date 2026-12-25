package app.safety;

import app.platform.ApiErrors;
import app.platform.AppProperties;
import app.safety.OpsSecurity.Moderator;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Base64;
import java.util.List;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.access.intercept.AuthorizationFilter;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * The moderator page for a trial, where there is no sign-in service: one long shared password. The
 * name typed beside it goes into the audit record as typed, so it is only as honest as the person
 * typing it. Production uses {@link OpsSecurity} instead.
 */
@Configuration
@ConditionalOnExpression("!'${app.ops.password:}'.isBlank()")
class OpsPassword {
  static final int MIN_LENGTH = 24;
  private static final int MAX_NAME = 40;

  @Bean
  @Order(2)
  SecurityFilterChain trialModerators(HttpSecurity http, AppProperties properties) {
    var password = properties.ops().password();
    if (password.length() < MIN_LENGTH) {
      throw new IllegalStateException(
          "the moderator password needs at least " + MIN_LENGTH + " characters");
    }
    return http.securityMatcher("/ops", "/ops/**")
        .csrf(csrf -> csrf.disable()) // RequestGuard checks Origin instead.
        .requestCache(cache -> cache.disable())
        .logout(logout -> logout.disable())
        .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
        .headers(headers -> headers.contentSecurityPolicy(p -> p.policyDirectives(OpsSecurity.CSP)))
        .addFilterBefore(new PasswordFilter(password), AuthorizationFilter.class)
        .exceptionHandling(e ->
            e.authenticationEntryPoint((request, response, failure) -> {
              response.setHeader("WWW-Authenticate", "Basic realm=\"moderators\"");
              ApiErrors.write(response, HttpStatus.UNAUTHORIZED, "moderators_only");
            }))
        .authorizeHttpRequests(requests -> requests.anyRequest().authenticated())
        .build();
  }

  private static class PasswordFilter extends OncePerRequestFilter {
    private final byte[] password;

    PasswordFilter(String password) {
      this.password = password.getBytes(StandardCharsets.UTF_8);
    }

    @Override
    protected void doFilterInternal(
        HttpServletRequest request, HttpServletResponse response, FilterChain chain)
        throws ServletException, IOException {
      var header = request.getHeader("Authorization");
      if (header != null && header.regionMatches(true, 0, "Basic ", 0, 6)) signIn(header);
      chain.doFilter(request, response);
    }

    private void signIn(String header) {
      String text;
      try {
        text =
            new String(
                Base64.getDecoder().decode(header.substring(6).strip()), StandardCharsets.UTF_8);
      } catch (IllegalArgumentException e) {
        return;
      }
      int colon = text.indexOf(':');
      if (colon < 0) return;
      var name = text.substring(0, colon).strip();
      var given = text.substring(colon + 1).getBytes(StandardCharsets.UTF_8);
      if (name.isEmpty() || name.length() > MAX_NAME) return;
      if (!MessageDigest.isEqual(password, given)) return;
      SecurityContextHolder.getContext()
          .setAuthentication(
              UsernamePasswordAuthenticationToken.authenticated(
                  new Moderator(name), null, List.of()));
    }
  }
}
