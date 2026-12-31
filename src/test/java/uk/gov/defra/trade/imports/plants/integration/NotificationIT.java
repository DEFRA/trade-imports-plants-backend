package uk.gov.defra.trade.imports.plants.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.matchesPattern;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static uk.gov.defra.trade.imports.plants.testsupport.CapturedLogs.assertOneLine;
import static uk.gov.defra.trade.imports.plants.testsupport.CapturedLogs.loggedBy;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.spi.ILoggingEvent;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.bson.Document;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import java.util.stream.Stream;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MvcResult;
import uk.gov.defra.trade.imports.plants.audit.AuditRepository;
import uk.gov.defra.trade.imports.plants.notification.NotificationAggregate;
import uk.gov.defra.trade.imports.plants.filter.TraderOrganisationHeaderFilter;
import uk.gov.defra.trade.imports.plants.testsupport.JsonBodies;
import uk.gov.defra.trade.imports.plants.testsupport.TraderOrganisationTestSupport;
import uk.gov.defra.trade.imports.plants.notification.NotificationDto;
import uk.gov.defra.trade.imports.plants.notification.NotificationRepository;
import uk.gov.defra.trade.imports.plants.notification.NotificationService;
import uk.gov.defra.trade.imports.plants.notification.NotificationStatus;
import uk.gov.defra.trade.imports.plants.notification.ReferenceNumberGenerator;
import uk.gov.defra.trade.imports.plants.notification.SaveNotificationDto;

class NotificationIT extends IntegrationBase {

    private static final String ORGANISATION_ID = TraderOrganisationTestSupport.ORGANISATION_ID;
    private static final String OTHER_ORGANISATION_ID = TraderOrganisationTestSupport.OTHER_ORGANISATION_ID;
    private static final String TRACE_ID = "notification-it";

    private static final String UTC_INSTANT =
        "\\d{4}-\\d{2}-\\d{2}T\\d{2}:\\d{2}:\\d{2}(\\.\\d+)?Z";

    @Autowired
    private NotificationRepository notificationRepository;

    @Autowired
    private AuditRepository auditRepository;

    @BeforeEach
    void cleanDatabase() {
        notificationRepository.deleteAll();
        auditRepository.deleteAll();
    }

    @Test
    void post_shouldPersistADraftWithAGeneratedPlantsReferenceNumber() throws Exception {
        NotificationAggregate created = createNewNotification(TRACE_ID);

        assertThat(created.getReferenceNumber()).matches(ReferenceNumberGenerator.REFERENCE_NUMBER_PATTERN);
        assertThat(created.getStatus()).isEqualTo(NotificationStatus.DRAFT);
        assertThat(created.getOrganisationId()).isEqualTo(ORGANISATION_ID);
        assertThat(notificationRepository.findByReferenceNumberAndOrganisationId(created.getReferenceNumber(), ORGANISATION_ID))
            .isPresent();
    }

    @Test
    void fulfilments_shouldRoundTripByteFaithfullyThroughMongo() throws Exception {
        List<Document> payload = List.of(
            new Document("obligationId", "consignment-details")
                .append("answers", new Document("fieldOne", "VALUE_ONE").append("quantity", 12)),
            new Document("obligationId", "transport")
                .append("answers", new Document("portOfEntry", "Dover")));

        NotificationAggregate created = createNewNotification(TRACE_ID, payload);

        mockMvc.perform(get("/notifications/{referenceNumber}/fulfilments", created.getReferenceNumber())
                .header(TraderOrganisationHeaderFilter.ORGANISATION_ID_HEADER, ORGANISATION_ID))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.referenceNumber").value(created.getReferenceNumber()))
            .andExpect(jsonPath("$.status").value("DRAFT"))
            .andExpect(jsonPath("$.fulfilments.length()").value(2))
            .andExpect(jsonPath("$.fulfilments[0].answers.fieldOne").value("VALUE_ONE"))
            .andExpect(jsonPath("$.fulfilments[0].answers.quantity").value(12))
            .andExpect(jsonPath("$.fulfilments[1].answers.portOfEntry").value("Dover"));
    }

    @Test
    void post_shouldAnswerExactlyTheNotificationFields() throws Exception {
        mockMvc.perform(post("/notifications")
                .header(TraderOrganisationHeaderFilter.ORGANISATION_ID_HEADER, ORGANISATION_ID)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"notification": {"fulfilments": [{"obligationId": "transport", "answers": {"portOfEntry": "Dover"}}]}}
                    """))
            .andExpect(status().isOk())
            .andExpect(content().json("""
                {
                  "id": "5f0000000000000000000000",
                  "referenceNumber": "GBN-HRP-26-ABC123",
                  "organisationId": "5900002",
                  "concurrencyToken": 0,
                  "status": "DRAFT",
                  "created": "2026-01-01T00:00:00Z",
                  "updated": "2026-01-01T00:00:00Z",
                  "submittedAt": null,
                  "notification": {},
                  "fulfilments": [{"obligationId": "transport", "answers": {"portOfEntry": "Dover"}}]
                }
                """, JsonBodies.strictExceptFieldsMatching(Map.of(
                    "id", "[0-9a-f]{24}",
                    "referenceNumber", ReferenceNumberGenerator.REFERENCE_NUMBER_PATTERN,
                    "created", UTC_INSTANT,
                    "updated", UTC_INSTANT))));
    }

    @Test
    void list_shouldAnswerExactlyThePageAndRowFields() throws Exception {
        NotificationAggregate created = createNewNotification(TRACE_ID);
        mockMvc.perform(post("/notifications/{referenceNumber}/submit", created.getReferenceNumber())
                .header(TraderOrganisationHeaderFilter.ORGANISATION_ID_HEADER, ORGANISATION_ID))
            .andExpect(status().isOk());

        mockMvc.perform(get("/notifications")
                .header(TraderOrganisationHeaderFilter.ORGANISATION_ID_HEADER, ORGANISATION_ID))
            .andExpect(status().isOk())
            .andExpect(content().json("""
                {
                  "content": [
                    {
                      "referenceNumber": "%s",
                      "concurrencyToken": 1,
                      "status": "SUBMITTED",
                      "created": "2026-01-01T00:00:00Z",
                      "submittedAt": "2026-01-01T00:00:00Z"
                    }
                  ],
                  "page": 1,
                  "size": 25,
                  "numberOfElements": 1,
                  "totalElements": 1,
                  "totalPages": 1
                }
                """.formatted(created.getReferenceNumber()), JsonBodies.strictExceptFieldsMatching(Map.of(
                    "content[0].created", UTC_INSTANT,
                    "content[0].submittedAt", UTC_INSTANT))));
    }

    @Test
    void fulfilments_shouldAnswerExactlyTheFulfilmentViewFields() throws Exception {
        NotificationAggregate created = createNewNotification(TRACE_ID, List.of(
            new Document("obligationId", "transport").append("answers", new Document("portOfEntry", "Dover"))));

        mockMvc.perform(get("/notifications/{referenceNumber}/fulfilments", created.getReferenceNumber())
                .header(TraderOrganisationHeaderFilter.ORGANISATION_ID_HEADER, ORGANISATION_ID))
            .andExpect(status().isOk())
            .andExpect(content().json("""
                {
                  "referenceNumber": "%s",
                  "concurrencyToken": 0,
                  "status": "DRAFT",
                  "created": "2026-01-01T00:00:00Z",
                  "submittedAt": null,
                  "fulfilments": [{"obligationId": "transport", "answers": {"portOfEntry": "Dover"}}]
                }
                """.formatted(created.getReferenceNumber()),
                JsonBodies.strictExceptFieldMatching("created", UTC_INSTANT)));
    }

    @Test
    void put_shouldReturn409_whenTheConcurrencyTokenIsStale() throws Exception {
        NotificationAggregate created = createNewNotification(TRACE_ID);
        mockMvc.perform(put("/notifications/{referenceNumber}", created.getReferenceNumber())
                .header(TraderOrganisationHeaderFilter.ORGANISATION_ID_HEADER, ORGANISATION_ID)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(SaveNotificationDto.of(
                    NotificationDto.builder()
                        .concurrencyToken(created.getConcurrencyToken())
                        .fulfilments(List.of(new Document("k", "first")))
                        .build()))))
            .andExpect(status().isOk());

        mockMvc.perform(put("/notifications/{referenceNumber}", created.getReferenceNumber())
                .header(TraderOrganisationHeaderFilter.ORGANISATION_ID_HEADER, ORGANISATION_ID)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(SaveNotificationDto.of(
                    NotificationDto.builder()
                        .concurrencyToken(created.getConcurrencyToken())
                        .fulfilments(List.of(new Document("k", "second")))
                        .build()))))
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.code").value("STALE_CONCURRENCY_TOKEN"));
    }

    @Test
    void amendThenCancel_shouldRestoreTheSubmittedFulfilments() throws Exception {
        NotificationAggregate created = createNewNotification(TRACE_ID, List.of(new Document("k", "submitted")));
        String reference = created.getReferenceNumber();
        mockMvc.perform(post("/notifications/{referenceNumber}/submit", reference)
                .header(TraderOrganisationHeaderFilter.ORGANISATION_ID_HEADER, ORGANISATION_ID)).andExpect(status().isOk());

        MvcResult amended = mockMvc.perform(post("/notifications/{referenceNumber}/amend", reference)
                .header(TraderOrganisationHeaderFilter.ORGANISATION_ID_HEADER, ORGANISATION_ID))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.status").value("AMEND"))
            .andReturn();
        NotificationAggregate amending = objectMapper.readValue(
            amended.getResponse().getContentAsString(), NotificationAggregate.class);

        mockMvc.perform(put("/notifications/{referenceNumber}", reference)
                .header(TraderOrganisationHeaderFilter.ORGANISATION_ID_HEADER, ORGANISATION_ID)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(SaveNotificationDto.of(
                    NotificationDto.builder()
                        .concurrencyToken(amending.getConcurrencyToken())
                        .fulfilments(List.of(new Document("k", "edited")))
                        .build()))))
            .andExpect(status().isOk());

        mockMvc.perform(post("/notifications/{referenceNumber}/cancel-amend", reference)
                .header(TraderOrganisationHeaderFilter.ORGANISATION_ID_HEADER, ORGANISATION_ID))
            .andExpect(status().isOk());

        NotificationAggregate restored =
            notificationRepository.findByReferenceNumberAndOrganisationId(reference, ORGANISATION_ID).orElseThrow();
        assertThat(restored.getStatus()).isEqualTo(NotificationStatus.SUBMITTED);
        assertThat(restored.getFulfilments()).containsExactly(new Document("k", "submitted"));
        assertThat(restored.getSubmittedNotificationBaseline()).isNull();
        assertThat(restored.getSubmittedFulfilmentsBaseline()).isNull();
        assertThat(restored.getSubmittedAt()).isNotNull();
    }

    @Test
    void copy_shouldProduceAFreshDraftWithItsOwnReferenceNumber() throws Exception {
        NotificationAggregate created = createNewNotification(TRACE_ID, List.of(new Document("k", "v")));

        MvcResult result = mockMvc.perform(post("/notifications/{referenceNumber}/copy", created.getReferenceNumber())
                .header(TraderOrganisationHeaderFilter.ORGANISATION_ID_HEADER, ORGANISATION_ID)
                .param("concurrencyToken", String.valueOf(created.getConcurrencyToken())))
            .andExpect(status().isOk())
            .andReturn();
        NotificationAggregate copy = objectMapper.readValue(
            result.getResponse().getContentAsString(), NotificationAggregate.class);

        assertThat(copy.getReferenceNumber())
            .matches(ReferenceNumberGenerator.REFERENCE_NUMBER_PATTERN)
            .isNotEqualTo(created.getReferenceNumber());
        assertThat(copy.getStatus()).isEqualTo(NotificationStatus.DRAFT);
        assertThat(copy.getFulfilments()).containsExactly(new Document("k", "v"));
        assertThat(copy.getOrganisationId()).isEqualTo(ORGANISATION_ID);
    }

    @Test
    void list_shouldCarryTheSubmissionTimestampOnceTheNotificationIsSubmitted() throws Exception {
        NotificationAggregate created = createNewNotification(TRACE_ID);
        mockMvc.perform(get("/notifications")
                .header(TraderOrganisationHeaderFilter.ORGANISATION_ID_HEADER, ORGANISATION_ID))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.content[0].status").value("DRAFT"))
            .andExpect(jsonPath("$.content[0].submittedAt").isEmpty());

        mockMvc.perform(post("/notifications/{referenceNumber}/submit", created.getReferenceNumber())
                .header(TraderOrganisationHeaderFilter.ORGANISATION_ID_HEADER, ORGANISATION_ID))
            .andExpect(status().isOk());

        mockMvc.perform(get("/notifications")
                .header(TraderOrganisationHeaderFilter.ORGANISATION_ID_HEADER, ORGANISATION_ID))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.content[0].status").value("SUBMITTED"))
            .andExpect(jsonPath("$.content[0].submittedAt").isNotEmpty());
    }

    @Test
    void timestamps_shouldBeRfc3339InstantsWithAZSuffix_inEveryResponse() throws Exception {
        MvcResult saved = mockMvc.perform(post("/notifications")
                .header(TraderOrganisationHeaderFilter.ORGANISATION_ID_HEADER, ORGANISATION_ID)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(SaveNotificationDto.of(
                    NotificationDto.builder().fulfilments(List.of()).build()))))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.created", matchesPattern(UTC_INSTANT)))
            .andExpect(jsonPath("$.updated", matchesPattern(UTC_INSTANT)))
            .andReturn();
        String reference = objectMapper.readValue(
            saved.getResponse().getContentAsString(), NotificationAggregate.class).getReferenceNumber();

        mockMvc.perform(post("/notifications/{referenceNumber}/submit", reference)
                .header(TraderOrganisationHeaderFilter.ORGANISATION_ID_HEADER, ORGANISATION_ID))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.created", matchesPattern(UTC_INSTANT)))
            .andExpect(jsonPath("$.updated", matchesPattern(UTC_INSTANT)))
            .andExpect(jsonPath("$.submittedAt", matchesPattern(UTC_INSTANT)));

        mockMvc.perform(get("/notifications")
                .header(TraderOrganisationHeaderFilter.ORGANISATION_ID_HEADER, ORGANISATION_ID))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.content[0].created", matchesPattern(UTC_INSTANT)))
            .andExpect(jsonPath("$.content[0].submittedAt", matchesPattern(UTC_INSTANT)));
        mockMvc.perform(get("/notifications/{referenceNumber}/fulfilments", reference)
                .header(TraderOrganisationHeaderFilter.ORGANISATION_ID_HEADER, ORGANISATION_ID))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.created", matchesPattern(UTC_INSTANT)))
            .andExpect(jsonPath("$.submittedAt", matchesPattern(UTC_INSTANT)));
    }

    @Test
    void post_shouldReturn400_whenTheBodyIsNotWellFormedJson() throws Exception {
        mockMvc.perform(post("/notifications")
                .header(TraderOrganisationHeaderFilter.ORGANISATION_ID_HEADER, ORGANISATION_ID)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"notification\":"))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.title").value("Malformed Request"));

        assertThat(notificationRepository.count()).isZero();
    }

    @Test
    void post_shouldIgnoreTextAfterTheJson() throws Exception {
        mockMvc.perform(post("/notifications")
                .header(TraderOrganisationHeaderFilter.ORGANISATION_ID_HEADER, ORGANISATION_ID)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"notification\":{}} trailing text"))
            .andExpect(status().isOk());

        assertThat(notificationRepository.count()).isOne();
    }

    @Test
    void softDelete_shouldRemoveTheNotificationFromTheDashboardList() throws Exception {
        NotificationAggregate created = createNewNotification(TRACE_ID);
        mockMvc.perform(get("/notifications")
                .header(TraderOrganisationHeaderFilter.ORGANISATION_ID_HEADER, ORGANISATION_ID))
            .andExpect(jsonPath("$.totalElements").value(1));

        mockMvc.perform(post("/notifications/{referenceNumber}/soft-delete", created.getReferenceNumber())
                .header(TraderOrganisationHeaderFilter.ORGANISATION_ID_HEADER, ORGANISATION_ID))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.status").value("DELETED"));

        mockMvc.perform(get("/notifications")
                .header(TraderOrganisationHeaderFilter.ORGANISATION_ID_HEADER, ORGANISATION_ID))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.totalElements").value(0));
        assertThat(notificationRepository.findByReferenceNumberAndOrganisationId(created.getReferenceNumber(), ORGANISATION_ID))
            .isPresent();
    }
    @Test
    void referenceNumbers_shouldBeUniquelyIndexed() {
        NotificationAggregate first = notificationRepository.save(NotificationAggregate.builder()
            .referenceNumber("26-DPKEY2")
            .status(NotificationStatus.DRAFT)
            .created(Instant.now())
            .build());

        assertThat(first.getId()).isNotNull();
        org.assertj.core.api.Assertions.assertThatThrownBy(() ->
                notificationRepository.save(NotificationAggregate.builder()
                    .referenceNumber("26-DPKEY2")
                    .status(NotificationStatus.DRAFT)
                    .created(Instant.now())
                    .build()))
            .isInstanceOf(org.springframework.dao.DuplicateKeyException.class);
    }

    @Test
    void organisationScope_list_shouldExcludeOtherOrganisationsNotifications() throws Exception {
        NotificationAggregate created = createNewNotification(TRACE_ID);
        mockMvc.perform(post("/notifications/{referenceNumber}/submit", created.getReferenceNumber())
                .header(TraderOrganisationHeaderFilter.ORGANISATION_ID_HEADER, ORGANISATION_ID))
            .andExpect(status().isOk());

        mockMvc.perform(get("/notifications")
                .header(TraderOrganisationHeaderFilter.ORGANISATION_ID_HEADER, OTHER_ORGANISATION_ID))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.totalElements").value(0));
    }

    @Test
    void fulfilments_shouldReturn403_forAnotherOrganisation() throws Exception {
        NotificationAggregate created = createNewNotification(TRACE_ID);
        mockMvc.perform(post("/notifications/{referenceNumber}/submit", created.getReferenceNumber())
                .header(TraderOrganisationHeaderFilter.ORGANISATION_ID_HEADER, ORGANISATION_ID))
            .andExpect(status().isOk());

        mockMvc.perform(get("/notifications/{referenceNumber}/fulfilments", created.getReferenceNumber())
                .header(TraderOrganisationHeaderFilter.ORGANISATION_ID_HEADER, OTHER_ORGANISATION_ID))
            .andExpect(status().isForbidden());
    }

    @Test
    void fulfilments_shouldLogTheRefusalWithTheCallersOrganisation_forAnotherOrganisation()
        throws Exception {
        NotificationAggregate created = createNewNotification(TRACE_ID);

        List<ILoggingEvent> lines = loggedBy(NotificationService.class, () ->
            mockMvc.perform(get("/notifications/{referenceNumber}/fulfilments", created.getReferenceNumber())
                    .header(TraderOrganisationHeaderFilter.ORGANISATION_ID_HEADER, OTHER_ORGANISATION_ID))
                .andExpect(status().isForbidden()));

        ILoggingEvent line = assertOneLine(lines, Level.WARN, "Trader notification access denied");
        assertThat(line.getMDCPropertyMap()).containsEntry("tenant.id", OTHER_ORGANISATION_ID);
    }

    @ParameterizedTest
    @MethodSource("crossOrganisationWriteRoutes")
    void writes_shouldReturn404_forAnotherOrganisation(String routeTemplate) throws Exception {
        NotificationAggregate created = createNewNotification(TRACE_ID);
        mockMvc.perform(post("/notifications/{referenceNumber}/submit", created.getReferenceNumber())
                .header(TraderOrganisationHeaderFilter.ORGANISATION_ID_HEADER, ORGANISATION_ID))
            .andExpect(status().isOk());

        NotificationAggregate submitted =
            notificationRepository.findByReferenceNumberAndOrganisationId(
                created.getReferenceNumber(), ORGANISATION_ID).orElseThrow();
        String reference = submitted.getReferenceNumber();
        Long concurrencyToken = submitted.getConcurrencyToken();

        if ("cancel-amend".equals(routeTemplate)) {
            mockMvc.perform(post("/notifications/{referenceNumber}/amend", reference)
                    .header(TraderOrganisationHeaderFilter.ORGANISATION_ID_HEADER, ORGANISATION_ID))
                .andExpect(status().isOk());
        }

        var request = switch (routeTemplate) {
            case "amend" -> post("/notifications/{referenceNumber}/amend", reference);
            case "put" -> put("/notifications/{referenceNumber}", reference)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(SaveNotificationDto.of(
                    NotificationDto.builder().concurrencyToken(concurrencyToken).build())));
            case "submit" -> post("/notifications/{referenceNumber}/submit", reference);
            case "copy" -> post("/notifications/{referenceNumber}/copy", reference)
                .param("concurrencyToken", String.valueOf(concurrencyToken));
            case "cancel-amend" -> post("/notifications/{referenceNumber}/cancel-amend", reference);
            case "soft-delete" -> post("/notifications/{referenceNumber}/soft-delete", reference);
            default -> throw new IllegalArgumentException(routeTemplate);
        };

        mockMvc.perform(request.header(
                TraderOrganisationHeaderFilter.ORGANISATION_ID_HEADER, OTHER_ORGANISATION_ID))
            .andExpect(status().isNotFound());

        NotificationStatus expectedStatus = "cancel-amend".equals(routeTemplate)
            ? NotificationStatus.AMEND
            : NotificationStatus.SUBMITTED;
        NotificationAggregate unchanged = notificationRepository
            .findByReferenceNumberAndOrganisationId(reference, ORGANISATION_ID)
            .orElseThrow();
        assertThat(unchanged.getStatus()).isEqualTo(expectedStatus);
        assertThat(unchanged.getOrganisationId()).isEqualTo(ORGANISATION_ID);
        assertThat(unchanged.getFulfilments()).isNullOrEmpty();
        assertThat(notificationRepository.findAll()).hasSize(1);
        assertThat(notificationRepository.findByReferenceNumberAndOrganisationId(reference, OTHER_ORGANISATION_ID))
            .isEmpty();
    }

    static Stream<String> crossOrganisationWriteRoutes() {
        return Stream.of("amend", "put", "submit", "copy", "cancel-amend", "soft-delete");
    }

    @ParameterizedTest
    @MethodSource("traderRoutesWithoutOrganisationHeader")
    void traderRoutes_shouldRejectRequestsWithoutOrganisationHeader(
        org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder request)
        throws Exception {
        mockMvc.perform(request)
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.detail")
                .value("Missing required header Trade-Imports-Organisation-Id"));
    }

    static Stream<org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder>
        traderRoutesWithoutOrganisationHeader() {
        return Stream.of(
            get("/notifications"),
            post("/notifications"));
    }
}
