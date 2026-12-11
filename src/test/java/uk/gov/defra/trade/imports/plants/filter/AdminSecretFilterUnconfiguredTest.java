package uk.gov.defra.trade.imports.plants.filter;

import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static uk.gov.defra.trade.imports.plants.filter.AdminSecretFilterRefusal.assertOnlyRefusalLogged;
import static uk.gov.defra.trade.imports.plants.testsupport.AdminRequests.deleteAllNotifications;
import static uk.gov.defra.trade.imports.plants.testsupport.TraceHeaderTestSupport.TRACE_ID_HEADER;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import uk.gov.defra.trade.imports.plants.notification.AdminNotificationController;
import uk.gov.defra.trade.imports.plants.notification.NotificationService;

@WebMvcTest(controllers = AdminNotificationController.class)
@TestPropertySource(properties = "admin.secret=")
class AdminSecretFilterUnconfiguredTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private NotificationService notificationService;

    @Test
    void deleteAll_shouldReturn401_whenTheServiceHasNoAdminSecretConfigured() throws Exception {
        mockMvc.perform(deleteAllNotifications(TRACE_ID_HEADER)
                .header(AdminSecretFilter.HEADER_NAME, "any-secret-at-all"))
            .andExpect(status().isUnauthorized());

        verifyNoInteractions(notificationService);
    }

    @Test
    void deleteAll_shouldReturn401_whenTheServiceHasNoAdminSecretAndNoneIsOffered() throws Exception {
        mockMvc.perform(deleteAllNotifications(TRACE_ID_HEADER))
            .andExpect(status().isUnauthorized());

        verifyNoInteractions(notificationService);
    }

    @Test
    void deleteAll_shouldLogTheRefusalUnderAFixedMessageWithItsReasonInEventReason() {
        assertOnlyRefusalLogged(AdminSecretFilter.class, () ->
            mockMvc.perform(deleteAllNotifications(TRACE_ID_HEADER))
                .andExpect(status().isUnauthorized()),
            "admin-secret-not-configured");
    }
}
