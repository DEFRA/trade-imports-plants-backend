package uk.gov.defra.trade.imports.plants.notification;

import static org.assertj.core.api.Assertions.assertThat;
import static uk.gov.defra.trade.imports.plants.testsupport.CapturedLogs.loggedBy;
import static uk.gov.defra.trade.imports.plants.testsupport.CapturedLogs.loggedLinesOf;

import ch.qos.logback.classic.Level;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import uk.gov.defra.trade.imports.plants.configuration.NotificationTtlConfig;
import uk.gov.defra.trade.imports.plants.testsupport.CapturedLogs.LoggedLine;

class NotificationExpiryStampingLogTest {

    private static List<LoggedLine> linesLoggedBy(NotificationTtlConfig ttlConfig) {
        return loggedLinesOf(loggedBy(NotificationExpiryStampingLog.class,
            new NotificationExpiryStampingLog(ttlConfig)::logExpiryStamping));
    }

    @Test
    void logExpiryStamping_shouldGiveDaysAndEnvironment_whenStampingIsOn() {
        assertThat(linesLoggedBy(new NotificationTtlConfig(7, "dev")))
            .containsExactly(new LoggedLine(
                Level.INFO,
                "Notification expiry stamping is on",
                Map.of("tenant.message", "days 7, environment dev")));
    }

    @Test
    void logExpiryStamping_shouldNameProdAsTheReason_whenDaysAreSetInProd() {
        assertThat(linesLoggedBy(new NotificationTtlConfig(7, "prod")))
            .containsExactly(new LoggedLine(
                Level.INFO,
                "Notification expiry stamping is off, environment is prod",
                Map.of("tenant.message", "environment prod")));
    }

    @Test
    void logExpiryStamping_shouldNameMissingDaysAsTheReason_whenNoDaysAreSetOutsideProd() {
        assertThat(linesLoggedBy(new NotificationTtlConfig(null, "dev")))
            .containsExactly(new LoggedLine(
                Level.INFO,
                "Notification expiry stamping is off, no days set",
                Map.of("tenant.message", "environment dev")));
    }

    @Test
    void logExpiryStamping_shouldListenForTheApplicationBeingReady() throws NoSuchMethodException {
        EventListener listener = NotificationExpiryStampingLog.class
            .getMethod("logExpiryStamping")
            .getAnnotation(EventListener.class);

        assertThat(listener.value()).containsExactly(ApplicationReadyEvent.class);
    }
}
