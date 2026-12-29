package uk.gov.defra.trade.imports.plants.configuration;

import java.net.InetSocketAddress;
import java.net.ProxySelector;
import java.net.URI;
import java.net.http.HttpClient;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import uk.gov.defra.trade.imports.plants.logging.ExceptionWithoutInput;
import uk.gov.defra.trade.imports.plants.logging.LogFields;
import uk.gov.defra.trade.imports.plants.logging.NamedValuesText;

/**
 * The outbound proxy named by {@code HTTP_PROXY} ({@code http://host:port}), for each HTTP client
 * builder to set on itself. With no {@code HTTP_PROXY}, connections are direct. An
 * {@code HTTP_PROXY} that is not {@code http://host:port} fails startup.
 */
@Component
@Slf4j
public class ProxyConfig {

    private final InetSocketAddress proxyAddress;

    public ProxyConfig(@Value("${cdp.proxyUrl}") String proxyUrl) {
        if (proxyUrl == null || proxyUrl.isBlank()) {
            log.info("No HTTP_PROXY configured - using direct connections");
            proxyAddress = null;
            return;
        }
        proxyAddress = parse(proxyUrl);
        LogFields.withTenantMessage(
                log.atInfo(),
                NamedValuesText.of("host", proxyAddress.getHostString(), "port", proxyAddress.getPort()))
            .log("HTTP proxy configured");
    }

    /** The proxy for a JDK {@link HttpClient}. */
    public ProxySelector proxySelector() {
        return proxyAddress == null ? HttpClient.Builder.NO_PROXY : ProxySelector.of(proxyAddress);
    }

    private static InetSocketAddress parse(String proxyUrl) {
        URI proxyUri;
        try {
            proxyUri = URI.create(proxyUrl);
        } catch (IllegalArgumentException e) {
            throw unusable(proxyUrl, ExceptionWithoutInput.standingInFor(e));
        }
        if (proxyUri.getHost() == null || proxyUri.getPort() == -1) {
            throw unusable(proxyUrl, null);
        }
        try {
            return InetSocketAddress.createUnresolved(proxyUri.getHost(), proxyUri.getPort());
        } catch (IllegalArgumentException e) {
            throw unusable(proxyUrl, ExceptionWithoutInput.standingInFor(e));
        }
    }

    private static IllegalStateException unusable(String proxyUrl, Throwable cause) {
        return new IllegalStateException(
            "HTTP_PROXY cannot be used, expected http://host:port: " + redactCredentials(proxyUrl), cause);
    }

    static String redactCredentials(String proxyUrl) {
        return proxyUrl.replaceFirst("(?s)^([^/@]*//)?.*@", "$1***@");
    }
}
