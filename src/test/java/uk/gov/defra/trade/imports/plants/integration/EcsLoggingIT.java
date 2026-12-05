package uk.gov.defra.trade.imports.plants.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static uk.gov.defra.trade.imports.plants.notification.NotificationController.HEADER_TRACE_ID;
import static uk.gov.defra.trade.imports.plants.testsupport.CapturedConsole.captureSystemOut;
import static uk.gov.defra.trade.imports.plants.testsupport.TraderOrganisationTestSupport.ORGANISATION_ID;
import static uk.gov.defra.trade.imports.plants.testsupport.TraderOrganisationTestSupport.withOrganisation;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import uk.gov.defra.trade.imports.plants.testsupport.CapturedConsole;

class EcsLoggingIT extends IntegrationBase {

  private static final String NOTIFICATIONS_PATH = "/notifications";

  @Test
  void requestLogging_shouldWriteTheRequestFieldsNestedAndNotFlat() throws Exception {
    CapturedConsole console =
        consoleWhileWebLoggerAtDebug(
            () ->
                mockMvc
                    .perform(
                        withOrganisation(get(NOTIFICATIONS_PATH), ORGANISATION_ID)
                            .header(HEADER_TRACE_ID, "test-trace-123"))
                    .andExpect(status().isOk()));

    JsonNode logJson = console.firstJsonLine(EcsLoggingIT::isRequestLine);

    assertThat(logJson.has("@timestamp")).isTrue();
    assertThat(logJson.path("log.level").asText()).isEqualTo("DEBUG");
    assertThat(logJson.has("message")).isTrue();
    assertThat(logJson.path("trace").path("id").asText()).isEqualTo("test-trace-123");
    assertThat(logJson.path("http").path("request").path("method").asText()).isEqualTo("GET");
    assertThat(logJson.path("url").path("path").asText()).isEqualTo(NOTIFICATIONS_PATH);
    assertThat(logJson.path("tenant").path("id").asText()).isEqualTo(ORGANISATION_ID);
    assertThat(logJson.path("log").path("logger").asText()).isNotBlank();
    assertThat(logJson.path("process").path("thread").path("name").asText()).isNotBlank();
    assertThat(logJson.has("service.name")).isTrue();
    assertThat(logJson.has("service.version")).isTrue();
    assertThat(logJson.has("trace.id")).isFalse();
    assertThat(logJson.has("tenant.id")).isFalse();
    assertThat(logJson.has("http.request.method")).isFalse();
    assertThat(logJson.has("url.path")).isFalse();
    assertThat(logJson.has("url.full")).isFalse();
    assertThat(logJson.has("organisationId")).isFalse();
  }

  @Test
  void healthEndpoint_shouldBeFilteredFromLogs_whileOtherRequestsAreLogged() throws Exception {
    CapturedConsole console =
        consoleWhileWebLoggerAtDebug(
            () -> {
              mockMvc.perform(get("/health")).andExpect(status().isOk());
              mockMvc.perform(get("/actuator/info")).andExpect(status().isNotFound());
            });

    assertThat(
            console.firstJsonLine(EcsLoggingIT::isRequestLine).path("url").path("path").asText())
        .isEqualTo("/actuator/info");
    assertThat(console.jsonLines())
        .noneMatch(line -> line.path("url").path("path").asText().contains("/health"));
  }

  @Test
  void missingTraceIdHeader_shouldOmitTraceId() throws Exception {
    CapturedConsole console =
        consoleWhileWebLoggerAtDebug(
            () -> mockMvc.perform(get("/actuator/info")).andExpect(status().isNotFound()));

    assertThat(console.firstJsonLine(EcsLoggingIT::isRequestLine).has("trace")).isFalse();
  }

  private static CapturedConsole consoleWhileWebLoggerAtDebug(Requests requests) throws Exception {
    Logger webLogger = (Logger) LoggerFactory.getLogger("org.springframework.web");
    Level configuredLevel = webLogger.getLevel();
    webLogger.setLevel(Level.DEBUG);
    CapturedConsole console = captureSystemOut();
    try (console) {
      requests.perform();
    } finally {
      webLogger.setLevel(configuredLevel);
    }
    return console;
  }

  private static boolean isRequestLine(JsonNode line) {
    return line.path("url").has("path");
  }

  @FunctionalInterface
  private interface Requests {
    void perform() throws Exception;
  }
}
