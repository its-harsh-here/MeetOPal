package app;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

/** Starts the whole application against a real PostgreSQL 18. */
@Target(ElementType.TYPE)
@Retention(RetentionPolicy.RUNTIME)
@SpringBootTest(
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = {
      "app.scheduling=false",
      "DATABASE_URL=replaced-by-the-container",
      "app.allowed-origins=https://test.example",
      "management.server.port=0"
    })
@AutoConfigureMockMvc
@Import(DatabaseTest.Containers.class)
public @interface DatabaseTest {
  @TestConfiguration(proxyBeanMethods = false)
  class Containers {
    @Bean
    @org.springframework.context.annotation.Primary
    TestClock testClock() {
      return new TestClock();
    }

    @Bean
    @ServiceConnection
    PostgreSQLContainer postgres() {
      return new PostgreSQLContainer(
          DockerImageName.parse("public.ecr.aws/docker/library/postgres:18-alpine")
              .asCompatibleSubstituteFor("postgres"));
    }
  }
}
