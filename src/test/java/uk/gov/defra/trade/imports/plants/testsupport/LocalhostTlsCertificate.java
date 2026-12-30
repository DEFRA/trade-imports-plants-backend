package uk.gov.defra.trade.imports.plants.testsupport;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.GeneralSecurityException;
import java.security.Key;
import java.security.KeyStore;
import java.security.cert.Certificate;
import java.util.Base64;
import java.util.List;

/**
 * A self-signed certificate for {@code localhost} and {@code 127.0.0.1}, made with the JDK's
 * {@code keytool}, valid for one day.
 *
 * @param certificatePem the certificate, PEM encoded
 * @param privateKeyPem the certificate's PKCS #8 private key, PEM encoded
 */
public record LocalhostTlsCertificate(String certificatePem, String privateKeyPem) {

    private static final String ALIAS = "localhost";
    private static final char[] PASSWORD = "changeit".toCharArray();

    public static LocalhostTlsCertificate create() {
        try {
            Path keyStoreFile = Files.createTempDirectory("localhost-tls").resolve("localhost.p12");
            runKeytool(keyStoreFile);
            KeyStore keyStore = KeyStore.getInstance("PKCS12");
            try (InputStream in = Files.newInputStream(keyStoreFile)) {
                keyStore.load(in, PASSWORD);
            }
            Certificate certificate = keyStore.getCertificate(ALIAS);
            Key privateKey = keyStore.getKey(ALIAS, PASSWORD);
            return new LocalhostTlsCertificate(
                pem("CERTIFICATE", certificate.getEncoded()), pem("PRIVATE KEY", privateKey.getEncoded()));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("Cannot read the localhost key store", e);
        }
    }

    public String certificateAndKeyPem() {
        return certificatePem + privateKeyPem;
    }

    public String base64CertificatePem() {
        return Base64.getEncoder().encodeToString(certificatePem.getBytes(StandardCharsets.UTF_8));
    }

    private static void runKeytool(Path keyStoreFile) throws IOException {
        Path keytool = Path.of(System.getProperty("java.home"), "bin", "keytool");
        Process process = new ProcessBuilder(List.of(
            keytool.toString(), "-genkeypair",
            "-alias", ALIAS,
            "-keyalg", "RSA",
            "-keysize", "2048",
            "-validity", "1",
            "-dname", "CN=localhost",
            "-ext", "san=dns:localhost,ip:127.0.0.1",
            "-keystore", keyStoreFile.toString(),
            "-storetype", "PKCS12",
            "-storepass", new String(PASSWORD),
            "-keypass", new String(PASSWORD)))
            .redirectErrorStream(true)
            .start();
        String output = new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        try {
            if (process.waitFor() != 0) {
                throw new IllegalStateException("keytool failed: " + output);
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Interrupted while keytool ran", e);
        }
    }

    private static String pem(String type, byte[] der) {
        String body = Base64.getMimeEncoder(64, "\n".getBytes(StandardCharsets.US_ASCII)).encodeToString(der);
        return "-----BEGIN " + type + "-----\n" + body + "\n-----END " + type + "-----\n";
    }
}
