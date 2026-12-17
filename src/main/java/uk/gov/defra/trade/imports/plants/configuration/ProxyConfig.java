package uk.gov.defra.trade.imports.plants.configuration;

import jakarta.annotation.PostConstruct;
import lombok.extern.slf4j.Slf4j;
import org.slf4j.spi.LoggingEventBuilder;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Configuration;

import java.net.InetSocketAddress;
import java.net.ProxySelector;
import java.net.URI;
import java.net.URISyntaxException;
import uk.gov.defra.trade.imports.plants.logging.ExceptionWithoutInput;
import uk.gov.defra.trade.imports.plants.logging.LogFields;
import uk.gov.defra.trade.imports.plants.logging.NamedValuesText;

/**
 * Routes every outbound HTTP and HTTPS call through the proxy named by {@code cdp.proxyUrl}
 * ({@code HTTP_PROXY}, format {@code http://host:port}). With no proxy URL, calls connect
 * directly. A malformed proxy URL leaves calls direct and is logged with its credentials redacted.
 */
@Configuration
@Slf4j
public class ProxyConfig {

    @Value("${cdp.proxyUrl}")
    private String httpProxy;

    @PostConstruct
    public void configureProxy() {

        if (httpProxy == null || httpProxy.isEmpty()) {
            log.info("No HTTP_PROXY configured - using direct connections");
            return;
        }

        try {
            URI proxyUri = URI.create(httpProxy);
            String proxyHost = proxyUri.getHost();
            int proxyPort = proxyUri.getPort();

            if (proxyHost == null || proxyPort == -1) {
                LogFields.withTenantMessage(
                        log.atWarn(), NamedValuesText.of("proxy", redactCredentials(httpProxy)))
                    .log("Invalid HTTP_PROXY format, expected http://host:port");
                return;
            }

            System.setProperty("http.proxyHost", proxyHost);
            System.setProperty("http.proxyPort", String.valueOf(proxyPort));
            System.setProperty("https.proxyHost", proxyHost);
            System.setProperty("https.proxyPort", String.valueOf(proxyPort));

            ProxySelector.setDefault(ProxySelector.of(
                new InetSocketAddress(proxyHost, proxyPort)
            ));

            LogFields.withTenantMessage(
                    log.atInfo(), NamedValuesText.of("host", proxyHost, "port", proxyPort))
                .log("HTTP proxy configured");

        } catch (IllegalArgumentException e) {
            LogFields.withTenantMessage(
                    withParseReason(log.atError(), e),
                    NamedValuesText.of("proxy", redactCredentials(httpProxy)))
                .setCause(ExceptionWithoutInput.standingInFor(e))
                .log("Failed to parse HTTP_PROXY");
        }
    }

    private static LoggingEventBuilder withParseReason(
        LoggingEventBuilder line, IllegalArgumentException e) {
        String reason = parseReasonOf(e);
        return reason == null ? line : line.addKeyValue(LogFields.EVENT_REASON, reason);
    }

    private static String parseReasonOf(IllegalArgumentException e) {
        return e.getCause() instanceof URISyntaxException syntax ? syntax.getReason() : null;
    }

    static String redactCredentials(String proxyUrl) {
        return proxyUrl.replaceFirst("(?s)^([^/@]*//)?.*@", "$1***@");
    }
}
