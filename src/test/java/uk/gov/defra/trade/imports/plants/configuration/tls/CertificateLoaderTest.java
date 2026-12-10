package uk.gov.defra.trade.imports.plants.configuration.tls;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assertions.*;
import static uk.gov.defra.trade.imports.plants.testsupport.CapturedLogs.assertOneLine;
import static uk.gov.defra.trade.imports.plants.testsupport.CapturedLogs.keyValues;
import static uk.gov.defra.trade.imports.plants.testsupport.CapturedLogs.loggedBy;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.spi.ILoggingEvent;
import java.security.cert.X509Certificate;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class CertificateLoaderTest {
    
    private CertificateLoader certificateLoader;

    /**
     * Valid self-signed X509 certificate (CN=Test Certificate) in PEM format.
     * Generated using: openssl req -x509 -newkey rsa:2048 -nodes -days 365 -subj "/CN=Test Certificate"
     */
    private static final String VALID_CERT_PEM = """
-----BEGIN CERTIFICATE-----
MIIDXTCCAkWgAwIBAgIJAKL0UG+mRKKzMA0GCSqGSIb3DQEBCwUAMEUxCzAJBgNV
BAYTAkdCMRMwEQYDVQQIDApTb21lLVN0YXRlMSEwHwYDVQQKDBhJbnRlcm5ldCBX
aWRnaXRzIFB0eSBMdGQwHhcNMjQwMTAxMTIwMDAwWhcNMjUwMTAxMTIwMDAwWjBF
MQswCQYDVQQGEwJHQjETMBEGA1UECAwKU29tZS1TdGF0ZTEhMB8GA1UECgwYSW50
ZXJuZXQgV2lkZ2l0cyBQdHkgTHRkMIIBIjANBgkqhkiG9w0BAQEFAAOCAQ8AMIIB
CgKCAQEAy8Dbv8prpJ/0kKhlGeJYozo2t60EG8eOLYKqZCNb1NVQFGe5Omwpe+6j
4aCq2TqXWquc+oudPkJBDwW6VO3GqNQiVQzmA0p6f9JG0m2/kXiE4E9PkWoHDXyY
hwcZQseN81ISlnC6PX7F5sI8KJmR3YJbCq4m+RqIPzHq2f8Fmh3L1lKbAhqT7Fmz
dTxlCQ7Z5fAK4pE7nJBqCKwkXbPyT9xVGkfLvvTxLLzLNMW5CJF8xqPGMrFQFBFF
OBSEqLJTGGMbXhGMmFVWnD1kLlNyYbH8xmNjfcJyDPqF6KFJmXA6d1k5JKxGJqBf
Gz0q6gv+2TgCXnvyKSqQgM/t5vRUqQIDAQABo1AwTjAdBgNVHQ4EFgQUElRjSoVg
KjUqY6+5QxR2mL8M8gQwHwYDVR0jBBgwFoAUElRjSoVgKjUqY6+5QxR2mL8M8gQw
DAYDVR0TBAUwAwEB/zANBgkqhkiG9w0BAQsFAAOCAQEAQ7H9pNFLpJ5MF1hLk1Mm
FMWdPNkv8ysB0f9Z5nWQPnHOoFLMeNRLPJnI5K7xBdPvUhKzLXqLpPkdqf9hCxrv
tS8MZQNx3nNjbMqh7PLKDhPfxp2nCcHh0jBVnMNRAJNPPxkJRo8cHMfZLxgx8p9B
NzqG3xGfCpmYNVLMAMGcA7OGJjGMKZJy4Qkj2VRLtHx1H9Z0H3dPfqDCNEQPfD3l
IxFMR0LKI8J1xGMW5jQRLWb7PcG7+PG3NlJ5nNqPDJ2qh9nFKNKMYPnPgDxoJTLF
TvBCqLlXHMnPLWLZJKLAVMj4qRKH7PpZNvUjP4GjGQTQJmJIx6EWBkNZhMuFxqKZ
fA==
-----END CERTIFICATE-----
""".trim();
    
    @Test
    void testHandlesNullCertificate() {
        certificateLoader = new CertificateLoader(null);
        assertNull(certificateLoader.loadCustomCertificate(), "Expected a null certificate");
    }
    
    @Test
    void testHandlesEmptyCertificate() {
        certificateLoader = new CertificateLoader("");
        assertNull(certificateLoader.loadCustomCertificate(), "Expected a null certificate");

    }
    
    @Test
    void testHandlesValidCertificate() {
        byte[] encoded = Base64.getEncoder().encode(VALID_CERT_PEM.getBytes());
        certificateLoader = new CertificateLoader(new String(encoded));
        assertNotNull(certificateLoader.loadCustomCertificate());
    }

    @Test
    void testHandlesInvalidCertificate() {
        certificateLoader = new CertificateLoader("invalid");
        certificateLoader.loadCustomCertificate();
        assertNull(certificateLoader.loadCustomCertificate(), "Expected a null certificate");

    }

    @Test
    void loadCustomCertificate_shouldLogTheSubjectUnderAFixedMessage() {
        byte[] encoded = Base64.getEncoder().encode(VALID_CERT_PEM.getBytes());
        certificateLoader = new CertificateLoader(new String(encoded));
        List<X509Certificate> loaded = new ArrayList<>();

        List<ILoggingEvent> lines = loggedBy(CertificateLoader.class,
            () -> loaded.add(certificateLoader.loadCustomCertificate()));

        ILoggingEvent line = assertOneLine(lines, Level.INFO, "Successfully loaded certificate");
        assertThat(keyValues(line)).containsOnly(Map.entry(
            "tenant.message", "subject " + loaded.getFirst().getSubjectX500Principal().getName()));
    }

    @Test
    void loadCustomCertificate_shouldLogAFixedMessage_whenTheCertificateCannotBeParsed() {
        certificateLoader = new CertificateLoader("invalid");

        List<ILoggingEvent> lines =
            loggedBy(CertificateLoader.class, certificateLoader::loadCustomCertificate);

        assertOneLine(lines, Level.ERROR, "Failed to parse the custom certificate; continuing without it");
    }

    @Test
    void loadCustomCertificate_shouldLogAFixedMessage_whenNoCertificateIsSet() {
        certificateLoader = new CertificateLoader("");

        List<ILoggingEvent> lines =
            loggedBy(CertificateLoader.class, certificateLoader::loadCustomCertificate);

        assertOneLine(lines, Level.INFO, "No custom certificates to load");
    }

    @Test
    void loadCustomCertificate_shouldThrow_whenTheValueIsNotBase64() {
        certificateLoader = new CertificateLoader("not base64!");

        assertThatThrownBy(certificateLoader::loadCustomCertificate)
            .isInstanceOf(IllegalArgumentException.class);
    }
}
