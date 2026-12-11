package uk.gov.defra.trade.imports.plants.logging;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.filter.Filter;
import ch.qos.logback.core.spi.FilterReply;

import static uk.gov.defra.trade.imports.plants.logging.LogFields.URL_PATH;

public class HealthCheckLogFilter extends Filter<ILoggingEvent> {

    @Override
    public FilterReply decide(ILoggingEvent event) {
        if (event.getMDCPropertyMap() == null) {
            return FilterReply.NEUTRAL;
        }

        if (event.getLevel().isGreaterOrEqual(Level.WARN)) {
            return FilterReply.NEUTRAL;
        }

        String urlPath = event.getMDCPropertyMap().get(URL_PATH);
        if (urlPath != null && urlPath.contains("/health")) {
            return FilterReply.DENY;
        }

        return FilterReply.NEUTRAL;
    }
}
