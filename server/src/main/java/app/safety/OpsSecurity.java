package app.safety;

import app.platform.ApiErrors;
import app.platform.AppProperties;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.List;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtClaimValidator;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtException;
import org.springframework.security.oauth2.jwt.JwtValidators;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.access.intercept.AuthorizationFilter;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Guards the moderator host name. The sign-in service in front of it already turned strangers away;
 * checking its signed token here means a mistake in that service's settings is not enough to get
 * in.
 */
@Configuration
@ConditionalOnExpression("!'${app.ops.hostname:}'.isBlank()")
class OpsSecurity {
  static final String CSP = "default-src 'self'; frame-ancestors 'none'; base-uri 'none'";

  /**
   * @param email the sign-in address, or the typed name in a trial
   */
  record Moderator(String email) {}

  @Bean
  JwtDecoder opsTokens(AppProperties properties) {
    var ops = properties.ops();
    var decoder = NimbusJwtDecoder.withJwkSetUri(ops.issuer() + "/cdn-cgi/access/certs").build();
    decoder.setJwtValidator(
        new DelegatingOAuth2TokenValidator<>(
            JwtValidators.createDefaultWithIssuer(ops.issuer()),
            new JwtClaimValidator<List<String>>(
                "aud", audience -> audience != null && audience.contains(ops.audience())),
            new JwtClaimValidator<String>("email", email -> email != null && !email.isBlank())));
    return decoder;
  }

  @Bean
  @Order(1)
  SecurityFilterChain moderators(
      HttpSecurity http, AppProperties properties, ObjectProvider<JwtDecoder> tokens) {
    return http.securityMatcher(request -> properties.isOpsHost(request.getServerName()))
        .csrf(csrf -> csrf.disable()) // RequestGuard checks Origin instead.
        .requestCache(cache -> cache.disable())
        .logout(logout -> logout.disable())
        .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
        .headers(headers -> headers.contentSecurityPolicy(policy -> policy.policyDirectives(CSP)))
        .addFilterBefore(new TokenFilter(tokens.getObject()), AuthorizationFilter.class)
        .exceptionHandling(e ->
            e.authenticationEntryPoint((request, response, failure) ->
                ApiErrors.write(response, HttpStatus.FORBIDDEN, "moderators_only")))
        .authorizeHttpRequests(
            requests -> requests.requestMatchers("/ops/**").authenticated().anyRequest().denyAll())
        .build();
  }

  private static class TokenFilter extends OncePerRequestFilter {
    private final JwtDecoder tokens;

    TokenFilter(JwtDecoder tokens) {
      this.tokens = tokens;
    }

    @Override
    protected void doFilterInternal(
        HttpServletRequest request, HttpServletResponse response, FilterChain chain)
        throws ServletException, IOException {
      var token = request.getHeader("Cf-Access-Jwt-Assertion");
      if (token != null) {
        try {
          Jwt jwt = tokens.decode(token);
          SecurityContextHolder.getContext()
              .setAuthentication(
                  UsernamePasswordAuthenticationToken.authenticated(
                      new Moderator(jwt.getClaimAsString("email")), null, List.of()));
        } catch (JwtException e) {
          // Stays signed out, and is refused below.
        }
      }
      chain.doFilter(request, response);
    }
  }
}
