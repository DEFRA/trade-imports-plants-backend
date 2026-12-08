package uk.gov.defra.trade.imports.plants.filter;

import jakarta.servlet.*;
import jakarta.servlet.http.HttpServletRequest;
import org.slf4j.MDC;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

import java.io.IOException;

import static uk.gov.defra.trade.imports.plants.logging.LogFields.HTTP_REQUEST_METHOD;
import static uk.gov.defra.trade.imports.plants.logging.LogFields.TRACE_ID;
import static uk.gov.defra.trade.imports.plants.logging.LogFields.URL_PATH;

/**
 * Servlet filter that populates the MDC with the request's trace ID, method and path for ECS
 * structured logging, and clears it when the request ends.
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
public class RequestTracingFilter implements Filter {

    private final String traceIdHeaderName;

    public RequestTracingFilter(@Value("${cdp.tracing.header-name}") String traceIdHeaderName) {
        this.traceIdHeaderName = traceIdHeaderName;
    }

    @Override
    public void doFilter(ServletRequest request, ServletResponse response, FilterChain chain)
            throws IOException, ServletException {

        if (!(request instanceof HttpServletRequest httpRequest)) {
            chain.doFilter(request, response);
            return;
        }

        try {
            putTraceIdInMdc(httpRequest);
            MDC.put(HTTP_REQUEST_METHOD, httpRequest.getMethod());
            MDC.put(URL_PATH, httpRequest.getRequestURI());

            chain.doFilter(request, response);
        } finally {
            MDC.clear();
        }
    }

    private void putTraceIdInMdc(HttpServletRequest request) {
        String traceId = request.getHeader(traceIdHeaderName);
        if (traceId != null && !traceId.isBlank()) {
            MDC.put(TRACE_ID, traceId);
        }
    }
}
