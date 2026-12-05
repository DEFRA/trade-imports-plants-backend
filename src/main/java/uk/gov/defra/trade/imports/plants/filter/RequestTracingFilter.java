package uk.gov.defra.trade.imports.plants.filter;

import jakarta.servlet.*;
import jakarta.servlet.http.HttpServletRequest;
import org.slf4j.MDC;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

import java.io.IOException;

/**
 * Servlet filter that populates the MDC with the request's trace ID, method and path for ECS
 * structured logging, and clears it when the request ends.
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
public class RequestTracingFilter implements Filter {

    public static final String TRACE_ID_HEADER_PROPERTY = "${cdp.tracing.header-name}";
    public static final String MDC_TRACE_ID = "trace.id";
    public static final String MDC_URL_PATH = "url.path";

    private static final String MDC_HTTP_METHOD = "http.request.method";

    private final String traceIdHeaderName;

    public RequestTracingFilter(@Value(TRACE_ID_HEADER_PROPERTY) String traceIdHeaderName) {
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
            MDC.put(MDC_HTTP_METHOD, httpRequest.getMethod());
            MDC.put(MDC_URL_PATH, httpRequest.getRequestURI());

            chain.doFilter(request, response);
        } finally {
            MDC.clear();
        }
    }

    private void putTraceIdInMdc(HttpServletRequest request) {
        String traceId = request.getHeader(traceIdHeaderName);
        if (traceId != null && !traceId.isBlank()) {
            MDC.put(MDC_TRACE_ID, traceId);
        }
    }
}
