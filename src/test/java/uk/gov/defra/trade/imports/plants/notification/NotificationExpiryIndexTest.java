package uk.gov.defra.trade.imports.plants.notification;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.spi.ILoggingEvent;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.index.IndexOperations;
import uk.gov.defra.trade.imports.plants.configuration.NotificationTtlConfig;
import uk.gov.defra.trade.imports.plants.testsupport.CapturedLogs;
import uk.gov.defra.trade.imports.plants.testsupport.CapturedLogs.LoggedLine;

class NotificationExpiryIndexTest {

  private final ApplicationContextRunner contextRunner =
      new ApplicationContextRunner()
          .withUserConfiguration(TtlProperties.class, NotificationExpiryIndex.class)
          .withBean(MongoTemplate.class, () -> mock(MongoTemplate.class));

  @Configuration
  @EnableConfigurationProperties(NotificationTtlConfig.class)
  static class TtlProperties {}

  @Test
  void bean_isAbsentWhenExpiryIsNotConfigured() {
    contextRunner.run(
        context -> assertThat(context).doesNotHaveBean(NotificationExpiryIndex.class));
  }

  @Test
  void bean_isAbsentWhenExpiryIsDisabled() {
    contextRunner
        .withPropertyValues("notification.ttl.expiry.enabled=false")
        .run(context -> assertThat(context).doesNotHaveBean(NotificationExpiryIndex.class));
  }

  @Test
  void bean_existsWhenExpiryIsEnabled() {
    contextRunner
        .withPropertyValues("notification.ttl.expiry.enabled=true")
        .run(context -> assertThat(context).hasSingleBean(NotificationExpiryIndex.class));
  }

  @Test
  void ensureTtlIndexes_shouldTouchNoIndex_whenExpiryIsEnabledInProd() {
    contextRunner
        .withPropertyValues(
            "notification.ttl.expiry.enabled=true", "notification.ttl.environment=prod")
        .run(context -> {
          MongoTemplate mongoTemplate = context.getBean(MongoTemplate.class);
          clearInvocations(mongoTemplate);

          context.getBean(NotificationExpiryIndex.class).ensureTtlIndexes();

          verifyNoInteractions(mongoTemplate);
        });
  }

  @Test
  void ensureTtlIndexes_shouldLogEachIndexItCreates_whenExpiryIsEnabledOutsideProd() {
    contextRunner
        .withPropertyValues(
            "notification.ttl.expiry.enabled=true", "notification.ttl.environment=dev")
        .run(context -> {
          MongoTemplate mongoTemplate = context.getBean(MongoTemplate.class);
          IndexOperations indexOperations = mock(IndexOperations.class);
          when(mongoTemplate.indexOps(NotificationAggregate.class)).thenReturn(indexOperations);

          List<ILoggingEvent> events =
              CapturedLogs.loggedBy(
                  NotificationExpiryIndex.class,
                  () -> context.getBean(NotificationExpiryIndex.class).ensureTtlIndexes());

          assertThat(CapturedLogs.loggedLinesOf(events))
              .containsExactly(
                  new LoggedLine(
                      Level.INFO,
                      "Expiry TTL index is in place",
                      Map.of("tenant.message", "indexName notification_expire_at_ttl")));
        });
  }
}
