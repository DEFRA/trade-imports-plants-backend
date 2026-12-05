package uk.gov.defra.trade.imports.plants.filter;

import static uk.gov.defra.trade.imports.plants.filter.AdminNotificationRoutes.pathWithinApplication;

import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.net.URI;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.slf4j.MDC;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;
import uk.gov.defra.trade.imports.plants.exceptions.ProblemDetailsFactory;
import uk.gov.defra.trade.imports.plants.logging.LogFields;

/**
 * Trader-facing notification routes require {@code Trade-Imports-Organisation-Id}.
 * The routes {@link AdminNotificationRoutes#isAdminNotificationRoute} names are excluded,
 * because an admin caller acts across organisations rather than within one.
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 2)
@Slf4j
@RequiredArgsConstructor
public class TraderOrganisationHeaderFilter extends OncePerRequestFilter {

    public static final String ORGANISATION_ID_HEADER = "Trade-Imports-Organisation-Id";
    private static final String MDC_TENANT_ID = "tenant.id";
    private static final URI TYPE_BAD_REQUEST =
        URI.create("https://api.cdp.defra.cloud/problems/bad-request");

    private final ObjectMapper objectMapper;

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        if (AdminNotificationRoutes.isAdminNotificationRoute(request)) {
            return true;
        }
        return !pathWithinApplication(request).startsWith("/notifications");
    }

    @Override
    protected void doFilterInternal(
        HttpServletRequest request, HttpServletResponse response, FilterChain chain)
        throws ServletException, IOException {

        String organisationId = request.getHeader(ORGANISATION_ID_HEADER);
        if (organisationId == null || organisationId.isBlank()) {
            rejectMissingHeader(response);
            return;
        }

        try {
            MDC.put(MDC_TENANT_ID, organisationId);
            chain.doFilter(request, response);
        } finally {
            MDC.remove(MDC_TENANT_ID);
        }
    }

    private void rejectMissingHeader(HttpServletResponse response) throws IOException {
        log.atWarn()
            .addKeyValue(LogFields.EVENT_REASON, "organisation-header-missing")
            .log("Refused request");
        String detail = "Missing required header " + ORGANISATION_ID_HEADER;
        ProblemDetail problem = ProblemDetailsFactory.problemDetail(
            HttpStatus.BAD_REQUEST, TYPE_BAD_REQUEST, "Bad Request", detail);
        response.setStatus(HttpStatus.BAD_REQUEST.value());
        response.setContentType(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
        response.getOutputStream().write(objectMapper.writeValueAsBytes(problem));
    }

}
