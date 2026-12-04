package uk.gov.defra.trade.imports.plants.filter;

import static org.assertj.core.api.Assertions.assertThat;

import jakarta.servlet.http.HttpServletRequest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.mock.web.MockHttpServletRequest;

class AdminNotificationRoutesTest {

    @ParameterizedTest
    @CsvSource({
        "DELETE, /notifications",
        "DELETE, /notifications/all",
        "GET,    /notifications/reference-numbers"
    })
    void isAdminNotificationRoute_shouldHoldForEveryRouteTheAdministrationServiceCalls(
        String method, String path) {
        assertThat(AdminNotificationRoutes.isAdminNotificationRoute(request(method, path))).isTrue();
    }

    @ParameterizedTest
    @CsvSource({
        "GET,  /notifications",
        "POST, /notifications",
        "GET,  /notifications/GBN-HRP-26-ABC123/fulfilments",
        "POST, /notifications/GBN-HRP-26-ABC123/soft-delete",
        "GET,  /actuator/health"
    })
    void isAdminNotificationRoute_shouldNotHoldForATraderRoute(String method, String path) {
        assertThat(AdminNotificationRoutes.isAdminNotificationRoute(request(method, path))).isFalse();
    }

    @ParameterizedTest
    @CsvSource({
        "/notifications",
        "/notifications/all",
        "/notifications/anything-added-later"
    })
    void isSecretProtectedRoute_shouldHoldForEveryDeleteUnderNotifications(String path) {
        assertThat(AdminNotificationRoutes.isSecretProtectedRoute(request("DELETE", path))).isTrue();
    }

    @ParameterizedTest
    @CsvSource({
        "GET,  /notifications/reference-numbers",
        "GET,  /notifications",
        "POST, /notifications",
        "DELETE, /actuator/health"
    })
    void isSecretProtectedRoute_shouldNotHoldWithoutBothTheMethodAndThePath(String method, String path) {
        assertThat(AdminNotificationRoutes.isSecretProtectedRoute(request(method, path))).isFalse();
    }

    @Test
    void pathWithinApplication_shouldUseTheServletPath_whenTheContainerSetsOne() {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/notifications");
        request.setServletPath("/notifications");
        request.setContextPath("/ignored");

        assertThat(AdminNotificationRoutes.pathWithinApplication(request)).isEqualTo("/notifications");
    }

    @Test
    void pathWithinApplication_shouldDropTheContextPath_whenThereIsNoServletPath() {
        MockHttpServletRequest request = new MockHttpServletRequest("DELETE", "/plants/notifications/all");
        request.setServletPath("");
        request.setContextPath("/plants");

        assertThat(AdminNotificationRoutes.pathWithinApplication(request)).isEqualTo("/notifications/all");
    }

    @Test
    void pathWithinApplication_shouldUseTheWholeUri_whenThereIsNeitherServletPathNorContextPath() {
        MockHttpServletRequest request = new MockHttpServletRequest("DELETE", "/notifications/all");
        request.setServletPath("");
        request.setContextPath("");

        assertThat(AdminNotificationRoutes.pathWithinApplication(request)).isEqualTo("/notifications/all");
    }

    @Test
    void pathWithinApplication_shouldUseTheWholeUri_whenTheContextPathIsNotAPrefixOfIt() {
        MockHttpServletRequest request = new MockHttpServletRequest("DELETE", "/notifications/all");
        request.setServletPath("");
        request.setContextPath("/somewhere-else");

        assertThat(AdminNotificationRoutes.pathWithinApplication(request)).isEqualTo("/notifications/all");
    }

    @Test
    void aDeleteUnderAContextPath_shouldStillBeSecretProtected() {
        MockHttpServletRequest request = new MockHttpServletRequest("DELETE", "/plants/notifications/all");
        request.setServletPath("");
        request.setContextPath("/plants");

        assertThat(AdminNotificationRoutes.isSecretProtectedRoute(request)).isTrue();
    }

    private static HttpServletRequest request(String method, String path) {
        MockHttpServletRequest request = new MockHttpServletRequest(method.trim(), path.trim());
        request.setServletPath(path.trim());
        return request;
    }
}
