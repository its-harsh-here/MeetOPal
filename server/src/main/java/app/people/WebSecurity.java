package app.people;

import app.platform.ApiErrors;
import app.platform.AppProperties;
import app.platform.ClientIp;
import app.platform.RateLimiter;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.access.intercept.AuthorizationFilter;

@Configuration
class WebSecurity {
  @Bean
  @Order(10)
  SecurityFilterChain visitors(
      HttpSecurity http,
      People people,
      AppProperties properties,
      RateLimiter limits,
      ClientIp clientIp) {
    return http.csrf(csrf -> csrf.disable()) // RequestGuard checks Origin instead.
        .requestCache(cache -> cache.disable())
        .logout(logout -> logout.disable())
        .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
        .addFilterBefore(
            new SessionFilter(people, properties, limits, clientIp), AuthorizationFilter.class)
        .exceptionHandling(e ->
            e.authenticationEntryPoint((request, response, failure) ->
                    ApiErrors.write(response, HttpStatus.UNAUTHORIZED, "no_session"))
                .accessDeniedHandler((request, response, failure) ->
                    ApiErrors.write(response, HttpStatus.NOT_FOUND, "not_found")))
        .authorizeHttpRequests(requests ->
            requests
                .requestMatchers(HttpMethod.POST, "/api/session")
                .permitAll()
                .requestMatchers(HttpMethod.GET, "/api/presence", "/api/session")
                .permitAll()
                .requestMatchers("/actuator/**", "/error")
                .permitAll()
                .requestMatchers("/api/**", "/ws")
                .authenticated()
                .anyRequest()
                .denyAll())
        .build();
  }

  /** Switches off the generated default user. */
  @Bean
  AuthenticationManager noPasswordLogin() {
    return authentication -> {
      throw new org.springframework.security.authentication.BadCredentialsException("unsupported");
    };
  }
}
