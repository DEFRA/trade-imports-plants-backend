package uk.gov.defra.trade.imports.plants.filter;

import static org.assertj.core.api.Assertions.assertThat;
import static uk.gov.defra.trade.imports.plants.testsupport.CapturedLogs.assertOneLine;
import static uk.gov.defra.trade.imports.plants.testsupport.CapturedLogs.keyValues;
import static uk.gov.defra.trade.imports.plants.testsupport.CapturedLogs.loggedBy;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.spi.ILoggingEvent;
import uk.gov.defra.trade.imports.plants.testsupport.CapturedLogs.ThrowingRunnable;

public final class AdminSecretFilterRefusal {

  private AdminSecretFilterRefusal() {}

  public static void assertOnlyRefusalLogged(
      Class<?> loggerOwner, ThrowingRunnable action, String eventReason) {
    ILoggingEvent event =
        assertOneLine(loggedBy(loggerOwner, action), Level.WARN, "Refused privileged request");
    assertThat(keyValues(event)).containsEntry("event.reason", eventReason).hasSize(1);
  }
}
