package uk.gov.defra.trade.imports.plants.testsupport;

import org.springframework.boot.health.contributor.AbstractHealthIndicator;
import org.springframework.boot.health.contributor.Health;
import org.springframework.boot.health.contributor.HealthIndicator;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;

@TestConfiguration(proxyBeanMethods = false)
public class FailingHealthCheckConfig {

  @Bean
  HealthIndicator failingHealthIndicator() {
    return new AbstractHealthIndicator() {
      @Override
      protected void doHealthCheck(Health.Builder builder) {
        throw new IllegalStateException("The health check failed on purpose");
      }
    };
  }
}
