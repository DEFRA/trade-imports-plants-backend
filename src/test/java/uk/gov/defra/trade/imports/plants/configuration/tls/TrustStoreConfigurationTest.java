package uk.gov.defra.trade.imports.plants.configuration.tls;

import static uk.gov.defra.trade.imports.plants.testsupport.CapturedLogs.assertOneLineWithFields;
import static uk.gov.defra.trade.imports.plants.testsupport.CapturedLogs.eventsWithMessage;
import static uk.gov.defra.trade.imports.plants.testsupport.CapturedLogs.loggedBy;
import static uk.gov.defra.trade.imports.plants.testsupport.TestCertificates.validCertificateLoader;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.spi.ILoggingEvent;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class TrustStoreConfigurationTest {

  private static final String INITIALISED = "Custom SSL context initialized";

  @Test
  void customSslContext_shouldLogZeroCustomCertificates_whenNoCertProvided() {
    TrustStoreConfiguration config = new TrustStoreConfiguration(new CertificateLoader(null));

    List<ILoggingEvent> events =
        loggedBy(TrustStoreConfiguration.class, config::customSslContext);

    assertOneLineWithFields(
        eventsWithMessage(events, INITIALISED),
        Level.INFO,
        INITIALISED,
        Map.of("tenant.message", "customCertificates 0"));
  }

  @Test
  void customSslContext_shouldLogOneCustomCertificate_whenCertIsProvided() {
    TrustStoreConfiguration config = new TrustStoreConfiguration(validCertificateLoader());

    List<ILoggingEvent> events =
        loggedBy(TrustStoreConfiguration.class, config::customSslContext);

    assertOneLineWithFields(
        eventsWithMessage(events, INITIALISED),
        Level.INFO,
        INITIALISED,
        Map.of("tenant.message", "customCertificates 1"));
  }
}
