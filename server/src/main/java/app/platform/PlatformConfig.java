package app.platform;

import java.time.Clock;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

@Configuration
@EnableConfigurationProperties(AppProperties.class)
class PlatformConfig {
  /** Milliseconds, so that a stored timestamp equals the one held in memory. */
  @Bean
  Clock clock() {
    return Clock.tickMillis(java.time.ZoneOffset.UTC);
  }

  @Configuration
  @EnableScheduling
  @ConditionalOnProperty(name = "app.scheduling", matchIfMissing = true)
  static class Scheduling {}
}
