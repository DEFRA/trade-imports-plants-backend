package uk.gov.defra.trade.imports.plants.configuration;

import java.net.http.HttpClient;
import java.time.Duration;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.web.client.RestTemplateBuilder;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.ClientHttpRequestFactory;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestTemplate;
import uk.gov.defra.trade.imports.plants.interceptor.TraceIdPropagationInterceptor;

/**
 * Builds outbound HTTP clients on a JDK {@link HttpClient} that connects through the outbound
 * proxy, with trace id propagation.
 */
@Configuration
@Slf4j
public class RestClientConfig {

  private final ClientHttpRequestFactory customRequestFactory;
  private final TraceIdPropagationInterceptor traceIdInterceptor;

  public RestClientConfig(TraceIdPropagationInterceptor traceIdInterceptor, ProxyConfig proxyConfig) {
    HttpClient httpClient = HttpClient.newBuilder()
        .proxy(proxyConfig.proxySelector())
        .connectTimeout(Duration.ofSeconds(10))
        .build();
    JdkClientHttpRequestFactory factory = new JdkClientHttpRequestFactory(httpClient);
    factory.setReadTimeout(Duration.ofSeconds(30));

    this.customRequestFactory = factory;
    this.traceIdInterceptor = traceIdInterceptor;
    log.info("HTTP clients configured with the outbound proxy and trace ID propagation");
  }

  /** A RestClient.Builder on the proxied JDK client and the trace id interceptor. */
  @Bean
  public RestClient.Builder restClientBuilder() {
    return RestClient.builder()
        .requestFactory(customRequestFactory)
        .requestInterceptor(traceIdInterceptor);
  }

  /** A RestClient built from {@link #restClientBuilder()}. */
  @Bean
  public RestClient restClient(RestClient.Builder builder) {
    return builder.build();
  }

  /** A RestTemplateBuilder on the proxied JDK client and the trace id interceptor. */
  @Bean
  public RestTemplateBuilder restTemplateBuilder() {
    return new RestTemplateBuilder()
        .requestFactory(() -> customRequestFactory)
        .interceptors(traceIdInterceptor);
  }

  /** A RestTemplate built from {@link #restTemplateBuilder()}. */
  @Bean
  public RestTemplate restTemplate(RestTemplateBuilder builder) {
    return builder.build();
  }
}
