package uk.gov.defra.trade.imports.plants.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static uk.gov.defra.trade.imports.plants.testsupport.CapturedConsole.captureSystemOutWhileLoggerAt;
import static uk.gov.defra.trade.imports.plants.testsupport.TraderOrganisationTestSupport.ORGANISATION_ID;
import static uk.gov.defra.trade.imports.plants.testsupport.TraderOrganisationTestSupport.withOrganisation;

import ch.qos.logback.classic.Level;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.JsonNode;
import uk.gov.defra.trade.imports.plants.filter.RequestTracingFilter;
import uk.gov.defra.trade.imports.plants.testsupport.CapturedConsole;
import uk.gov.defra.trade.imports.plants.testsupport.FailingHealthCheckConfig;

class EcsLoggingIT extends IntegrationBase {

  private static final String WEB_LOGGER = "org.springframework.web";

  @Test
  void requestLogging_shouldWriteTheRequestFieldsNestedAndNotFlat() throws Exception {
    String notificationsPath = "/notifications";
    CapturedConsole console =
        captureSystemOutWhileLoggerAt(
            WEB_LOGGER,
            Level.DEBUG,
            () ->
                mockMvc
                    .perform(
                        withOrganisation(get(notificationsPath), ORGANISATION_ID)
                            .header(traceIdHeader, "test-trace-123"))
                    .andExpect(status().isOk()));

    JsonNode logJson = console.firstJsonLine(EcsLoggingIT::isRequestLine);

    assertThat(logJson.has("@timestamp")).isTrue();
    assertThat(logJson.path("log.level").asString()).isEqualTo("DEBUG");
    assertThat(logJson.has("message")).isTrue();
    assertThat(logJson.path("trace").path("id").asString()).isEqualTo("test-trace-123");
    assertThat(logJson.path("http").path("request").path("method").asString()).isEqualTo("GET");
    assertThat(logJson.path("url").path("path").asString()).isEqualTo(notificationsPath);
    assertThat(logJson.path("tenant").path("id").asString()).isEqualTo(ORGANISATION_ID);
    assertThat(logJson.path("log").path("logger").asString()).isNotBlank();
    assertThat(logJson.path("process").path("thread").path("name").asString()).isNotBlank();
    assertThat(logJson.has("service.name")).isTrue();
    assertThat(logJson.has("service.version")).isTrue();
    assertThat(logJson.has("trace.id")).isFalse();
    assertThat(logJson.has("tenant.id")).isFalse();
    assertThat(logJson.has("http.request.method")).isFalse();
    assertThat(logJson.has("url.path")).isFalse();
  }

  @Test
  void healthEndpoint_shouldBeFilteredFromLogs_whileOtherRequestsAreLogged() throws Exception {
    CapturedConsole console =
        captureSystemOutWhileLoggerAt(
            WEB_LOGGER,
            Level.DEBUG,
            () -> {
              mockMvc.perform(get("/health")).andExpect(status().isOk());
              mockMvc.perform(get("/actuator/info")).andExpect(status().isNotFound());
            });

    assertThat(
            console.firstJsonLine(EcsLoggingIT::isRequestLine).path("url").path("path").asString())
        .isEqualTo("/actuator/info");
    assertThat(console.jsonLines())
        .noneMatch(line -> line.path("url").path("path").asString().contains("/health"));
  }

  @Test
  void missingTraceIdHeader_shouldOmitTraceId() throws Exception {
    CapturedConsole console =
        captureSystemOutWhileLoggerAt(
            WEB_LOGGER,
            Level.DEBUG,
            () -> mockMvc.perform(get("/actuator/info")).andExpect(status().isNotFound()));

    assertThat(console.jsonLines())
        .filteredOn(EcsLoggingIT::isRequestLine)
        .isNotEmpty()
        .noneMatch(line -> line.has("trace") || line.has("trace.id"));
  }

  @Test
  void responseLogging_shouldWriteTheStatusCodeNestedAndNotFlat() throws Exception {
    CapturedConsole console =
        captureSystemOutWhileLoggerAt(
            RequestTracingFilter.class.getName(),
            Level.DEBUG,
            () -> mockMvc.perform(get("/actuator/info")).andExpect(status().isNotFound()));

    JsonNode logJson =
        console.firstJsonLineWithMessage("Response sent");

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
          captureSystemOutWhileLoggerAt(
              WEB_LOGGER,
              Level.DEBUG,
              () -> {
                mockMvcWithFailingHealthCheck
                    .perform(get("/health"))
                    .andExpect(status().isServiceUnavailable());
                mockMvcWithFailingHealthCheck
                    .perform(get("/actuator/info"))
                    .andExpect(status().isNotFound());
              });

      assertThat(console.jsonLines())
          .extracting(line -> line.path("url").path("path").asString())
          .contains("/actuator/info");
      assertThat(console.jsonLines())
          .filteredOn(line -> line.path("url").path("path").asString().equals("/health"))
          .extracting(
              line -> line.path("log.level").asString(), line -> line.path("message").asString())
          .containsExactly(tuple("WARN", "Health check failed"));
    }
  }

  private static boolean isRequestLine(JsonNode line) {
    return line.path("url").has("path");
  }
}
