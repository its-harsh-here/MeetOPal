package app.platform;

import static org.assertj.core.api.Assertions.assertThat;

import app.DatabaseTest;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.jdbc.autoconfigure.JdbcConnectionDetails;
import org.springframework.test.annotation.DirtiesContext;

@DatabaseTest
@DirtiesContext
class InstanceLeaseTest {
  @Autowired InstanceLease lease;
  @Autowired JdbcConnectionDetails database;

  @Test
  void aSecondInstanceWaitsUntilTheFirstStops() throws Exception {
    assertThat(lease.isHeld()).isTrue();
    var activated = new CountDownLatch(1);
    var second =
        new InstanceLease(database, () -> Stream.<InstanceLease.Listener>of(activated::countDown));
    second.start();
    try {
      assertThat(second.isHeld()).isFalse();
      assertThat(second.health().getStatus().getCode()).isEqualTo("DOWN");
      lease.stop();
      assertThat(activated.await(5, TimeUnit.SECONDS)).isTrue();
    } finally {
      second.stop();
    }
  }
}
