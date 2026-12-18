package uk.gov.defra.trade.imports.plants.configuration.tls;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static uk.gov.defra.trade.imports.plants.testsupport.CapturedLogs.assertOneLineWithFields;
import static uk.gov.defra.trade.imports.plants.testsupport.CapturedLogs.assertOneLineWithFieldsAndCause;
import static uk.gov.defra.trade.imports.plants.testsupport.CapturedLogs.loggedBy;
import static uk.gov.defra.trade.imports.plants.testsupport.TestCertificates.validCertificateLoader;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.spi.ILoggingEvent;
import java.security.cert.CertificateException;
import java.security.cert.X509Certificate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

class CertificateLoaderTest {

    private CertificateLoader certificateLoader;

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = "invalid")
    void loadCustomCertificate_shouldReturnNull_whenTheCertificateIsUnsetOrCannotBeParsed(
        String certificate) {
        certificateLoader = new CertificateLoader(certificate);
        assertThat(certificateLoader.loadCustomCertificate()).isNull();
    }

    @Test
    void loadCustomCertificate_shouldReturnTheCertificate_whenItIsValid() {
        certificateLoader = validCertificateLoader();
        assertThat(certificateLoader.loadCustomCertificate()).isNotNull();
    }

    @Test
    void loadCustomCertificate_shouldLogTheSubjectUnderAFixedMessage() {
        certificateLoader = validCertificateLoader();
        List<X509Certificate> loaded = new ArrayList<>();

        List<ILoggingEvent> events = loggedBy(CertificateLoader.class,
            () -> loaded.add(certificateLoader.loadCustomCertificate()));

        assertOneLineWithFields(
            events,
            Level.INFO,
            "Successfully loaded certificate",
            Map.of(
                "tenant.message",
                "subject " + loaded.getFirst().getSubjectX500Principal().getName()));
    }

    @Test
    void loadCustomCertificate_shouldLogAFixedMessage_whenTheCertificateCannotBeParsed() {
        certificateLoader = new CertificateLoader("invalid");

        List<ILoggingEvent> events =
            loggedBy(CertificateLoader.class, certificateLoader::loadCustomCertificate);

        assertOneLineWithFieldsAndCause(
            events,
            Level.ERROR,
            "Failed to parse the custom certificate; continuing without it",
            Map.of(),
            CertificateException.class,
            "Could not parse certificate: java.io.IOException: Empty input");
    }

    @Test
    void loadCustomCertificate_shouldLogAFixedMessage_whenNoCertificateIsSet() {
        certificateLoader = new CertificateLoader("");

        List<ILoggingEvent> events =
            loggedBy(CertificateLoader.class, certificateLoader::loadCustomCertificate);

        assertOneLineWithFields(events, Level.INFO, "No custom certificates to load", Map.of());
    }

    @Test
    void loadCustomCertificate_shouldThrow_whenTheValueIsNotBase64() {
        certificateLoader = new CertificateLoader("not base64!");

        assertThatThrownBy(certificateLoader::loadCustomCertificate)
            .isInstanceOf(IllegalArgumentException.class);
    }
}
