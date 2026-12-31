package uk.gov.defra.trade.imports.plants.integration;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

class ApiDocsIT extends IntegrationBase {

    @Autowired
    private TestRestTemplate restTemplate;

    @Test
    void apiDocs_shouldAnswerTheOpenApiDocumentNamingTheNotificationPaths() {
        ResponseEntity<String> response = restTemplate.getForEntity("/v3/api-docs", String.class);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(response.getBody())
            .contains("\"openapi\":")
            .contains("\"/notifications/{referenceNumber}/fulfilments\"");
    }

    @Test
    void swaggerUi_shouldAnswerItsPage() {
        ResponseEntity<String> response = restTemplate.getForEntity("/swagger-ui/index.html", String.class);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
    }
}
