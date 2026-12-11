package uk.gov.defra.trade.imports.plants.interceptor;

import static uk.gov.defra.trade.imports.plants.filter.RequestTracingFilter.TRACE_ID_HEADER_PROPERTY;
import static uk.gov.defra.trade.imports.plants.logging.LogFields.TRACE_ID;

import java.io.IOException;
import org.slf4j.MDC;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpRequest;
import org.springframework.http.client.ClientHttpRequestExecution;
import org.springframework.http.client.ClientHttpRequestInterceptor;
import org.springframework.http.client.ClientHttpResponse;
import org.springframework.stereotype.Component;

@Component
public class TraceIdPropagationInterceptor implements ClientHttpRequestInterceptor {

  private final String traceIdHeaderName;

  public TraceIdPropagationInterceptor(@Value(TRACE_ID_HEADER_PROPERTY) String traceIdHeaderName) {
      this.traceIdHeaderName = traceIdHeaderName;
  }
  
  @Override
  public ClientHttpResponse intercept(
      HttpRequest request, byte[] body, ClientHttpRequestExecution execution) throws IOException {
    String traceId = MDC.get(TRACE_ID);
    if (traceId != null && !traceId.isBlank()) {
      request.getHeaders().set(traceIdHeaderName, traceId);
    }
    return execution.execute(request, body);
  }
}
