package uk.gov.defra.trade.imports.plants.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import java.util.List;
import java.util.stream.IntStream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import uk.gov.defra.trade.imports.plants.audit.Action;
import uk.gov.defra.trade.imports.plants.audit.AuditRepository;
import uk.gov.defra.trade.imports.plants.audit.Result;
import uk.gov.defra.trade.imports.plants.filter.AdminSecretFilter;
import uk.gov.defra.trade.imports.plants.notification.NotificationAggregate;
import uk.gov.defra.trade.imports.plants.notification.NotificationController;
import uk.gov.defra.trade.imports.plants.notification.NotificationRepository;
import uk.gov.defra.trade.imports.plants.notification.NotificationStatus;
import uk.gov.defra.trade.imports.plants.testsupport.TraderOrganisationTestSupport;

class AdminNotificationIT extends IntegrationBase {

    private static final String ORGANISATION_ID = TraderOrganisationTestSupport.ORGANISATION_ID;
    private static final String TRACE_ID = "admin-notification-it";
    private static final String ADMIN_SECRET = "test-admin-secret";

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
    void delete_shouldRemoveTheNotificationAndWriteASuccessAuditRecord() throws Exception {
        NotificationAggregate created = createNewNotification(TRACE_ID);

        mockMvc.perform(delete("/notifications")
                .contentType(MediaType.APPLICATION_JSON)
                .header(AdminSecretFilter.HEADER_NAME, ADMIN_SECRET)
                .header(NotificationController.HEADER_TRACE_ID, "trace-1")
                .header(NotificationController.HEADER_USER_ID, "user-1")
                .content(objectMapper.writeValueAsString(List.of(created.getReferenceNumber()))))
            .andExpect(status().isNoContent());

        assertThat(notificationRepository.findByReferenceNumberAndOrganisationId(created.getReferenceNumber(), ORGANISATION_ID))
            .isEmpty();
        assertThat(auditRepository.findAll())
            .singleElement()
            .satisfies(audit -> {
                assertThat(audit.getResult()).isEqualTo(Result.SUCCESS);
                assertThat(audit.getUserId()).isEqualTo("user-1");
                assertThat(audit.getNotificationReferenceNumbers())
                    .containsExactly(created.getReferenceNumber());
            });
    }

    @Test
    void delete_shouldDeleteNothingAndAuditFailure_whenAReferenceIsMissing() throws Exception {
        NotificationAggregate created = createNewNotification(TRACE_ID);

        mockMvc.perform(delete("/notifications")
                .contentType(MediaType.APPLICATION_JSON)
                .header(AdminSecretFilter.HEADER_NAME, ADMIN_SECRET)
                .header(NotificationController.HEADER_TRACE_ID, "trace-1")
                .header(NotificationController.HEADER_USER_ID, "user-1")
                .content(objectMapper.writeValueAsString(
                    List.of(created.getReferenceNumber(), "26-MSSNG1"))))
            .andExpect(status().isNotFound());

        assertThat(notificationRepository.findByReferenceNumberAndOrganisationId(created.getReferenceNumber(), ORGANISATION_ID))
            .isPresent();
        assertThat(auditRepository.findAll())
            .singleElement()
            .satisfies(audit -> assertThat(audit.getResult()).isEqualTo(Result.FAILURE));
    }

    @Test
    void referenceNumbers_shouldBeListedWithNoAdminSecretHeader() throws Exception {
        NotificationAggregate created = createNewNotification(TRACE_ID);

        mockMvc.perform(get("/notifications/reference-numbers"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.content[0]").value(created.getReferenceNumber()));
    }

    @Test
    void delete_shouldReturn401AndKeepTheNotification_whenTheAdminSecretHeaderIsMissing() throws Exception {
        NotificationAggregate created = createNewNotification(TRACE_ID);

        mockMvc.perform(delete("/notifications")
                .contentType(MediaType.APPLICATION_JSON)
                .header(NotificationController.HEADER_TRACE_ID, "trace-1")
                .header(NotificationController.HEADER_USER_ID, "user-1")
                .content(objectMapper.writeValueAsString(List.of(created.getReferenceNumber()))))
            .andExpect(status().isUnauthorized());

        assertThat(notificationRepository.findByReferenceNumberAndOrganisationId(
            created.getReferenceNumber(), ORGANISATION_ID)).isPresent();
        assertThat(auditRepository.findAll()).isEmpty();
    }

    @Test
    void delete_shouldReturn401AndKeepTheNotification_whenTheAdminSecretHeaderIsWrong() throws Exception {
        NotificationAggregate created = createNewNotification(TRACE_ID);

        mockMvc.perform(delete("/notifications")
                .contentType(MediaType.APPLICATION_JSON)
                .header(AdminSecretFilter.HEADER_NAME, "wrong-secret")
                .header(NotificationController.HEADER_TRACE_ID, "trace-1")
                .header(NotificationController.HEADER_USER_ID, "user-1")
                .content(objectMapper.writeValueAsString(List.of(created.getReferenceNumber()))))
            .andExpect(status().isUnauthorized());

        assertThat(notificationRepository.findByReferenceNumberAndOrganisationId(
            created.getReferenceNumber(), ORGANISATION_ID)).isPresent();
        assertThat(auditRepository.findAll()).isEmpty();
    }

    @Test
    void deleteAll_shouldRemoveEveryNotificationAndAuditTheCount() throws Exception {
        createNewNotification(TRACE_ID);
        createNewNotification(TRACE_ID);

        mockMvc.perform(delete("/notifications/all")
                .header(AdminSecretFilter.HEADER_NAME, ADMIN_SECRET)
                .header(NotificationController.HEADER_TRACE_ID, "trace-1")
                .header(NotificationController.HEADER_USER_ID, "user-1"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.notificationsDeleted").value(2));

        assertThat(notificationRepository.count()).isZero();
        assertThat(auditRepository.findAll())
            .singleElement()
            .satisfies(audit -> {
                assertThat(audit.getAction()).isEqualTo(Action.DELETE_ALL_NOTIFICATIONS);
                assertThat(audit.getResult()).isEqualTo(Result.SUCCESS);
                assertThat(audit.getNumberOfNotifications()).isEqualTo(2);
                assertThat(audit.getNotificationReferenceNumbers()).isNull();
                assertThat(audit.getTraceId()).isEqualTo("trace-1");
                assertThat(audit.getUserId()).isEqualTo("user-1");
            });
    }

    @Test
    void deleteAll_shouldRemoveEveryNotification_whenThereIsMoreThanOnePageOfThem() throws Exception {
        int moreThanOnePage = 51;
        notificationRepository.saveAll(IntStream.rangeClosed(1, moreThanOnePage)
            .mapToObj(AdminNotificationIT::storedNotification)
            .toList());

        mockMvc.perform(delete("/notifications/all")
                .header(AdminSecretFilter.HEADER_NAME, ADMIN_SECRET)
                .header(NotificationController.HEADER_TRACE_ID, "trace-1")
                .header(NotificationController.HEADER_USER_ID, "user-1"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.notificationsDeleted").value(moreThanOnePage));

        assertThat(notificationRepository.count()).isZero();
    }

    @Test
    void deleteAll_shouldAnswerWithZero_whenThereIsNothingToDelete() throws Exception {
        mockMvc.perform(delete("/notifications/all")
                .header(AdminSecretFilter.HEADER_NAME, ADMIN_SECRET)
                .header(NotificationController.HEADER_TRACE_ID, "trace-1")
                .header(NotificationController.HEADER_USER_ID, "user-1"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.notificationsDeleted").value(0));
    }

    @Test
    void deleteAll_shouldReturn401AndKeepTheNotifications_whenTheAdminSecretHeaderIsMissing() throws Exception {
        NotificationAggregate created = createNewNotification(TRACE_ID);

        mockMvc.perform(delete("/notifications/all")
                .header(NotificationController.HEADER_TRACE_ID, "trace-1")
                .header(NotificationController.HEADER_USER_ID, "user-1"))
            .andExpect(status().isUnauthorized());

        assertThat(notificationRepository.findByReferenceNumberAndOrganisationId(
            created.getReferenceNumber(), ORGANISATION_ID)).isPresent();
        assertThat(auditRepository.findAll()).isEmpty();
    }

    @Test
    void deleteAll_shouldReturn401AndKeepTheNotifications_whenTheAdminSecretHeaderIsWrong() throws Exception {
        NotificationAggregate created = createNewNotification(TRACE_ID);

        mockMvc.perform(delete("/notifications/all")
                .header(AdminSecretFilter.HEADER_NAME, "wrong-secret")
                .header(NotificationController.HEADER_TRACE_ID, "trace-1")
                .header(NotificationController.HEADER_USER_ID, "user-1"))
            .andExpect(status().isUnauthorized());

        assertThat(notificationRepository.findByReferenceNumberAndOrganisationId(
            created.getReferenceNumber(), ORGANISATION_ID)).isPresent();
        assertThat(auditRepository.findAll()).isEmpty();
    }

    private static NotificationAggregate storedNotification(int sequence) {
        return NotificationAggregate.builder()
            .referenceNumber("GBN-HRP-26-%06d".formatted(sequence))
            .organisationId(ORGANISATION_ID)
            .status(NotificationStatus.DRAFT)
            .created(Instant.parse("2026-07-14T10:30:15Z"))
            .build();
    }
}
