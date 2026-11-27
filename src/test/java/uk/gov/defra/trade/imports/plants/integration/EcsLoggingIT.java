package uk.gov.defra.trade.imports.plants.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static uk.gov.defra.trade.imports.plants.filter.RequestTracingFilter.MDC_TRACE_ID;
import static uk.gov.defra.trade.imports.plants.testsupport.CapturedConsole.captureSystemOut;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import uk.gov.defra.trade.imports.plants.testsupport.CapturedConsole;

class EcsLoggingIT extends IntegrationBase {

  @Test
  void requestLogging_shouldProduceEcsJsonFormat() throws Exception {
    CapturedConsole console = captureSystemOut();
    try (console) {
      mockMvc.perform(get("/actuator/info").header("x-cdp-request-id", "test-trace-123"))
          .andExpect(status().isNotFound());
    }

    JsonNode logJson = requestLogLine(console);

    assertThat(logJson.has("@timestamp")).isTrue();
    assertThat(logJson.has("log.level")).isTrue();
    assertThat(logJson.has("message")).isTrue();
    assertThat(logJson.get(MDC_TRACE_ID).asText()).isEqualTo("test-trace-123");
    assertThat(logJson.get("http.request.method").asText()).isEqualTo("GET");
    assertThat(logJson.get("url.full").asText()).contains("/actuator/info");
    assertThat(logJson.has("service.name")).isTrue();
    assertThat(logJson.has("service.version")).isTrue();
  }

  @Test
  void healthEndpoint_shouldBeFilteredFromLogs_whileOtherRequestsAreLogged() throws Exception {
    Logger webLogger = (Logger) LoggerFactory.getLogger("org.springframework.web");
    Level configuredLevel = webLogger.getLevel();
    webLogger.setLevel(Level.DEBUG);
    CapturedConsole console = captureSystemOut();
    try (console) {
      mockMvc.perform(get("/health")).andExpect(status().isOk());
      mockMvc.perform(get("/actuator/info")).andExpect(status().isNotFound());
    } finally {
      webLogger.setLevel(configuredLevel);
    }

    assertThat(requestLogLine(console).get("url.full").asText()).contains("/actuator/info");
    assertThat(console.jsonLines())
        .noneMatch(
            line -> line.has("url.full") && line.get("url.full").asText().contains("/health"));
  }

  @Test
  void missingTraceIdHeader_shouldOmitTraceId() throws Exception {
    CapturedConsole console = captureSystemOut();
    try (console) {
      mockMvc.perform(get("/actuator/info")).andExpect(status().isNotFound());
    }

    assertThat(requestLogLine(console).has(MDC_TRACE_ID)).isFalse();
  }

  private static JsonNode requestLogLine(CapturedConsole console) {
    return console.jsonLines().stream()
        .filter(line -> line.has("url.full"))
        .findFirst()
        .orElseThrow(() -> new AssertionError("No console line has url.full"));
  }
}
