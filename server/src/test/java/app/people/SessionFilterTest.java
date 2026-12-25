package app.people;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import app.platform.AppProperties;
import app.platform.ClientIp;
import app.platform.RateLimiter;
import jakarta.servlet.http.Cookie;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

class SessionFilterTest {
  @Test
  void aBusyDatabaseIsAnsweredWithTryAgain() throws Exception {
    var people = mock(People.class);
    var limits = mock(RateLimiter.class);
    when(limits.allow(any(), any())).thenReturn(true);
    when(people.authenticate(any())).thenThrow(new DataAccessResourceFailureException("busy"));
    var properties = new AppProperties(List.of(), true, false, false, null, null);
    var request = new MockHttpServletRequest("GET", "/api/session");
    request.setCookies(new Cookie("__Host-sid", "x".repeat(43)));
    var response = new MockHttpServletResponse();
    var chain = new MockFilterChain();
    new SessionFilter(people, properties, limits, mock(ClientIp.class))
        .doFilter(request, response, chain);
    assertThat(response.getStatus()).isEqualTo(503);
    assertThat(response.getContentAsString()).contains("try_again");
    assertThat(chain.getRequest()).as("goes no further").isNull();
  }
}
