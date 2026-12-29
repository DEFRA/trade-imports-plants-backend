package uk.gov.defra.trade.imports.plants.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.awaitility.Awaitility.await;

import java.io.IOException;
import java.net.Proxy;
import java.net.ProxySelector;
import java.net.URI;
import java.time.Duration;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.wait.strategy.Wait;
import org.testcontainers.images.builder.Transferable;
import uk.gov.defra.trade.imports.plants.testsupport.ContainerImages;

@DirtiesContext
class RestClientThroughCdpProxyIT extends IntegrationBase {

    private static final String TARGET_HOST = "cdp-path-target.invalid";
    private static final int HTTPS_PORT = 443;
    private static final int SQUID_PORT = 3128;

    @SuppressWarnings("resource")
    private static final GenericContainer<?> SQUID = new GenericContainer<>(
        ContainerImages.named("squid"))
        .withExposedPorts(SQUID_PORT)
        .withCopyToContainer(Transferable.of("""
            http_port 3128
            http_access allow all
            cache deny all
            access_log stdio:/var/log/squid/access.log
            read_timeout 2 seconds
            """), "/etc/squid/squid.conf")
        .waitingFor(Wait.forLogMessage(".*Accepting HTTP Socket connections.*", 1));

    static {
        SQUID.start();
    }

    @DynamicPropertySource
    static void registerCdpProxy(DynamicPropertyRegistry registry) {
        registry.add("HTTP_PROXY",
            () -> "http://%s:%d".formatted(SQUID.getHost(), SQUID.getMappedPort(SQUID_PORT)));
    }

    @Autowired
    private RestClient restClient;

    @Test
    void startup_withHttpProxySet_leavesTheJvmWideProxySettingsUnset() {
        assertThat(List.of("http.proxyHost", "http.proxyPort", "https.proxyHost", "https.proxyPort"))
            .isNotEmpty()
            .allSatisfy(property -> assertThat(System.getProperty(property)).as(property).isNull());
        assertThat(ProxySelector.getDefault().select(URI.create("https://" + TARGET_HOST)))
            .containsExactly(Proxy.NO_PROXY);
    }

    @Test
    void restClient_httpsCall_asksTheProxyToConnectToTheTargetHost() throws Exception {
        long connectsBefore = connectsToTarget();

        RestClient.ResponseSpec healthCall = restClient.get()
            .uri("https://" + TARGET_HOST + "/health")
            .retrieve();

        assertThatThrownBy(healthCall::toBodilessEntity)
            .isInstanceOf(RestClientException.class);

        await().atMost(Duration.ofSeconds(30)).untilAsserted(() ->
            assertThat(connectsToTarget()).isGreaterThan(connectsBefore));
    }

    private static long connectsToTarget() throws IOException, InterruptedException {
        return SQUID.execInContainer("cat", "/var/log/squid/access.log").getStdout().lines()
            .filter(line -> line.contains("CONNECT " + TARGET_HOST + ":" + HTTPS_PORT))
            .count();
    }
}
