package uk.gov.defra.trade.imports.plants.notification;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static uk.gov.defra.trade.imports.plants.testsupport.CapturedLogs.assertOneLineWithFields;
import static uk.gov.defra.trade.imports.plants.testsupport.CapturedLogs.loggedBy;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.spi.ILoggingEvent;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.bson.Document;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import java.util.stream.Stream;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.context.annotation.Import;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import uk.gov.defra.trade.imports.plants.exceptions.BadRequestException;
import uk.gov.defra.trade.imports.plants.exceptions.GlobalExceptionHandler;
import uk.gov.defra.trade.imports.plants.exceptions.NotFoundException;
import uk.gov.defra.trade.imports.plants.filter.TraderOrganisationHeaderFilter;
import uk.gov.defra.trade.imports.plants.testsupport.TraderOrganisationTestSupport;

import static org.mockito.Mockito.verifyNoInteractions;

@WebMvcTest(controllers = NotificationController.class)
@Import({GlobalExceptionHandler.class, TraderOrganisationHeaderFilter.class})
@TestPropertySource(properties = "admin.secret=test-admin-secret")
class NotificationControllerTest {

    private static final String ORGANISATION_ID = TraderOrganisationTestSupport.ORGANISATION_ID;

    private static final String REFERENCE = "GBN-HRP-26-ABC123";
    private static final Instant SUBMITTED_AT = Instant.parse("2026-07-14T10:30:15Z");
    private static final String REPLACE_NOTIFICATION_FIELD = "\"notification\":{\"concurrencyToken\":1}";
    private static final String REPLACE_BODY = "{" + REPLACE_NOTIFICATION_FIELD + "}";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @MockitoBean
    private NotificationService notificationService;

    private static NotificationAggregate aggregate(NotificationStatus status) {
        return NotificationAggregate.builder()
            .id("id-1")
            .referenceNumber(REFERENCE)
            .concurrencyToken(1L)
            .status(status)
            .created(Instant.now())
            .fulfilments(List.of(new Document("obligationId", "consignment-details")))
            .build();
    }

    private static NotificationDto sentNotification() {
        return NotificationDto.builder()
            .concurrencyToken(1L)
            .fulfilments(List.of(new Document("obligationId", "consignment-details")))
            .build();
    }

    @Test
    void post_shouldPassTheSentNotificationToTheServiceAndReturnTheAggregate() throws Exception {
        when(notificationService.saveNotification(sentNotification(), ORGANISATION_ID))
            .thenReturn(aggregate(NotificationStatus.DRAFT));

        mockMvc.perform(post("/notifications")
                .header(TraderOrganisationHeaderFilter.ORGANISATION_ID_HEADER, ORGANISATION_ID)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(SaveNotificationDto.of(sentNotification()))))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.referenceNumber").value(REFERENCE))
            .andExpect(jsonPath("$.status").value("DRAFT"));
    }

    @Test
    void post_shouldReturn400_whenNotificationIsMissingFromTheBody() throws Exception {
        mockMvc.perform(post("/notifications")
                .header(TraderOrganisationHeaderFilter.ORGANISATION_ID_HEADER, ORGANISATION_ID)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{}"))
            .andExpect(status().isBadRequest());

        verify(notificationService, never()).saveNotification(any(), anyString());
    }

    @ParameterizedTest
    @ValueSource(strings = {
        "{\"notification\":",
        "{\"notification\":{\"created\":\"2026-07-14T10:30:15\"}}"
    })
    void post_shouldReturn400_whenTheBodyCannotBeRead(String body) throws Exception {
        mockMvc.perform(post("/notifications")
                .header(TraderOrganisationHeaderFilter.ORGANISATION_ID_HEADER, ORGANISATION_ID)
                .contentType(MediaType.APPLICATION_JSON)
                .content(body))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.type")
                .value("https://api.cdp.defra.cloud/problems/malformed-request"));

        verify(notificationService, never()).saveNotification(any(), anyString());
    }

    @Test
    void put_shouldPassTheReferenceAndSentNotificationToTheServiceAndReturnTheAggregate() throws Exception {
        when(notificationService.replace(REFERENCE, sentNotification(), ORGANISATION_ID))
            .thenReturn(aggregate(NotificationStatus.DRAFT));

        mockMvc.perform(put("/notifications/{referenceNumber}", REFERENCE)
                .header(TraderOrganisationHeaderFilter.ORGANISATION_ID_HEADER, ORGANISATION_ID)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(SaveNotificationDto.of(sentNotification()))))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.referenceNumber").value(REFERENCE));
    }

    @ParameterizedTest
    @ValueSource(strings = {"26-ABC123", "GBN-AG-26-ABC123", "GBN-HRP-26-ABC12I"})
    void put_shouldReturn400_whenReferenceNumberDoesNotMatchThePlantsPattern(String reference) throws Exception {
        mockMvc.perform(put("/notifications/{referenceNumber}", reference)
                .header(TraderOrganisationHeaderFilter.ORGANISATION_ID_HEADER, ORGANISATION_ID)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(SaveNotificationDto.of(
                    NotificationDto.builder().concurrencyToken(1L).build()))))
            .andExpect(status().isBadRequest());

        verify(notificationService, never()).replace(any(), any(), anyString());
    }

    @Test
    void submit_shouldReturnTheSubmittedAggregate() throws Exception {
        when(notificationService.submitNotification(eq(REFERENCE), eq(ORGANISATION_ID)))
            .thenReturn(aggregate(NotificationStatus.SUBMITTED));

        mockMvc.perform(post("/notifications/{referenceNumber}/submit", REFERENCE)
                .header(TraderOrganisationHeaderFilter.ORGANISATION_ID_HEADER, ORGANISATION_ID))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.status").value("SUBMITTED"));
    }

    @Test
    void submit_shouldReturn400_whenTheStatusTransitionIsIllegal() throws Exception {
        when(notificationService.submitNotification(eq(REFERENCE), eq(ORGANISATION_ID)))
            .thenThrow(new BadRequestException("Cannot submit notification with status: DELETED"));

        mockMvc.perform(post("/notifications/{referenceNumber}/submit", REFERENCE)
                .header(TraderOrganisationHeaderFilter.ORGANISATION_ID_HEADER, ORGANISATION_ID))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.detail").value("Cannot submit notification with status: DELETED"));
    }

    @Test
    void amend_shouldReturnTheAmendingAggregate() throws Exception {
        when(notificationService.amendNotification(eq(REFERENCE), eq(ORGANISATION_ID)))
            .thenReturn(aggregate(NotificationStatus.AMEND));

        mockMvc.perform(post("/notifications/{referenceNumber}/amend", REFERENCE)
                .header(TraderOrganisationHeaderFilter.ORGANISATION_ID_HEADER, ORGANISATION_ID))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.status").value("AMEND"));
    }

    @Test
    void cancelAmend_shouldReturnTheRestoredAggregate() throws Exception {
        when(notificationService.cancelAmendNotification(eq(REFERENCE), eq(ORGANISATION_ID)))
            .thenReturn(aggregate(NotificationStatus.SUBMITTED));

        mockMvc.perform(post("/notifications/{referenceNumber}/cancel-amend", REFERENCE)
                .header(TraderOrganisationHeaderFilter.ORGANISATION_ID_HEADER, ORGANISATION_ID))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.status").value("SUBMITTED"));
    }

    @Test
    void copy_shouldReturn409_whenTheSourceHasAdvanced() throws Exception {
        when(notificationService.copyNotification(eq(REFERENCE), eq(1L), eq(ORGANISATION_ID)))
            .thenThrow(new OptimisticLockingFailureException("source has advanced"));

        mockMvc.perform(post("/notifications/{referenceNumber}/copy", REFERENCE)
                .header(TraderOrganisationHeaderFilter.ORGANISATION_ID_HEADER, ORGANISATION_ID)
                .param("concurrencyToken", "1"))
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.code").value("STALE_CONCURRENCY_TOKEN"));
    }

    @Test
    void softDelete_shouldReturnTheDeletedAggregate() throws Exception {
        when(notificationService.softDeleteNotification(eq(REFERENCE), eq(ORGANISATION_ID)))
            .thenReturn(aggregate(NotificationStatus.DELETED));

        mockMvc.perform(post("/notifications/{referenceNumber}/soft-delete", REFERENCE)
                .header(TraderOrganisationHeaderFilter.ORGANISATION_ID_HEADER, ORGANISATION_ID))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.status").value("DELETED"));
    }

    @Test
    void findDashboardPage_shouldReturnThePaginationEnvelope() throws Exception {
        when(notificationService.findDashboardPage(1, null, null, ORGANISATION_ID)).thenReturn(new NotificationPageResponse(
            List.of(new NotificationView.Data(
                REFERENCE, 1L, NotificationStatus.SUBMITTED, Instant.now(), SUBMITTED_AT)),
            1, 25, 1, 26L, 2));

        mockMvc.perform(get("/notifications")
                .header(TraderOrganisationHeaderFilter.ORGANISATION_ID_HEADER, ORGANISATION_ID))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.content.length()").value(1))
            .andExpect(jsonPath("$.content[0].referenceNumber").value(REFERENCE))
            .andExpect(jsonPath("$.content[0].status").value("SUBMITTED"))
            .andExpect(jsonPath("$.content[0].submittedAt").value("2026-07-14T10:30:15Z"))
            .andExpect(jsonPath("$.page").value(1))
            .andExpect(jsonPath("$.size").value(25))
            .andExpect(jsonPath("$.numberOfElements").value(1))
            .andExpect(jsonPath("$.totalElements").value(26))
            .andExpect(jsonPath("$.totalPages").value(2));
    }

    @Test
    void findDashboardPage_shouldReturn400_whenPageIsBelowOne() throws Exception {
        mockMvc.perform(get("/notifications").param("page", "0")
                .header(TraderOrganisationHeaderFilter.ORGANISATION_ID_HEADER, ORGANISATION_ID))
            .andExpect(status().isBadRequest());

        verify(notificationService, never()).findDashboardPage(anyInt(), any(), any(), anyString());
    }

    @Test
    void findFulfilments_shouldReturn404_whenTheNotificationDoesNotExist() throws Exception {
        when(notificationService.findFulfilmentsView(eq(REFERENCE), eq(ORGANISATION_ID)))
            .thenThrow(new NotFoundException("Cannot find notification with reference number: " + REFERENCE));

        mockMvc.perform(get("/notifications/{referenceNumber}/fulfilments", REFERENCE)
                .header(TraderOrganisationHeaderFilter.ORGANISATION_ID_HEADER, ORGANISATION_ID))
            .andExpect(status().isNotFound())
            .andExpect(jsonPath("$.detail").value(
                "Cannot find notification with reference number: " + REFERENCE));
    }

    @ParameterizedTest
    @MethodSource("traderRoutesRequiringOrganisationHeader")
    void traderRoutes_shouldRejectMissingOrBlankOrganisationHeader(MockHttpServletRequestBuilder request)
        throws Exception {
        mockMvc.perform(request)
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.detail")
                .value("Missing required header Trade-Imports-Organisation-Id"));
        verifyNoInteractions(notificationService);
    }

    @Test
    void traderRoutes_shouldLogOneWarningUnderAFixedMessage_whenTheOrganisationHeaderIsMissing() {
        List<ILoggingEvent> lines = loggedBy(TraderOrganisationHeaderFilter.class, () ->
            mockMvc.perform(get("/notifications")).andExpect(status().isBadRequest()));

        assertOneLineWithFields(
            lines,
            Level.WARN,
            "Refused request",
            Map.of("event.reason", "organisation-header-missing"));
    }

    @Test
    void copy_shouldLogTheReferenceAndTheConcurrencyTokenUnderAFixedMessage() {
        when(notificationService.copyNotification(REFERENCE, 3L, ORGANISATION_ID))
            .thenReturn(new NotificationAggregate());

        List<ILoggingEvent> lines = loggedBy(NotificationController.class, () ->
            mockMvc.perform(post("/notifications/{referenceNumber}/copy", REFERENCE)
                    .queryParam("concurrencyToken", "3")
                    .header(TraderOrganisationHeaderFilter.ORGANISATION_ID_HEADER, ORGANISATION_ID))
                .andExpect(status().isOk()));

        assertOneLineWithFields(
            lines,
            Level.INFO,
            "Notification copy requested",
            Map.of(
                "event.reference", REFERENCE,
                "tenant.message", "expectedConcurrencyToken 3"));
    }

    @ParameterizedTest
    @MethodSource("traderWriteRoutesCarryingAnActor")
    void traderWriteRoutes_shouldLogTheirFieldsWithTheActorsIdAsUserId(
        MockHttpServletRequestBuilder request, String message, Map<String, Object> expectedFields) {
        List<ILoggingEvent> lines = loggedBy(NotificationController.class, () ->
            mockMvc.perform(request.header(TraderOrganisationHeaderFilter.ORGANISATION_ID_HEADER, ORGANISATION_ID))
                .andExpect(status().isOk()));

        assertOneLineWithFields(lines, Level.INFO, message, expectedFields);
    }

    static Stream<Arguments> traderWriteRoutesCarryingAnActor() {
        String actor = "{\"id\":\"user-1\"}";
        String saveBody = "{\"notification\":{},\"actor\":" + actor + "}";
        String replaceBody = "{" + REPLACE_NOTIFICATION_FIELD + ",\"actor\":" + actor + "}";
        Map<String, Object> referenceAndUser = Map.of("event.reference", REFERENCE, "user.id", "user-1");
        return Stream.of(
            Arguments.of(post("/notifications")
                .contentType(MediaType.APPLICATION_JSON)
                .content(saveBody), "Notification save requested", Map.of("user.id", "user-1")),
            Arguments.of(replaceRequest(replaceBody), "Notification replace requested", referenceAndUser),
            Arguments.of(post("/notifications/{referenceNumber}/copy", REFERENCE)
                .param("concurrencyToken", "1")
                .contentType(MediaType.APPLICATION_JSON)
                .content(actor), "Notification copy requested", Map.of(
                    "event.reference", REFERENCE,
                    "tenant.message", "expectedConcurrencyToken 1",
                    "user.id", "user-1")),
            Arguments.of(post("/notifications/{referenceNumber}/submit", REFERENCE)
                .contentType(MediaType.APPLICATION_JSON)
                .content(actor), "Notification submit requested", referenceAndUser),
            Arguments.of(post("/notifications/{referenceNumber}/amend", REFERENCE)
                .contentType(MediaType.APPLICATION_JSON)
                .content(actor), "Notification amend requested", referenceAndUser),
            Arguments.of(post("/notifications/{referenceNumber}/cancel-amend", REFERENCE)
                .contentType(MediaType.APPLICATION_JSON)
                .content(actor), "Notification amendment cancel requested", referenceAndUser),
            Arguments.of(post("/notifications/{referenceNumber}/soft-delete", REFERENCE)
                .contentType(MediaType.APPLICATION_JSON)
                .content(actor), "Notification soft delete requested", referenceAndUser)
        );
    }

    @Test
    void findDashboardPage_shouldLogThePageSortAndReferenceUnderAFixedMessage() {
        List<ILoggingEvent> lines = loggedBy(NotificationController.class, Level.DEBUG, () ->
            mockMvc.perform(get("/notifications")
                    .queryParam("page", "2")
                    .queryParam("sort", "createdAt,asc")
                    .queryParam("referenceNumber", REFERENCE)
                    .header(TraderOrganisationHeaderFilter.ORGANISATION_ID_HEADER, ORGANISATION_ID))
                .andExpect(status().isOk()));

        assertOneLineWithFields(
            lines,
            Level.DEBUG,
            "Dashboard page requested",
            Map.of("tenant.message", "page 2, sort createdAt,asc, referenceNumber " + REFERENCE));
    }

    private static MockHttpServletRequestBuilder replaceRequest(String body) {
        return put("/notifications/{referenceNumber}", REFERENCE)
            .contentType(MediaType.APPLICATION_JSON)
            .content(body);
    }

    @ParameterizedTest
    @MethodSource("traderRoutesLoggingTheReference")
    void traderRoutes_shouldLogTheReferenceUnderAFixedMessage(
        MockHttpServletRequestBuilder request, Level level, String message) {
        List<ILoggingEvent> lines = loggedBy(NotificationController.class, Level.DEBUG, () ->
            mockMvc.perform(request.header(TraderOrganisationHeaderFilter.ORGANISATION_ID_HEADER, ORGANISATION_ID))
                .andExpect(status().isOk()));

        assertOneLineWithFields(lines, level, message, Map.of("event.reference", REFERENCE));
    }

    static Stream<Arguments> traderRoutesLoggingTheReference() {
        String saveBody = "{\"notification\":{\"referenceNumber\":\"" + REFERENCE + "\"}}";
        return Stream.of(
            Arguments.of(post("/notifications")
                .contentType(MediaType.APPLICATION_JSON)
                .content(saveBody), Level.INFO, "Notification save requested"),
            Arguments.of(replaceRequest(REPLACE_BODY), Level.INFO, "Notification replace requested"),
            Arguments.of(post("/notifications/{referenceNumber}/submit", REFERENCE),
                Level.INFO, "Notification submit requested"),
            Arguments.of(post("/notifications/{referenceNumber}/amend", REFERENCE),
                Level.INFO, "Notification amend requested"),
            Arguments.of(post("/notifications/{referenceNumber}/cancel-amend", REFERENCE),
                Level.INFO, "Notification amendment cancel requested"),
            Arguments.of(post("/notifications/{referenceNumber}/soft-delete", REFERENCE),
                Level.INFO, "Notification soft delete requested"),
            Arguments.of(get("/notifications/{referenceNumber}/fulfilments", REFERENCE),
                Level.DEBUG, "Fulfilment view requested")
        );
    }

    static Stream<Arguments> traderRoutesRequiringOrganisationHeader() {
        String createBody = "{\"notification\":{}}";
        return Stream.of(
            Arguments.of(get("/notifications")),
            Arguments.of(get("/notifications").header(
                TraderOrganisationHeaderFilter.ORGANISATION_ID_HEADER, "   ")),
            Arguments.of(post("/notifications")
                .contentType(MediaType.APPLICATION_JSON)
                .content(createBody)),
            Arguments.of(post("/notifications")
                .contentType(MediaType.APPLICATION_JSON)
                .content(createBody)
                .header(TraderOrganisationHeaderFilter.ORGANISATION_ID_HEADER, "   ")),
            Arguments.of(get("/notifications/{referenceNumber}/fulfilments", REFERENCE)),
            Arguments.of(replaceRequest(REPLACE_BODY)),
            Arguments.of(post("/notifications/{referenceNumber}/copy", REFERENCE).param("concurrencyToken", "1")),
            Arguments.of(post("/notifications/{referenceNumber}/submit", REFERENCE)),
            Arguments.of(post("/notifications/{referenceNumber}/amend", REFERENCE)),
            Arguments.of(post("/notifications/{referenceNumber}/cancel-amend", REFERENCE)),
            Arguments.of(post("/notifications/{referenceNumber}/soft-delete", REFERENCE))
        );
    }
}
