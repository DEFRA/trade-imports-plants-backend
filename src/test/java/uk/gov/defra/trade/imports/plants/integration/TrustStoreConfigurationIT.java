package uk.gov.defra.trade.imports.plants.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static uk.gov.defra.trade.imports.plants.testsupport.TestCertificates.validCertificateLoader;

import java.security.cert.X509Certificate;
import javax.net.ssl.SSLContext;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import uk.gov.defra.trade.imports.plants.configuration.tls.CertificateLoader;

class TrustStoreConfigurationIT extends IntegrationBase {

    @Autowired
    private SSLContext customSslContext;

    @Test
    void customSslContext_shouldBeConfigured() {
        assertThat(customSslContext).isNotNull();
        assertThat(customSslContext.getProtocol()).isEqualTo("TLS");
    }

    @Test
    void certificateLoader_shouldReturnNullWhenNoCertificate() {
        CertificateLoader loader = new CertificateLoader(null);
        X509Certificate cert = loader.loadCustomCertificate();

        assertThat(cert)
            .as("Should return null when no certificate found")
            .isNull();
    }

    @Test
    void certificateLoader_shouldLoadValidCertificateWhenProvided() {
        CertificateLoader loader = validCertificateLoader();

        X509Certificate cert = loader.loadCustomCertificate();

        assertThat(cert)
            .as("Should load 1 certificate")
            .isNotNull();

        assertThat(cert.getSubjectX500Principal().getName())
            .as("Certificate subject should contain GB")
            .contains("GB");
    }

}
