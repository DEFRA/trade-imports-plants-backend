package uk.gov.defra.trade.imports.plants.notification;

import java.util.Optional;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;
import uk.gov.defra.trade.imports.plants.configuration.NotificationTtlConfig;
import uk.gov.defra.trade.imports.plants.logging.LogFields;
import uk.gov.defra.trade.imports.plants.logging.NamedValuesText;

@Slf4j
@Component
public class NotificationExpiryStampingLog {

    private final NotificationTtlConfig ttlConfig;

    public NotificationExpiryStampingLog(NotificationTtlConfig ttlConfig) {
        this.ttlConfig = ttlConfig;
    }

    /**
     * Logs once the application is ready whether new notifications get an expiry stamped in this
     * environment and, when they do not, why.
     */
    @EventListener(ApplicationReadyEvent.class)
    public void logExpiryStamping() {
        String environmentLabel = "environment";
        String environment = ttlConfig.environment();
        var environmentOnly = NamedValuesText.of(environmentLabel, environment);
        Optional<Integer> daysToStamp = ttlConfig.daysToStamp();
        if (daysToStamp.isPresent()) {
            LogFields.withTenantMessage(
                    log.atInfo(),
                    NamedValuesText.of("days", daysToStamp.get(), environmentLabel, environment))
                .log("Notification expiry stamping is on");
        } else if (ttlConfig.isProd()) {
            LogFields.withTenantMessage(log.atInfo(), environmentOnly)
                .log("Notification expiry stamping is off, environment is prod");
        } else {
            LogFields.withTenantMessage(log.atInfo(), environmentOnly)
                .log("Notification expiry stamping is off, no days set");
        }
    }
}
