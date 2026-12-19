package uk.gov.defra.trade.imports.plants.configuration;

import io.micrometer.core.aop.CountedAspect;
import io.micrometer.core.aop.TimedAspect;
import io.micrometer.core.instrument.Clock;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.util.NamedThreadFactory;
import java.time.Duration;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import software.amazon.cloudwatchlogs.emf.config.EnvironmentConfigurationProvider;
import software.amazon.cloudwatchlogs.emf.environment.Environments;
import software.amazon.cloudwatchlogs.emf.exception.InvalidNamespaceException;
import software.amazon.cloudwatchlogs.emf.logger.MetricsLogger;
import software.amazon.cloudwatchlogs.emf.util.Validator;
import uk.gov.defra.trade.imports.plants.logging.LogFields;
import uk.gov.defra.trade.imports.plants.logging.NamedValuesText;
import uk.gov.defra.trade.imports.plants.metrics.EmfMeterRegistry;

@Slf4j
@Configuration
public class MetricsConfig {

  @Bean
  @ConditionalOnProperty(name = "aws.emf.enabled", havingValue = "true")
  EmfMeterRegistry emfMeterRegistry(
      @Value("${aws.emf.namespace}") String namespace,
      @Value("${aws.emf.step}") Duration step,
      @Value("${aws.emf.environment:}") String environment) {
    try {
      Validator.validateNamespace(namespace);
    } catch (InvalidNamespaceException e) {
      throw new IllegalStateException(
          "aws.emf.namespace is not a valid CloudWatch namespace: " + e.getMessage(), e);
    }
    overrideEmfEnvironment(environment);
    EmfMeterRegistry emfRegistry =
        new EmfMeterRegistry(namespace, step, Clock.SYSTEM, MetricsLogger::new);
    emfRegistry.start(new NamedThreadFactory("emf-meter-registry"));
    LogFields.withTenantMessage(
            log.atInfo(), NamedValuesText.of("namespace", namespace, "step", step))
        .log("Publishing metrics to CloudWatch");
    return emfRegistry;
  }

  @Bean
  ApplicationRunner emfPublishingOffLog(ObjectProvider<EmfMeterRegistry> emfMeterRegistry) {
    return args -> {
      if (emfMeterRegistry.getIfAvailable() == null) {
        log.info("Not publishing metrics to CloudWatch: aws.emf.enabled is not true");
      }
    };
  }

  @Bean
  TimedAspect timedAspect(MeterRegistry meterRegistry) {
    LogFields.withTenantMessage(
            log.atDebug(), NamedValuesText.of("meterRegistry", meterRegistry.getClass().getSimpleName()))
        .log("Creating TimedAspect");
    return new TimedAspect(meterRegistry);
  }

  @Bean
  CountedAspect countedAspect(MeterRegistry meterRegistry) {
    return new CountedAspect(meterRegistry);
  }

  private static void overrideEmfEnvironment(String environment) {
    if (environment.isBlank()) {
      return;
    }
    EnvironmentConfigurationProvider.getConfig()
        .setEnvironmentOverride(Environments.valueOf(environment));
    LogFields.withTenantMessage(log.atInfo(), NamedValuesText.of("environment", environment))
        .log("Writing metrics to the EMF environment");
  }
}
