package uk.gov.defra.trade.imports.plants.filter;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;
import uk.gov.defra.trade.imports.plants.logging.LogFields;

/**
 * Servlet filter that protects privileged endpoints by requiring a shared secret header.
 * Applied to the routes {@link AdminNotificationRoutes#isSecretProtectedRoute} names.
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 1)
@Slf4j
public class AdminSecretFilter extends OncePerRequestFilter {

    public static final String HEADER_NAME = "Trade-Imports-Plants-Admin-Secret";

    @Value("${admin.secret}")
    private String tradeImportsPlantsAdminSecret;

    @Override
    protected void doFilterInternal(HttpServletRequest request,
                                    HttpServletResponse response,
                                    FilterChain filterChain) throws IOException, ServletException {
        String providedSecret = request.getHeader(HEADER_NAME);

        if (tradeImportsPlantsAdminSecret.isBlank()) {
            refuse(response, "admin-secret-not-configured");
            return;
        }
        if (providedSecret == null) {
            refuse(response, "admin-secret-header-absent");
            return;
        }
        if (!MessageDigest.isEqual(
                tradeImportsPlantsAdminSecret.getBytes(StandardCharsets.UTF_8),
                providedSecret.getBytes(StandardCharsets.UTF_8))) {
            refuse(response, "admin-secret-mismatch");
            return;
        }

        filterChain.doFilter(request, response);
    }

    private void refuse(HttpServletResponse response, String reason) {
        log.atWarn().addKeyValue(LogFields.EVENT_REASON, reason).log("Refused privileged request");
        response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return !AdminNotificationRoutes.isSecretProtectedRoute(request);
    }
}
