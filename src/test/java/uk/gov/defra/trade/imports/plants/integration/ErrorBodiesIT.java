package uk.gov.defra.trade.imports.plants.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static uk.gov.defra.trade.imports.plants.testsupport.TraderOrganisationTestSupport.ORGANISATION_ID;
import static uk.gov.defra.trade.imports.plants.testsupport.TraderOrganisationTestSupport.OTHER_ORGANISATION_ID;
import static uk.gov.defra.trade.imports.plants.testsupport.TraderOrganisationTestSupport.withOrganisation;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.test.json.JsonCompareMode;
import uk.gov.defra.trade.imports.plants.notification.NotificationAggregate;
import uk.gov.defra.trade.imports.plants.testsupport.JsonBodies;

class ErrorBodiesIT extends IntegrationBase {

    @Autowired
    private TestRestTemplate restTemplate;

    @Test
    void listWithoutTheOrganisationHeader_shouldAnswerTheBadRequestProblemCarryingTheTraceId() throws Exception {
        mockMvc.perform(get("/notifications").header(traceIdHeader, "trace-400"))
            .andExpect(status().isBadRequest())
            .andExpect(content().json("""
                {
                  "type": "https://api.cdp.defra.cloud/problems/bad-request",
                  "title": "Bad Request",
                  "status": 400,
                  "detail": "Missing required header Trade-Imports-Organisation-Id",
                  "traceId": "trace-400"
                }
                """, JsonCompareMode.STRICT));
    }

    @Test
    void saveWithoutANotification_shouldAnswerTheValidationProblemNamingTheField() throws Exception {
        mockMvc.perform(withOrganisation(post("/notifications"), ORGANISATION_ID)
                .header(traceIdHeader, "trace-validation")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{}"))
            .andExpect(status().isBadRequest())
            .andExpect(content().json("""
                {
                  "type": "https://api.cdp.defra.cloud/problems/validation-error",
                  "title": "Validation Error",
                  "status": 400,
                  "detail": "Validation failed for one or more fields",
                  "instance": "/notifications",
                  "traceId": "trace-validation",
                  "errors": {"notification": "must not be null"}
                }
                """, JsonCompareMode.STRICT));
    }

    @Test
    void listWithPageZero_shouldAnswerTheValidationProblemNamingThePage() throws Exception {
        mockMvc.perform(withOrganisation(get("/notifications"), ORGANISATION_ID)
                .param("page", "0")
                .header(traceIdHeader, "trace-page"))
            .andExpect(status().isBadRequest())
            .andExpect(content().json("""
                {
                  "type": "https://api.cdp.defra.cloud/problems/validation-error",
                  "title": "Validation Error",
                  "status": 400,
                  "detail": "Validation failed for one or more fields",
                  "instance": "/notifications",
                  "traceId": "trace-page",
                  "errors": {"page": "must be greater than or equal to 1"}
                }
                """, JsonCompareMode.STRICT));
    }

    @Test
    void saveWithMalformedJson_shouldAnswerTheMalformedRequestProblem() throws Exception {
        mockMvc.perform(withOrganisation(post("/notifications"), ORGANISATION_ID)
                .header(traceIdHeader, "trace-malformed")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"notification\":"))
            .andExpect(status().isBadRequest())
            .andExpect(content().json("""
                {
                  "type": "https://api.cdp.defra.cloud/problems/malformed-request",
                  "title": "Malformed Request",
                  "status": 400,
                  "detail": "Request body could not be read. Check the JSON is well-formed, that each date-only field is a date, for example 2026-12-12, and that each timestamp is an RFC 3339 instant, for example 2026-12-12T00:00:00Z",
                  "instance": "/notifications",
                  "traceId": "trace-malformed"
                }
                """, JsonCompareMode.STRICT));
    }

    @Test
    void submitOfAnUnknownReference_shouldAnswerTheNotFoundProblem() throws Exception {
        String unknownReference = "GBN-HRP-26-ABC123";

        mockMvc.perform(withOrganisation(post("/notifications/{referenceNumber}/submit", unknownReference), ORGANISATION_ID)
                .header(traceIdHeader, "trace-404"))
            .andExpect(status().isNotFound())
            .andExpect(content().json("""
                {
                  "type": "https://api.cdp.defra.cloud/problems/not-found",
                  "title": "Resource Not Found",
                  "status": 404,
                  "detail": "Cannot find notification with reference number: GBN-HRP-26-ABC123",
                  "instance": "/notifications/GBN-HRP-26-ABC123/submit",
                  "traceId": "trace-404"
                }
                """, JsonCompareMode.STRICT));
    }

    @Test
    void fulfilmentsOfAnotherOrganisationsNotification_shouldAnswerTheForbiddenProblem() throws Exception {
        NotificationAggregate created = createNewNotification("trace-setup");

        mockMvc.perform(withOrganisation(
                    get("/notifications/{referenceNumber}/fulfilments", created.getReferenceNumber()),
                    OTHER_ORGANISATION_ID)
                .header(traceIdHeader, "trace-403"))
            .andExpect(status().isForbidden())
            .andExpect(content().json("""
                {
                  "type": "https://api.cdp.defra.cloud/problems/forbidden",
                  "title": "Forbidden",
                  "status": 403,
                  "detail": "Cannot read fulfilments for notification with reference number: %1$s organisationId: %2$s",
                  "instance": "/notifications/%1$s/fulfilments",
                  "traceId": "trace-403"
                }
                """.formatted(created.getReferenceNumber(), OTHER_ORGANISATION_ID), JsonCompareMode.STRICT));
    }

    @Test
    void replaceWithoutAConcurrencyToken_shouldAnswerTheBadRequestProblemNamingTheInstance() throws Exception {
        NotificationAggregate created = createNewNotification("trace-setup");

        mockMvc.perform(withOrganisation(put("/notifications/{referenceNumber}", created.getReferenceNumber()), ORGANISATION_ID)
                .header(traceIdHeader, "trace-bad-request")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"notification\":{}}"))
            .andExpect(status().isBadRequest())
            .andExpect(content().json("""
                {
                  "type": "https://api.cdp.defra.cloud/problems/bad-request",
                  "title": "Bad Request",
                  "status": 400,
                  "detail": "concurrencyToken is required to replace a notification",
                  "instance": "/notifications/%s",
                  "traceId": "trace-bad-request"
                }
                """.formatted(created.getReferenceNumber()), JsonCompareMode.STRICT));
    }

    @Test
    void replaceWithAStaleConcurrencyToken_shouldAnswerTheStaleConcurrencyTokenProblem() throws Exception {
        NotificationAggregate created = createNewNotification("trace-setup");
        String staleBody = "{\"notification\":{\"concurrencyToken\":%d}}"
            .formatted(created.getConcurrencyToken() + 1);

        mockMvc.perform(withOrganisation(put("/notifications/{referenceNumber}", created.getReferenceNumber()), ORGANISATION_ID)
                .header(traceIdHeader, "trace-409")
                .contentType(MediaType.APPLICATION_JSON)
                .content(staleBody))
            .andExpect(status().isConflict())
            .andExpect(content().json("""
                {
                  "type": "https://api.cdp.defra.cloud/problems/stale-concurrency-token",
                  "title": "Stale Concurrency Token",
                  "status": 409,
                  "detail": "The record was modified by another request; refresh and try again.",
                  "instance": "/notifications/%s",
                  "traceId": "trace-409",
                  "code": "STALE_CONCURRENCY_TOKEN"
                }
                """.formatted(created.getReferenceNumber()), JsonCompareMode.STRICT));
    }

    @Test
    void unknownPath_shouldAnswerTheNotFoundErrorBody() {
        ResponseEntity<String> response = restTemplate.getForEntity("/no-such-path", String.class);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        JsonBodies.strictExceptFieldMatching("timestamp", "\\d{4}-\\d{2}-\\d{2}T.+").assertIsMatch("""
            {
              "timestamp": "2026-01-01T00:00:00.000+00:00",
              "status": 404,
              "error": "Not Found",
              "path": "/no-such-path"
            }
            """, response.getBody());
    }
}
