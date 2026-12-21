package uk.gov.defra.trade.imports.plants.configuration;

import static org.assertj.core.api.Assertions.assertThat;
import static uk.gov.defra.trade.imports.plants.testsupport.CapturedLogs.asWrittenByEcsEncoder;
import static uk.gov.defra.trade.imports.plants.testsupport.CapturedLogs.assertLogsStandInFor;
import static uk.gov.defra.trade.imports.plants.testsupport.CapturedLogs.assertOneLine;
import static uk.gov.defra.trade.imports.plants.testsupport.CapturedLogs.assertOneLineWithFields;
import static uk.gov.defra.trade.imports.plants.testsupport.CapturedLogs.keyValues;
import static uk.gov.defra.trade.imports.plants.testsupport.CapturedLogs.loggedBy;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.spi.ILoggingEvent;
import java.net.ProxySelector;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.test.util.ReflectionTestUtils;
import uk.gov.defra.trade.imports.plants.logging.LogFields;

class ProxyConfigTest {

    private final ProxyConfig proxyConfig = new ProxyConfig();

    @AfterEach
    void clearProxyProperties() {
        System.clearProperty("http.proxyHost");
        System.clearProperty("http.proxyPort");
        System.clearProperty("https.proxyHost");
        System.clearProperty("https.proxyPort");
    }

    @Test
    void configureProxy_unparseableUrl_setsNoProxyAndLogsOneErrorLineWithTheRedactedUrlAndTheParseReasonAndTheStandInAsItsCause() {
        ReflectionTestUtils.setField(proxyConfig, "httpProxy", "http://proxy-user:s3cret-password@proxy example:3128");

        List<ILoggingEvent> events = loggedBy(ProxyConfig.class, proxyConfig::configureProxy);

        assertThat(System.getProperty("http.proxyHost")).isNull();
        ILoggingEvent line = assertOneLine(events, Level.ERROR, "Failed to parse HTTP_PROXY");
        assertThat(keyValues(line))
            .isEqualTo(Map.of(
                LogFields.EVENT_REASON, "Illegal character in authority",
                LogFields.TENANT_MESSAGE, "proxy http://***@proxy example:3128"));
        assertLogsStandInFor(line, IllegalArgumentException.class);
    }

    @Test
    void configureProxy_portOutOfRange_logsOneErrorLineWithTheUrlAndNoEventReason() {
        ReflectionTestUtils.setField(proxyConfig, "httpProxy", "http://proxy.example:99999");

        List<ILoggingEvent> events = loggedBy(ProxyConfig.class, proxyConfig::configureProxy);

        ILoggingEvent line = assertOneLine(events, Level.ERROR, "Failed to parse HTTP_PROXY");
        assertThat(keyValues(line))
            .isEqualTo(Map.of(LogFields.TENANT_MESSAGE, "proxy http://proxy.example:99999"));
        assertLogsStandInFor(line, IllegalArgumentException.class);
    }

    @Test
    void configureProxy_urlWithoutPort_logsWarningAndLeavesConnectionsDirect() {
        ReflectionTestUtils.setField(proxyConfig, "httpProxy", "http://proxy.example");

        List<ILoggingEvent> events = loggedBy(ProxyConfig.class, proxyConfig::configureProxy);

        assertThat(System.getProperty("http.proxyHost")).isNull();
        assertOneLineWithFields(
            events,
            Level.WARN,
            "Invalid HTTP_PROXY format, expected http://host:port",
            Map.of("tenant.message", "proxy http://proxy.example"));
    }

    @Test
    void configureProxy_validUrl_setsHttpProxyHostAndHttpsProxyPortAndLogsHostAndPort() {
        ProxySelector originalSelector = ProxySelector.getDefault();
        ReflectionTestUtils.setField(proxyConfig, "httpProxy", "http://proxy.example:3128");

        try {
            List<ILoggingEvent> events = loggedBy(ProxyConfig.class, proxyConfig::configureProxy);

            assertThat(System.getProperty("http.proxyHost")).isEqualTo("proxy.example");
            assertThat(System.getProperty("https.proxyPort")).isEqualTo("3128");
            assertOneLineWithFields(
                events,
                Level.INFO,
                "HTTP proxy configured",
                Map.of("tenant.message", "host proxy.example, port 3128"));
        } finally {
            ProxySelector.setDefault(originalSelector);
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {
        "http://proxy-user:s3cret-password@proxy example:3128",
        "proxy-user:s3cret-password@proxy.example:3128",
        "http://proxy-user:s3cret@password@proxy.example:3128"
    })
    void configureProxy_unusableUrlWithCredentials_logsRedactedUrlWithNoPartOfTheUserInfoInTheLine(String proxyUrl) {
        ReflectionTestUtils.setField(proxyConfig, "httpProxy", proxyUrl);

        List<ILoggingEvent> events = loggedBy(ProxyConfig.class, proxyConfig::configureProxy);

        assertThat(System.getProperty("http.proxyHost")).isNull();
        assertThat(events).isNotEmpty().allSatisfy(event -> {
            assertThat(keyValues(event).get("tenant.message").toString())
                .contains("***@")
                .doesNotContain("proxy-user")
                .doesNotContain("password");
            assertThat(asWrittenByEcsEncoder(event).toString())
                .doesNotContain("proxy-user")
                .doesNotContain("password")
                .doesNotContain("s3cret");
        });
    }

    @Test
    void redactCredentials_replacesUserInfoAndKeepsSchemeHostAndPort() {
        assertThat(ProxyConfig.redactCredentials("http://user:secret@proxy.example:3128"))
            .isEqualTo("http://***@proxy.example:3128");
    }

    @Test
    void redactCredentials_leavesUrlWithoutCredentialsUnchanged() {
        assertThat(ProxyConfig.redactCredentials("http://proxy.example:3128"))
            .isEqualTo("http://proxy.example:3128");
    }
}
