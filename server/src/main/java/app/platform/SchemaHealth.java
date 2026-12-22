package app.platform;

import javax.sql.DataSource;
import org.flywaydb.core.Flyway;
import org.springframework.boot.health.contributor.Health;
import org.springframework.boot.health.contributor.HealthIndicator;
import org.springframework.stereotype.Component;

/** Keeps an instance out of service while the database is behind the code. */
@Component("schema")
class SchemaHealth implements HealthIndicator {
  private final DataSource dataSource;
  private volatile boolean current;

  SchemaHealth(DataSource dataSource) {
    this.dataSource = dataSource;
  }

  @Override
  public Health health() {
    if (!current) {
      current = Flyway.configure().dataSource(dataSource).load().info().pending().length == 0;
    }
    return current ? Health.up().build() : Health.down().build();
  }
}
