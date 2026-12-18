package uk.gov.defra.trade.imports.plants.configuration.tls;

import static org.assertj.core.api.Assertions.assertThat;
import static uk.gov.defra.trade.imports.plants.testsupport.CapturedLogs.keyValues;
import static uk.gov.defra.trade.imports.plants.testsupport.CapturedLogs.loggedBy;
import static uk.gov.defra.trade.imports.plants.testsupport.CapturedLogs.loggedLinesOf;
import static uk.gov.defra.trade.imports.plants.testsupport.TestCertificates.validCertificateLoader;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.spi.ILoggingEvent;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import uk.gov.defra.trade.imports.plants.testsupport.CapturedLogs.LoggedLine;

class TrustStoreConfigurationTest {

  @Test
  void customSslContext_shouldLogZeroCustomCertificates_whenNoCertProvided() {
    TrustStoreConfiguration config = new TrustStoreConfiguration(new CertificateLoader(null));

    List<ILoggingEvent> lines =
        loggedBy(TrustStoreConfiguration.class, config::customSslContext);

    ILoggingEvent initialised = lines.getLast();
    assertThat(initialised.getFormattedMessage()).isEqualTo("Custom SSL context initialized");
    assertThat(keyValues(initialised)).isEqualTo(Map.of("tenant.message", "customCertificates 0"));
  }

  @Test
  void customSslContext_shouldLogCertificateAliasAndOneCustomCertificate_whenCertIsProvided() {
    TrustStoreConfiguration config = new TrustStoreConfiguration(validCertificateLoader());

    List<ILoggingEvent> lines =
        loggedBy(TrustStoreConfiguration.class, Level.DEBUG, config::customSslContext);

    assertThat(loggedLinesOf(lines)).containsSubsequence(
        new LoggedLine("Added certificate to custom trust store", null, "certificateAlias TRUSTSTORE_CDP_ROOT_CA"),
        new LoggedLine("Custom SSL context initialized", null, "customCertificates 1"));
  }
}
