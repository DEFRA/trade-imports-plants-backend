package uk.gov.defra.trade.imports.plants.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static uk.gov.defra.trade.imports.plants.testsupport.CapturedConsole.captureSystemOut;
import static uk.gov.defra.trade.imports.plants.testsupport.TraderOrganisationTestSupport.ORGANISATION_ID;
import static uk.gov.defra.trade.imports.plants.testsupport.TraderOrganisationTestSupport.withOrganisation;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import org.springframework.test.web.servlet.MockMvc;
import uk.gov.defra.trade.imports.plants.filter.RequestTracingFilter;
import uk.gov.defra.trade.imports.plants.testsupport.CapturedConsole;
import uk.gov.defra.trade.imports.plants.testsupport.FailingHealthCheckConfig;

class EcsLoggingIT extends IntegrationBase {

  @Test
  void requestLogging_shouldWriteTheRequestFieldsNestedAndNotFlat() throws Exception {
    String notificationsPath = "/notifications";
    CapturedConsole console =
        consoleWhileWebLoggerAtDebug(
            () ->
                mockMvc
                    .perform(
                        withOrganisation(get(notificationsPath), ORGANISATION_ID)
                            .header(traceIdHeader, "test-trace-123"))
                    .andExpect(status().isOk()));

    JsonNode logJson = console.firstJsonLine(EcsLoggingIT::isRequestLine);

    assertThat(logJson.has("@timestamp")).isTrue();
    assertThat(logJson.path("log.level").asText()).isEqualTo("DEBUG");
    assertThat(logJson.has("message")).isTrue();
    assertThat(logJson.path("trace").path("id").asText()).isEqualTo("test-trace-123");
    assertThat(logJson.path("http").path("request").path("method").asText()).isEqualTo("GET");
    assertThat(logJson.path("url").path("path").asText()).isEqualTo(notificationsPath);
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

  @Test
  void responseLogging_shouldWriteTheStatusCodeNestedAndNotFlat() throws Exception {
    CapturedConsole console =
        consoleWhileLoggerAtDebug(
            RequestTracingFilter.class.getName(),
            () -> mockMvc.perform(get("/actuator/info")).andExpect(status().isNotFound()));

    JsonNode logJson =
        console.firstJsonLine(line -> line.path("message").asText().equals("Response sent"));

    assertThat(logJson.path("http").path("response").path("status_code").asInt()).isEqualTo(404);
    assertThat(logJson.has("http.response.status_code")).isFalse();
  }

  @Nested
  @Import(FailingHealthCheckConfig.class)
  class WithAFailingHealthCheck {

    @Autowired private MockMvc mockMvcWithFailingHealthCheck;

    @Test
    void healthEndpoint_shouldWriteOnlyTheHealthCheckWarning_whenAHealthCheckFails()
        throws Exception {
      CapturedConsole console =
          consoleWhileWebLoggerAtDebug(
              () -> {
                mockMvcWithFailingHealthCheck
                    .perform(get("/health"))
                    .andExpect(status().isServiceUnavailable());
                mockMvcWithFailingHealthCheck
                    .perform(get("/actuator/info"))
                    .andExpect(status().isNotFound());
              });

      assertThat(console.jsonLines())
          .extracting(line -> line.path("url").path("path").asText())
          .contains("/actuator/info");
      assertThat(console.jsonLines())
          .filteredOn(line -> line.path("url").path("path").asText().equals("/health"))
          .extracting(
              line -> line.path("log.level").asText(), line -> line.path("message").asText())
          .containsExactly(tuple("WARN", "Health check failed"));
    }
  }

  private static CapturedConsole consoleWhileWebLoggerAtDebug(Requests requests) throws Exception {
    return consoleWhileLoggerAtDebug("org.springframework.web", requests);
  }

  private static CapturedConsole consoleWhileLoggerAtDebug(String loggerName, Requests requests)
      throws Exception {
    Logger logger = (Logger) LoggerFactory.getLogger(loggerName);
    Level configuredLevel = logger.getLevel();
    logger.setLevel(Level.DEBUG);
    CapturedConsole console = captureSystemOut();
    try (console) {
      requests.perform();
    } finally {
      logger.setLevel(configuredLevel);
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
