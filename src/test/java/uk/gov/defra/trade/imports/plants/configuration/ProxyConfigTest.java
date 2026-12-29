package uk.gov.defra.trade.imports.plants.configuration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static uk.gov.defra.trade.imports.plants.testsupport.CapturedLogs.assertOneLine;
import static uk.gov.defra.trade.imports.plants.testsupport.CapturedLogs.assertOneLineWithFields;
import static uk.gov.defra.trade.imports.plants.testsupport.CapturedLogs.loggedBy;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.spi.ILoggingEvent;
import java.net.InetSocketAddress;
import java.net.Proxy;
import java.net.ProxySelector;
import java.net.URI;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import uk.gov.defra.trade.imports.plants.logging.ExceptionWithoutInput;

class ProxyConfigTest {

    private static final URI OUTBOUND_TARGET = URI.create("https://service.example");

    @ParameterizedTest
    @ValueSource(strings = {
        "http://proxy-user:s3cret-password@proxy example:3128",
        "proxy-user:s3cret-password@proxy.example:3128",
        "http://proxy-user:s3cret@password@proxy.example:3128",
        "http://proxy-user:s3cret-password@proxy.example",
        "http://proxy-user:s3cret-password@proxy.example:99999"
    })
    void proxyConfig_unusableUrl_failsStartupNamingTheRedactedUrlWithNoPartOfTheUserInfo(String proxyUrl) {
        assertThatThrownBy(() -> new ProxyConfig(proxyUrl))
            .isInstanceOf(IllegalStateException.class)
            .hasMessageStartingWith("HTTP_PROXY cannot be used, expected http://host:port: ")
            .hasMessageContaining("***@")
            .hasMessageNotContaining("proxy-user")
            .hasMessageNotContaining("s3cret")
            .hasMessageNotContaining("password");
    }

    @Test
    void proxyConfig_unparseableUrl_failsStartupWithTheParseFailureStandingInAsItsCause() {
        assertThatThrownBy(() -> new ProxyConfig("http://proxy example:3128"))
            .isInstanceOf(IllegalStateException.class)
            .hasMessage("HTTP_PROXY cannot be used, expected http://host:port: http://proxy example:3128")
            .cause()
            .isInstanceOf(ExceptionWithoutInput.class)
            .hasToString(IllegalArgumentException.class.getName()
                + ": Exception whose message can quote its input: " + IllegalArgumentException.class.getName());
    }

    @Test
    void proxyConfig_urlWithoutPort_failsStartupNamingTheUrl() {
        assertThatThrownBy(() -> new ProxyConfig("http://proxy.example"))
            .isInstanceOf(IllegalStateException.class)
            .hasMessage("HTTP_PROXY cannot be used, expected http://host:port: http://proxy.example")
            .hasNoCause();
    }

    @Test
    void proxyConfig_validUrl_routesJdkClientsThroughTheProxyAndLogsHostAndPort() {
        List<ILoggingEvent> events = loggedBy(ProxyConfig.class, () -> {
            ProxyConfig proxyConfig = new ProxyConfig("http://proxy.example:3128");

            assertThat(proxyConfig.proxySelector().select(OUTBOUND_TARGET))
                .containsExactly(new Proxy(Proxy.Type.HTTP, InetSocketAddress.createUnresolved("proxy.example", 3128)));
        });

        assertOneLineWithFields(
            events,
            Level.INFO,
            "HTTP proxy configured",
            Map.of("tenant.message", "host proxy.example, port 3128"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"", " "})
    void proxyConfig_noUrl_connectsDirectlyAndLogsThatItDoes(String proxyUrl) {
        List<ILoggingEvent> events = loggedBy(ProxyConfig.class, () -> {
            ProxyConfig proxyConfig = new ProxyConfig(proxyUrl);

            assertThat(proxyConfig.proxySelector().select(OUTBOUND_TARGET)).containsExactly(Proxy.NO_PROXY);
        });

        assertOneLine(events, Level.INFO, "No HTTP_PROXY configured - using direct connections");
    }

    @Test
    void proxyConfig_validUrl_leavesTheJvmWideProxySettingsAlone() {
        ProxySelector selectorBefore = ProxySelector.getDefault();

        new ProxyConfig("http://proxy.example:3128");

        assertThat(System.getProperty("http.proxyHost")).isNull();
        assertThat(System.getProperty("https.proxyHost")).isNull();
        assertThat(ProxySelector.getDefault()).isSameAs(selectorBefore);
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
