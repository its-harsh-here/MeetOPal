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
 * @param webRoot folder of the built web app, only where this server also serves the pages
 * @param ops the moderator page, or absent to switch it off
 */
@ConfigurationProperties("app")
public record AppProperties(
    List<String> allowedOrigins,
    @DefaultValue("true") boolean secureCookie,
    @DefaultValue("false") boolean trustEdgeHeaders,
    @DefaultValue("false") boolean matchingPaused,
    String webRoot,
    Ops ops) {

  /**
   * @param hostname the only host name that serves the moderator page
   * @param issuer the sign-in service's address, such as {@code https://team.cloudflareaccess.com}
   * @param audience the tag that marks tokens issued for this page
   * @param password a shared password, for a trial without a sign-in service
   */
  public record Ops(String hostname, String issuer, String audience, String password) {
    public boolean serves(String host) {
      return hostname != null && !hostname.isBlank() && hostname.equalsIgnoreCase(host);
    }
  }

  public boolean isOpsHost(String host) {
    return ops != null && ops.serves(host);
  }

  public String cookieName() {
    return secureCookie ? "__Host-sid" : "sid";
  }
}
