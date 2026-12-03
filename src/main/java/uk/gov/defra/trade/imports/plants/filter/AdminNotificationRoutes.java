package uk.gov.defra.trade.imports.plants.filter;

import jakarta.servlet.http.HttpServletRequest;

/**
 * Classifies a request as an admin notification route, and as one carrying the shared secret.
 */
public final class AdminNotificationRoutes {

    private static final String NOTIFICATIONS = "/notifications";
    private static final String REFERENCE_NUMBERS = "/notifications/reference-numbers";

    private AdminNotificationRoutes() {
    }

    public static boolean isAdminNotificationRoute(HttpServletRequest request) {
        return isSecretProtectedRoute(request) || isReferenceNumberListing(request);
    }

    /**
     * Every {@code DELETE} under {@code /notifications}, matched by prefix.
     */
    public static boolean isSecretProtectedRoute(HttpServletRequest request) {
        return "DELETE".equalsIgnoreCase(request.getMethod())
            && pathWithinApplication(request).startsWith(NOTIFICATIONS);
    }

    private static boolean isReferenceNumberListing(HttpServletRequest request) {
        return "GET".equalsIgnoreCase(request.getMethod())
            && REFERENCE_NUMBERS.equals(pathWithinApplication(request));
    }

    static String pathWithinApplication(HttpServletRequest request) {
        String servletPath = request.getServletPath();
        if (servletPath != null && !servletPath.isEmpty()) {
            return servletPath;
        }
        String uri = request.getRequestURI();
        String contextPath = request.getContextPath();
        if (contextPath != null && !contextPath.isEmpty() && uri.startsWith(contextPath)) {
            return uri.substring(contextPath.length());
        }
        return uri != null ? uri : "";
    }
}
