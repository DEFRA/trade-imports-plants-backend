package uk.gov.defra.trade.imports.plants.configuration.tls;

import static org.assertj.core.api.Assertions.assertThat;
import static uk.gov.defra.trade.imports.plants.testsupport.CapturedLogs.keyValues;
import static uk.gov.defra.trade.imports.plants.testsupport.CapturedLogs.loggedBy;
import static uk.gov.defra.trade.imports.plants.testsupport.CapturedLogs.loggedLinesOf;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.spi.ILoggingEvent;
import java.util.Base64;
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
    String certificatePem = """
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
        -----END CERTIFICATE-----""";
    String encodedCertificate = Base64.getEncoder().encodeToString(certificatePem.getBytes());
    TrustStoreConfiguration config =
        new TrustStoreConfiguration(new CertificateLoader(encodedCertificate));

    List<ILoggingEvent> lines =
        loggedBy(TrustStoreConfiguration.class, Level.DEBUG, config::customSslContext);

    assertThat(loggedLinesOf(lines)).containsSubsequence(
        new LoggedLine("Added certificate to custom trust store", null, "certificateAlias TRUSTSTORE_CDP_ROOT_CA"),
        new LoggedLine("Custom SSL context initialized", null, "customCertificates 1"));
  }
}
