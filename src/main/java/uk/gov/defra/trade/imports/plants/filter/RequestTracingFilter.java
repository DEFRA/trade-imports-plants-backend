package uk.gov.defra.trade.imports.plants.filter;

import jakarta.servlet.*;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.extern.slf4j.Slf4j;
import org.slf4j.MDC;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

import java.io.IOException;

import static uk.gov.defra.trade.imports.plants.logging.LogFields.HTTP_REQUEST_METHOD;
import static uk.gov.defra.trade.imports.plants.logging.LogFields.HTTP_RESPONSE_STATUS_CODE;
import static uk.gov.defra.trade.imports.plants.logging.LogFields.TRACE_ID;
import static uk.gov.defra.trade.imports.plants.logging.LogFields.URL_PATH;

@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
@Slf4j
public class RequestTracingFilter implements Filter {

    public static final String TRACE_ID_HEADER_PROPERTY = "${cdp.tracing.header-name}";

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
            MDC.put(HTTP_REQUEST_METHOD, httpRequest.getMethod());
            MDC.put(URL_PATH, httpRequest.getRequestURI());

            chain.doFilter(request, response);

            if (response instanceof HttpServletResponse httpResponse) {
                log.atDebug()
                    .addKeyValue(HTTP_RESPONSE_STATUS_CODE, httpResponse.getStatus())
                    .log("Response sent");
            }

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
