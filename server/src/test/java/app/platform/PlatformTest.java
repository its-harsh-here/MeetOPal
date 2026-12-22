package app.platform;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class PlatformTest {
  @Test
  void oneIpv6CustomerIsOneNetwork() {
    assertThat(ClientIp.network("2001:db8:1:2:aaaa::1"))
        .isEqualTo(ClientIp.network("2001:db8:1:2:bbbb::9"))
        .isNotEqualTo(ClientIp.network("2001:db8:1:3::1"));
    assertThat(ClientIp.network("203.0.113.7")).isEqualTo("203.0.113.7");
    assertThat(ClientIp.network("not an address")).isEqualTo("unknown");
  }

  @Test
  void loggedFailuresNeverQuoteTheMessage() {
    var failure = new IllegalStateException("secret-1", new RuntimeException("secret-2"));
    assertThat(SafeLog.describe(failure))
        .contains("IllegalStateException", "RuntimeException", "PlatformTest")
        .doesNotContain("secret");
  }
}
