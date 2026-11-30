package uk.gov.defra.trade.imports.plants.interceptor;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Captor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.slf4j.MDC;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpRequest;
import org.springframework.http.client.ClientHttpRequestExecution;
import org.springframework.http.client.ClientHttpResponse;

import java.io.IOException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.verify;
import static uk.gov.defra.trade.imports.plants.filter.RequestTracingFilter.MDC_TRACE_ID;
import static uk.gov.defra.trade.imports.plants.notification.NotificationController.HEADER_TRACE_ID;

@ExtendWith(MockitoExtension.class)
class TraceIdPropagationInterceptorTest {

  @Mock private HttpRequest request;

  @Mock private ClientHttpRequestExecution execution;

  @Mock private ClientHttpResponse response;

  @Captor private ArgumentCaptor<HttpRequest> requestCaptor;

  @Captor private ArgumentCaptor<byte[]> bodyCaptor;

  private TraceIdPropagationInterceptor interceptor;
  private HttpHeaders headers;

  @BeforeEach
  void setUp() throws IOException {
    interceptor = new TraceIdPropagationInterceptor(HEADER_TRACE_ID);
    headers = new HttpHeaders();
    lenient().when(request.getHeaders()).thenReturn(headers);
    lenient().when(execution.execute(any(HttpRequest.class), any(byte[].class))).thenReturn(response);
  }

  @AfterEach
  void clearMdc() {
    MDC.clear();
  }

  @Test
  void intercept_shouldAddTraceIdHeader_whenMdcContainsTraceId() throws IOException {
    String expectedTraceId = "test-trace-id-12345";
    MDC.put(MDC_TRACE_ID, expectedTraceId);
    byte[] body = new byte[0];

    ClientHttpResponse actualResponse = interceptor.intercept(request, body, execution);

    assertThat(headers.get(HEADER_TRACE_ID)).isNotNull().containsExactly(expectedTraceId);
    verify(execution).execute(request, body);
    assertThat(actualResponse).isSameAs(response);
  }

  @Test
  void intercept_shouldNotAddHeader_whenMdcTraceIdIsNull() throws IOException {
    MDC.remove(MDC_TRACE_ID);
    byte[] body = new byte[0];

    ClientHttpResponse actualResponse = interceptor.intercept(request, body, execution);

    assertThat(headers.get(HEADER_TRACE_ID)).isNull();
    verify(execution).execute(request, body);
    assertThat(actualResponse).isSameAs(response);
  }

  @Test
  void intercept_shouldNotAddHeader_whenMdcTraceIdIsBlank() throws IOException {
    MDC.put(MDC_TRACE_ID, "   ");
    byte[] body = new byte[0];

    ClientHttpResponse actualResponse = interceptor.intercept(request, body, execution);

    assertThat(headers.get(HEADER_TRACE_ID)).isNull();
    verify(execution).execute(request, body);
    assertThat(actualResponse).isSameAs(response);
  }

  @Test
  void intercept_shouldNotAddHeader_whenMdcTraceIdIsEmpty() throws IOException {
    MDC.put(MDC_TRACE_ID, "");
    byte[] body = new byte[0];

    ClientHttpResponse actualResponse = interceptor.intercept(request, body, execution);

    assertThat(headers.get(HEADER_TRACE_ID)).isNull();
    verify(execution).execute(request, body);
    assertThat(actualResponse).isSameAs(response);
  }

  @Test
  void intercept_shouldCallExecution_withCorrectArguments() throws IOException {
    MDC.put(MDC_TRACE_ID, "trace-123");
    byte[] body = "request-body".getBytes();

    interceptor.intercept(request, body, execution);

    verify(execution).execute(requestCaptor.capture(), bodyCaptor.capture());
    assertThat(requestCaptor.getValue()).isSameAs(request);
    assertThat(bodyCaptor.getValue()).isSameAs(body);
  }

  @Test
  void intercept_shouldOverwriteExistingHeader_whenTraceIdExists() throws IOException {
    headers.set(HEADER_TRACE_ID, "old-trace-id");
    String newTraceId = "new-trace-id-67890";
    MDC.put(MDC_TRACE_ID, newTraceId);
    byte[] body = new byte[0];

    interceptor.intercept(request, body, execution);

    assertThat(headers.get(HEADER_TRACE_ID)).containsExactly(newTraceId);
  }
}
