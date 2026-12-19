package uk.gov.defra.trade.imports.plants.logging;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.entry;
import static uk.gov.defra.trade.imports.plants.testsupport.CapturedLogs.keyValues;
import static uk.gov.defra.trade.imports.plants.testsupport.CapturedLogs.loggedBy;

import java.util.Map;
import java.util.function.UnaryOperator;

import lombok.extern.slf4j.Slf4j;
import org.junit.jupiter.api.Test;
import org.slf4j.spi.LoggingEventBuilder;

@Slf4j
class LogFieldsTest {

    @Test
  void withReference_shouldAddNoKey_whenTheReferenceNumberIsNull() {
    assertThat(keyValuesOfALine(line -> LogFields.withReference(line, null))).isEmpty();
  }

  @Test
  void withReference_shouldAddTheReferenceNumberAsEventReference() {
    assertThat(keyValuesOfALine(line -> LogFields.withReference(line, "GBN-AG-26-ABC123")))
        .containsExactly(entry("event.reference", "GBN-AG-26-ABC123"));
  }

  @Test
  void withTenantMessage_shouldAddNoKey_whenTheTextIsNull() {
    assertThat(keyValuesOfALine(line -> LogFields.withTenantMessage(line, null))).isEmpty();
  }

  @Test
  void withTenantMessage_shouldAddTheTextAsTenantMessage() {
    assertThat(keyValuesOfALine(line -> LogFields.withTenantMessage(line, "attempt 1")))
        .containsExactly(entry("tenant.message", "attempt 1"));
  }

  @Test
  void withReason_shouldAddNoKey_whenTheReasonIsNull() {
    assertThat(keyValuesOfALine(line -> LogFields.withReason(line, null))).isEmpty();
  }

  @Test
  void withReason_shouldAddTheReasonAsEventReason() {
    assertThat(keyValuesOfALine(line -> LogFields.withReason(line, "notification-not-found")))
        .containsExactly(entry("event.reason", "notification-not-found"));
  }

  private static Map<String, Object> keyValuesOfALine(UnaryOperator<LoggingEventBuilder> fields) {
    return keyValues(
        loggedBy(LogFieldsTest.class, () -> fields.apply(log.atInfo()).log("A line")).getFirst());
  }
}
