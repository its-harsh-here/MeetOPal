package app.platform;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Stops cross-site requests and marks every response private. Replaces token-based CSRF protection:
 * a changing request needs our exact Origin and a JSON body, neither of which another site can send
 * with our cookie.
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
class RequestGuard extends OncePerRequestFilter {
  private static final int MAX_BODY = 32 * 1024;
  private final AppProperties properties;

  RequestGuard(AppProperties properties) {
    this.properties = properties;
  }

  @Override
  protected void doFilterInternal(
      HttpServletRequest request, HttpServletResponse response, FilterChain chain)
      throws ServletException, IOException {
    response.setHeader("Cache-Control", "no-store");
    var method = request.getMethod();
    if (method.equals("GET") || method.equals("HEAD")) {
      chain.doFilter(request, response);
      return;
    }
    var origin = request.getHeader("Origin");
    if (origin == null || !allowed(origin, request)) {
      ApiErrors.write(response, HttpStatus.FORBIDDEN, "bad_origin");
      return;
    }
    if (!method.equals("DELETE")) {
      if (!isJson(request.getContentType())) {
        ApiErrors.write(response, HttpStatus.UNSUPPORTED_MEDIA_TYPE, "json_only");
        return;
      }
      if (request.getContentLengthLong() < 0) {
        ApiErrors.write(response, HttpStatus.LENGTH_REQUIRED, "invalid_request");
        return;
      }
      if (request.getContentLengthLong() > MAX_BODY) {
        ApiErrors.write(response, HttpStatus.CONTENT_TOO_LARGE, "too_large");
        return;
      }
    }
    chain.doFilter(request, response);
  }

  private boolean allowed(String origin, HttpServletRequest request) {
    var host = request.getServerName();
    return properties.isOpsHost(host)
        ? origin.equals("https://" + host)
        : properties.allowedOrigins().contains(origin);
  }

  private static boolean isJson(String contentType) {
    try {
      return contentType != null
          && MediaType.APPLICATION_JSON.isCompatibleWith(MediaType.parseMediaType(contentType));
    } catch (IllegalArgumentException e) {
      return false;
    }
  }
}
