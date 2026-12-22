package app.platform;

import jakarta.servlet.http.HttpServletRequest;
import java.net.Inet6Address;
import java.net.InetAddress;
import java.util.HexFormat;
import org.springframework.stereotype.Component;

/** The network a request came from. Used only as an in-memory rate-limit key; never logged. */
@Component
public class ClientIp {
  private final AppProperties properties;

  ClientIp(AppProperties properties) {
    this.properties = properties;
  }

  public String of(HttpServletRequest request) {
    var edge = properties.trustEdgeHeaders() ? request.getHeader("CF-Connecting-IP") : null;
    return network(edge != null ? edge : request.getRemoteAddr());
  }

  /** IPv6 customers control a whole /64, so that is what counts as one address. */
  static String network(String address) {
    try {
      if (InetAddress.ofLiteral(address) instanceof Inet6Address v6) {
        return HexFormat.of().formatHex(v6.getAddress(), 0, 8);
      }
    } catch (IllegalArgumentException e) {
      return "unknown";
    }
    return address;
  }
}
