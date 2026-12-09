package uk.gov.defra.trade.imports.plants.notification;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static uk.gov.defra.trade.imports.plants.testsupport.CapturedLogs.assertOneLine;
import static uk.gov.defra.trade.imports.plants.testsupport.CapturedLogs.assertOnlyRefusalLogged;
import static uk.gov.defra.trade.imports.plants.testsupport.CapturedLogs.keyValues;
import static uk.gov.defra.trade.imports.plants.testsupport.CapturedLogs.loggedBy;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.spi.ILoggingEvent;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import uk.gov.defra.trade.imports.plants.exceptions.GlobalExceptionHandler;
import uk.gov.defra.trade.imports.plants.exceptions.NotFoundException;
import uk.gov.defra.trade.imports.plants.filter.AdminSecretFilter;
import uk.gov.defra.trade.imports.plants.filter.TraderOrganisationHeaderFilter;

@WebMvcTest(controllers = AdminNotificationController.class)
@Import({GlobalExceptionHandler.class, TraderOrganisationHeaderFilter.class})
@TestPropertySource(properties = "admin.secret=test-admin-secret")
class AdminNotificationControllerTest {

    private static final String ADMIN_SECRET = "test-admin-secret";
    private static final String REFERENCE = "GBN-HRP-26-ABC123";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @MockitoBean
    private NotificationService notificationService;

    @Test
    void findAllReferenceNumbers_shouldReturnThePaginationEnvelope() throws Exception {
        when(notificationService.findAllReferenceNumbers(0))
            .thenReturn(new ReferenceNumberPageResponse(List.of(REFERENCE), 0, 50, 1, 51L, 2));

        mockMvc.perform(get("/notifications/reference-numbers"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.content[0]").value(REFERENCE))
            .andExpect(jsonPath("$.page").value(0))
            .andExpect(jsonPath("$.size").value(50))
            .andExpect(jsonPath("$.numberOfElements").value(1))
            .andExpect(jsonPath("$.totalElements").value(51))
            .andExpect(jsonPath("$.totalPages").value(2));
    }

    @Test
    void findAllReferenceNumbers_shouldNotRequireTheAdminSecret() throws Exception {
        when(notificationService.findAllReferenceNumbers(0))
            .thenReturn(new ReferenceNumberPageResponse(List.of(), 0, 50, 0, 0L, 0));

        mockMvc.perform(get("/notifications/reference-numbers"))
            .andExpect(status().isOk());

        verify(notificationService).findAllReferenceNumbers(0);
    }

    @Test
    void delete_shouldReturn204_whenEveryReferenceExists() throws Exception {
        mockMvc.perform(delete("/notifications")
                .contentType(MediaType.APPLICATION_JSON)
                .header(AdminSecretFilter.HEADER_NAME, ADMIN_SECRET)
                .header(NotificationController.HEADER_TRACE_ID, "trace-1")
                .header(NotificationController.HEADER_USER_ID, "user-1")
                .content(objectMapper.writeValueAsString(List.of(REFERENCE))))
            .andExpect(status().isNoContent());

        verify(notificationService).deleteByReferenceNumbers(
            List.of(REFERENCE), new AuditContext("trace-1", "user-1"));
    }

    @Test
    void delete_shouldLogTheReferenceNumbersAndTheUserWhoAsked() throws Exception {
        List<ILoggingEvent> lines = loggedBy(AdminNotificationController.class, () ->
            mockMvc.perform(delete("/notifications")
                    .contentType(MediaType.APPLICATION_JSON)
                    .header(AdminSecretFilter.HEADER_NAME, ADMIN_SECRET)
                    .header(NotificationController.HEADER_TRACE_ID, "trace-1")
                    .header(NotificationController.HEADER_USER_ID, "user-1")
                    .content(objectMapper.writeValueAsString(List.of(REFERENCE))))
                .andExpect(status().isNoContent()));

        ILoggingEvent line = assertOneLine(lines, Level.INFO, "Delete of notifications requested");
        assertThat(keyValues(line))
            .containsOnlyKeys("tenant.message", "user.id")
            .containsEntry("tenant.message", "referenceNumbers " + REFERENCE)
            .containsEntry("user.id", "user-1");
    }

    @Test
    void delete_shouldReturn400_whenTheReferenceListIsNull() throws Exception {
        mockMvc.perform(delete("/notifications")
                .contentType(MediaType.APPLICATION_JSON)
                .header(AdminSecretFilter.HEADER_NAME, ADMIN_SECRET)
                .header(NotificationController.HEADER_TRACE_ID, "trace-1")
                .header(NotificationController.HEADER_USER_ID, "user-1")
                .content("null"))
            .andExpect(status().isBadRequest());

        verify(notificationService, never()).deleteByReferenceNumbers(anyList(), any());
    }

    @Test
    void delete_shouldReturn400_whenTheReferenceListIsEmpty() throws Exception {
        mockMvc.perform(delete("/notifications")
                .contentType(MediaType.APPLICATION_JSON)
                .header(AdminSecretFilter.HEADER_NAME, ADMIN_SECRET)
                .header(NotificationController.HEADER_TRACE_ID, "trace-1")
                .header(NotificationController.HEADER_USER_ID, "user-1")
                .content("[]"))
            .andExpect(status().isBadRequest());

        verify(notificationService, never()).deleteByReferenceNumbers(anyList(), any());
    }

    @Test
    void delete_shouldReturn404_whenAReferenceIsMissing() throws Exception {
        doThrow(new NotFoundException("Cannot find notifications with reference numbers: " + REFERENCE))
            .when(notificationService).deleteByReferenceNumbers(anyList(), any());

        mockMvc.perform(delete("/notifications")
                .contentType(MediaType.APPLICATION_JSON)
                .header(AdminSecretFilter.HEADER_NAME, ADMIN_SECRET)
                .header(NotificationController.HEADER_TRACE_ID, "trace-1")
                .header(NotificationController.HEADER_USER_ID, "user-1")
                .content(objectMapper.writeValueAsString(List.of(REFERENCE))))
            .andExpect(status().isNotFound());
    }

    @Test
    void delete_shouldReturn400_whenTheUserIdHeaderIsMissing() throws Exception {
        mockMvc.perform(delete("/notifications")
                .contentType(MediaType.APPLICATION_JSON)
                .header(AdminSecretFilter.HEADER_NAME, ADMIN_SECRET)
                .header(NotificationController.HEADER_TRACE_ID, "trace-1")
                .content(objectMapper.writeValueAsString(List.of(REFERENCE))))
            .andExpect(status().isBadRequest());

        verify(notificationService, never()).deleteByReferenceNumbers(anyList(), any());
    }

    @Test
    void deleteAll_shouldAnswerWithHowManyWereDeleted() throws Exception {
        when(notificationService.deleteAll(new AuditContext("trace-1", "user-1"))).thenReturn(4231);

        mockMvc.perform(delete("/notifications/all")
                .header(AdminSecretFilter.HEADER_NAME, ADMIN_SECRET)
                .header(NotificationController.HEADER_TRACE_ID, "trace-1")
                .header(NotificationController.HEADER_USER_ID, "user-1"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.notificationsDeleted").value(4231));

        verify(notificationService).deleteAll(new AuditContext("trace-1", "user-1"));
    }

    @Test
    void deleteAll_shouldLogTheUserWhoAsked() throws Exception {
        when(notificationService.deleteAll(new AuditContext("trace-1", "user-1"))).thenReturn(4231);

        List<ILoggingEvent> lines = loggedBy(AdminNotificationController.class, () ->
            mockMvc.perform(delete("/notifications/all")
                    .header(AdminSecretFilter.HEADER_NAME, ADMIN_SECRET)
                    .header(NotificationController.HEADER_TRACE_ID, "trace-1")
                    .header(NotificationController.HEADER_USER_ID, "user-1"))
                .andExpect(status().isOk()));

        ILoggingEvent line = assertOneLine(lines, Level.INFO, "Delete of all notifications requested");
        assertThat(keyValues(line)).containsOnlyKeys("user.id").containsEntry("user.id", "user-1");
    }

    @Test
    void deleteAll_shouldAnswerWithZero_whenThereWasNothingToDelete() throws Exception {
        when(notificationService.deleteAll(any())).thenReturn(0);

        mockMvc.perform(delete("/notifications/all")
                .header(AdminSecretFilter.HEADER_NAME, ADMIN_SECRET)
                .header(NotificationController.HEADER_TRACE_ID, "trace-1")
                .header(NotificationController.HEADER_USER_ID, "user-1"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.notificationsDeleted").value(0));
    }

    @Test
    void deleteAll_shouldReturn400_whenTheUserIdHeaderIsMissing() throws Exception {
        mockMvc.perform(delete("/notifications/all")
                .header(AdminSecretFilter.HEADER_NAME, ADMIN_SECRET)
                .header(NotificationController.HEADER_TRACE_ID, "trace-1"))
            .andExpect(status().isBadRequest());

        verifyNoInteractions(notificationService);
    }

    @ParameterizedTest
    @MethodSource("destructiveRoutes")
    void destructiveRoutes_shouldReturn401AndLogTheRefusal_whenTheAdminSecretIsMissing(
        MockHttpServletRequestBuilder request) {
        assertOnlyRefusalLogged(AdminSecretFilter.class, () ->
            mockMvc.perform(request).andExpect(status().isUnauthorized()),
            "admin-secret-header-absent");
        verifyNoInteractions(notificationService);
    }

    @ParameterizedTest
    @MethodSource("destructiveRoutes")
    void destructiveRoutes_shouldReturn401AndLogTheRefusal_whenTheAdminSecretDoesNotMatch(
        MockHttpServletRequestBuilder request) {
        assertOnlyRefusalLogged(AdminSecretFilter.class, () ->
            mockMvc.perform(request.header(AdminSecretFilter.HEADER_NAME, "not-the-secret"))
                .andExpect(status().isUnauthorized()),
            "admin-secret-mismatch");
        verifyNoInteractions(notificationService);
    }

    @ParameterizedTest
    @MethodSource("adminRoutes")
    void adminRoutes_shouldNotRequireTheOrganisationHeader(MockHttpServletRequestBuilder request)
        throws Exception {
        mockMvc.perform(request.header(AdminSecretFilter.HEADER_NAME, ADMIN_SECRET))
            .andExpect(status().is2xxSuccessful());
    }

    static Stream<Arguments> destructiveRoutes() {
        return Stream.of(
            Arguments.of(delete("/notifications")
                .contentType(MediaType.APPLICATION_JSON)
                .header(NotificationController.HEADER_TRACE_ID, "trace-1")
                .header(NotificationController.HEADER_USER_ID, "user-1")
                .content("[\"" + REFERENCE + "\"]")),
            Arguments.of(delete("/notifications/all")
                .header(NotificationController.HEADER_TRACE_ID, "trace-1")
                .header(NotificationController.HEADER_USER_ID, "user-1"))
        );
    }

    static Stream<Arguments> adminRoutes() {
        return Stream.of(
            Arguments.of(get("/notifications/reference-numbers")),
            Arguments.of(delete("/notifications")
                .contentType(MediaType.APPLICATION_JSON)
                .header(NotificationController.HEADER_TRACE_ID, "trace-1")
                .header(NotificationController.HEADER_USER_ID, "user-1")
                .content("[\"" + REFERENCE + "\"]")),
            Arguments.of(delete("/notifications/all")
                .header(NotificationController.HEADER_TRACE_ID, "trace-1")
                .header(NotificationController.HEADER_USER_ID, "user-1"))
        );
    }
}
