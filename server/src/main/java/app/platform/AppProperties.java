package app.platform;

import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Settings that differ between environments.
 *
 * @param allowedOrigins exact origins that may change state or open a socket
 * @param secureCookie true everywhere except plain-HTTP local development
 * @param trustEdgeHeaders true only where the edge tunnel is the sole way in
 * @param matchingPaused the kill switch: no new matches while true
 */
@ConfigurationProperties("app")
public record AppProperties(
    List<String> allowedOrigins,
    @DefaultValue("true") boolean secureCookie,
    @DefaultValue("false") boolean trustEdgeHeaders,
    @DefaultValue("false") boolean matchingPaused) {

  public String cookieName() {
    return secureCookie ? "__Host-sid" : "sid";
  }
}
