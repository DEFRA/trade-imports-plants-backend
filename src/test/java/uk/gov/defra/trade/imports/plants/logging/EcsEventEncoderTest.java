package uk.gov.defra.trade.imports.plants.logging;

import static org.assertj.core.api.Assertions.assertThat;
import static uk.gov.defra.trade.imports.plants.logging.LogFields.HTTP_REQUEST_METHOD;
import static uk.gov.defra.trade.imports.plants.logging.LogFields.TENANT_ID;
import static uk.gov.defra.trade.imports.plants.logging.LogFields.TRACE_ID;
import static uk.gov.defra.trade.imports.plants.logging.LogFields.URL_PATH;
import static uk.gov.defra.trade.imports.plants.testsupport.CapturedLogs.loggedBy;

import ch.qos.logback.classic.LoggerContext;
import ch.qos.logback.classic.spi.ILoggingEvent;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.lang.reflect.Field;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import uk.gov.defra.trade.imports.plants.testsupport.CapturedLogs.ThrowingRunnable;

class EcsEventEncoderTest {

  private static final Logger LOG = LoggerFactory.getLogger(EcsEventEncoderTest.class);
  private static final ObjectMapper JSON = new ObjectMapper();

  private final EcsEventEncoder encoder = new EcsEventEncoder();

  @BeforeEach
  void startEncoder() {
    var context = (LoggerContext) LoggerFactory.getILoggerFactory();
    encoder.setContext(context);
    encoder.setServiceName("trade-imports-plants-backend");
    encoder.start();
  }

  @AfterEach
  void clearMdc() {
    MDC.clear();
  }

  @Test
  void encode_shouldNestEventKeyValuePairs_withAnIntegralDuration() throws IOException {
    ILoggingEvent event =
        logged(
            () ->
                LOG.atInfo()
                    .addKeyValue("event.category", "external-call")
                    .addKeyValue("event.action", "mongodb/find")
                    .addKeyValue("event.outcome", "success")
                    .addKeyValue("event.duration", 2_882_625L)
                    .log("External call succeeded"));

    JsonNode line = encode(event);

    JsonNode eventObject = line.path("event");
    assertThat(eventObject.isObject()).isTrue();
    assertThat(eventObject.path("category").asText()).isEqualTo("external-call");
    assertThat(eventObject.path("action").asText()).isEqualTo("mongodb/find");
    assertThat(eventObject.path("outcome").asText()).isEqualTo("success");
    assertThat(eventObject.path("duration").isIntegralNumber()).isTrue();
    assertThat(eventObject.path("duration").asLong()).isEqualTo(2_882_625L);
  }

  @Test
  void encode_shouldKeepTheThrowablesErrorFields_withTheEventObject() throws IOException {
    ILoggingEvent event =
        logged(
            () ->
                LOG.atWarn()
                    .addKeyValue("event.outcome", "failure")
                    .setCause(new IllegalStateException("mongo unavailable"))
                    .log("External call failed"));

    JsonNode line = encode(event);

    assertThat(line.path("error.type").asText()).isEqualTo("java.lang.IllegalStateException");
    assertThat(line.path("error.message").asText()).isEqualTo("mongo unavailable");
    assertThat(line.has("error.stack_trace")).isTrue();
    assertThat(line.path("event").path("outcome").asText()).isEqualTo("failure");
  }

  @Test
  void encode_shouldWriteOnlyTheErrorKeyValuePairsAsTopLevelFields() throws IOException {
    ILoggingEvent event =
        logged(
            () ->
                LOG.atWarn()
                    .addKeyValue("event.outcome", "failure")
                    .addKeyValue("error.type", "java.lang.IllegalStateException")
                    .addKeyValue("error.message", "mongo unavailable")
                    .log("External call failed"));

    JsonNode line = encode(event);

    assertThat(line.path("error.type").asText()).isEqualTo("java.lang.IllegalStateException");
    assertThat(line.path("error.message").asText()).isEqualTo("mongo unavailable");
    assertThat(line.has("event.outcome")).isFalse();
    assertThat(line.path("event").path("outcome").asText()).isEqualTo("failure");
  }

  @Test
  void encode_shouldNestTheMdcEntriesAndKeyValuePairsWithAMappedPrefix_andShareOneObjectPerFirstSegment()
      throws IOException {
    MDC.put(TRACE_ID, "trace-from-the-caller");
    MDC.put(TENANT_ID, "5900001");
    MDC.put(HTTP_REQUEST_METHOD, "GET");
    MDC.put(URL_PATH, "/notifications");
    ILoggingEvent event =
        logged(
            () ->
                LOG.atInfo()
                    .addKeyValue("http.response.status_code", 200)
                    .addKeyValue("user.id", "user-1")
                    .addKeyValue("tenant.message", "version 3")
                    .log("Response sent"));

    JsonNode line = encode(event);

    assertThat(line.path("trace").path("id").asText()).isEqualTo("trace-from-the-caller");
    assertThat(line.path("tenant").path("id").asText()).isEqualTo("5900001");
    assertThat(line.path("tenant").path("message").asText()).isEqualTo("version 3");
    assertThat(line.path("user").path("id").asText()).isEqualTo("user-1");
    assertThat(line.path("url").path("path").asText()).isEqualTo("/notifications");
    assertThat(line.path("http").path("request").path("method").asText()).isEqualTo("GET");
    assertThat(line.path("http").path("response").path("status_code").isIntegralNumber()).isTrue();
    assertThat(line.path("http").path("response").path("status_code").asInt()).isEqualTo(200);
    assertThat(line.fieldNames()).toIterable().noneMatch(name -> name.startsWith("http."));
    assertThat(line.has(TRACE_ID)).isFalse();
    assertThat(line.has(TENANT_ID)).isFalse();
  }

  @Test
  void encode_shouldNestTheServerAddressAndTheFullUrl() throws IOException {
    ILoggingEvent event =
        logged(
            () ->
                LOG.atInfo()
                    .addKeyValue("server.address", "proxy.example:3128")
                    .addKeyValue("url.full", "http://external.example/api")
                    .log("Proxy connection failed"));

    JsonNode line = encode(event);

    assertThat(line.path("server").path("address").asText()).isEqualTo("proxy.example:3128");
    assertThat(line.path("url").path("full").asText()).isEqualTo("http://external.example/api");
    assertThat(line.has("server.address")).isFalse();
  }

  @Test
  void encode_shouldWriteTheLoggerAndThreadNestedAndNotFlat() throws IOException {
    JsonNode line = encode(logged(() -> LOG.info("Started")));

    assertThat(line.path("log").path("logger").asText()).isEqualTo(EcsEventEncoderTest.class.getName());
    assertThat(line.path("process").path("thread").path("name").asText()).isNotBlank();
    assertThat(line.has("log.logger")).isFalse();
    assertThat(line.has("process.thread.name")).isFalse();
  }

  @Test
  void encode_shouldWriteTheLogLevelFlat() throws IOException {
    JsonNode line = encode(logged(() -> LOG.info("Started")));

    assertThat(line.path("log.level").asText()).isEqualTo("INFO");
  }

  @Test
  void encode_shouldNestTheErrorCode() throws IOException {
    ILoggingEvent event =
        logged(() -> LOG.atWarn().addKeyValue("error.code", "E1").log("External call failed"));

    JsonNode line = encode(event);

    assertThat(line.path("error").path("code").asText()).isEqualTo("E1");
    assertThat(line.has("error.code")).isFalse();
  }

  @Test
  void encode_shouldNotWriteAKeyValuePairWithAnUnmappedKey_andWarnNamingTheKey() throws IOException {
    ILoggingEvent event =
        logged(() -> LOG.atInfo().addKeyValue("foo", "x").log("Unmapped pair"));

    JsonNode line = encode(event);

    assertThat(line.has("foo")).isFalse();
    assertThat(encoder.getContext().getStatusManager().getCopyOfStatusList())
        .anyMatch(status -> status.getMessage().contains("Field foo is not written"));
  }

  @Test
  void encode_shouldNotWriteAnErrorKeyValuePairCdpDoesNotKeep_andWarnNamingTheKey()
      throws IOException {
    ILoggingEvent event =
        logged(() -> LOG.atWarn().addKeyValue("error.id", "E-1").log("External call failed"));

    JsonNode line = encode(event);

    assertThat(line.has("error.id")).isFalse();
    assertThat(line.path("error").has("id")).isFalse();
    assertThat(encoder.getContext().getStatusManager().getCopyOfStatusList())
        .anyMatch(
            status ->
                status
                    .getMessage()
                    .contains("Field error.id is not written: CDP keeps no such error field"));
  }

  @Test
  void encode_shouldWriteTheThrowablesErrorMessageOnce_whenAnErrorMessageKeyValuePairIsAlsoGiven()
      throws IOException {
    ILoggingEvent event =
        logged(
            () ->
                LOG.atWarn()
                    .addKeyValue("error.message", "from the pair")
                    .setCause(new IllegalStateException("from the throwable"))
                    .log("External call failed"));

    String text = new String(encoder.encode(event), StandardCharsets.UTF_8);

    assertThat(text.split("\"error.message\"", -1)).hasSize(2);
    assertThat(encode(event).path("error.message").asText()).isEqualTo("from the throwable");
  }

  @Test
  void encode_shouldNotWriteAnErrorKeyValuePair_andWarnNamingTheKey_whenTheLineCarriesAThrowable()
      throws IOException {
    ILoggingEvent event =
        logged(
            () ->
                LOG.atWarn()
                    .addKeyValue("error.type", "from the pair")
                    .setCause(new IllegalStateException("from the throwable"))
                    .log("External call failed"));

    JsonNode line = encode(event);

    assertThat(line.path("error.type").asText()).isEqualTo("java.lang.IllegalStateException");
    assertThat(encoder.getContext().getStatusManager().getCopyOfStatusList())
        .anyMatch(
            status ->
                status
                    .getMessage()
                    .contains(
                        "Field error.type is not written: the line's throwable writes the error fields"));
  }

  @Test
  void encode_shouldKeepTheFirstValue_andWarnNamingTheKey_whenANestedKeyIsGivenTwice()
      throws IOException {
    ILoggingEvent event =
        logged(
            () ->
                LOG.atInfo()
                    .addKeyValue("event.action", "first")
                    .addKeyValue("event.action", "second")
                    .log("Action given twice"));

    JsonNode line = encode(event);

    assertThat(line.path("event").path("action").asText()).isEqualTo("first");
    assertThat(line.toString()).doesNotContain("second");
    assertThat(encoder.getContext().getStatusManager().getCopyOfStatusList())
        .anyMatch(
            status ->
                status
                    .getMessage()
                    .contains("Field event.action is not written: the line already holds it"));
  }

  @Test
  void encode_shouldKeepTheValue_whenAFieldInsideItIsGivenAfterIt() throws IOException {
    ILoggingEvent event =
        logged(
            () ->
                LOG.atInfo()
                    .addKeyValue("http.request", "GET /notifications")
                    .addKeyValue(HTTP_REQUEST_METHOD, "GET")
                    .log("Request received"));

    JsonNode line = encode(event);

    assertThat(line.path("http").path("request").asText()).isEqualTo("GET /notifications");
    assertThat(line.toString()).doesNotContain("\"method\"");
    assertThat(encoder.getContext().getStatusManager().getCopyOfStatusList())
        .anyMatch(
            status ->
                status
                    .getMessage()
                    .contains("Field http.request.method is not written: request holds a value"));
  }

  @Test
  void encode_shouldKeepTheObject_whenAValueForItIsGivenAfterIt() throws IOException {
    ILoggingEvent event =
        logged(
            () ->
                LOG.atInfo()
                    .addKeyValue(HTTP_REQUEST_METHOD, "GET")
                    .addKeyValue("http.request", "GET /notifications")
                    .log("Request received"));

    JsonNode line = encode(event);

    assertThat(line.path("http").path("request").path("method").asText()).isEqualTo("GET");
    assertThat(line.path("http").path("request").isObject()).isTrue();
    assertThat(encoder.getContext().getStatusManager().getCopyOfStatusList())
        .anyMatch(
            status ->
                status.getMessage().contains("Field http.request is not written: it holds an object"));
  }

  @Test
  void encode_shouldKeepAnMdcEntryWithAnotherPrefixFlat() throws IOException {
    MDC.put("service.version", "1.2.3");

    JsonNode line = encode(logged(() -> LOG.info("Started")));

    assertThat(line.path("service.version").asText()).isEqualTo("1.2.3");
  }

  @Test
  void encode_shouldEscapeStringValues() throws IOException {
    ILoggingEvent event =
        logged(() -> LOG.atInfo().addKeyValue("event.action", "say \"hi\" \\ there").log("Hi"));

    JsonNode line = encode(event);

    assertThat(line.path("event").path("action").asText()).isEqualTo("say \"hi\" \\ there");
  }

  @Test
  void encode_shouldWriteAJsonNull_whenAnEventValueIsNull() throws IOException {
    ILoggingEvent event =
        logged(() -> LOG.atInfo().addKeyValue("event.outcome", (Object) null).log("No outcome"));

    JsonNode outcome = encode(event).path("event").path("outcome");

    assertThat(outcome.isNull()).isTrue();
  }

  @Test
  void encode_shouldWriteANonFiniteNumberAsAString() throws IOException {
    ILoggingEvent event =
        logged(
            () ->
                LOG.atInfo()
                    .addKeyValue("event.duration", Double.NaN)
                    .addKeyValue("event.risk_score", Float.POSITIVE_INFINITY)
                    .log("Not a number"));

    JsonNode line = encode(event);

    assertThat(line.path("event").path("duration").asText()).isEqualTo("NaN");
    assertThat(line.path("event").path("risk_score").asText()).isEqualTo("Infinity");
  }

  @Test
  void encode_shouldWriteTheDatasetInsideTheEventObject_andNoFlatEventField() throws IOException {
    ILoggingEvent event =
        logged(() -> LOG.atInfo().addKeyValue("event.outcome", "success").log("Done"));

    JsonNode line = encode(event);

    assertThat(line.path("event").path("dataset").asText())
        .isEqualTo("trade-imports-plants-backend");
    assertThat(line.fieldNames()).toIterable().noneMatch(name -> name.startsWith("event."));
  }

  @Test
  void encode_shouldKeepTheServiceNameAsTheDataset_andWarn_whenACallerGivesOne()
      throws IOException {
    ILoggingEvent event =
        logged(
            () ->
                LOG.atInfo()
                    .addKeyValue("event.dataset", "from-the-caller")
                    .log("Dataset given"));

    JsonNode line = encode(event);

    assertThat(line.path("event").path("dataset").asText())
        .isEqualTo("trade-imports-plants-backend");
    assertThat(line.toString()).doesNotContain("from-the-caller");
    assertThat(encoder.getContext().getStatusManager().getCopyOfStatusList())
        .anyMatch(status -> status.getMessage().contains("Field event.dataset is not written"));
  }

  @Test
  void
      encode_shouldWriteTheOriginalClassAsTheOnlyErrorTypeAndNoneOfItsMessage_whenTheThrowableStandsInForAnother()
          throws IOException {
    var original =
        new IllegalStateException("marker-4711", new IllegalArgumentException("marker-4711"));
    ILoggingEvent event =
        logged(
            () ->
                LOG.atWarn()
                    .setCause(ExceptionWithoutInput.standingInFor(original))
                    .log("Request body unreadable"));

    String text = new String(encoder.encode(event), StandardCharsets.UTF_8);
    JsonNode line = JSON.readTree(text);

    assertThat(text).doesNotContain("marker-4711");
    assertThat(text.split("\"error.type\"", -1)).hasSize(2);
    assertThat(line.path("error.type").asText()).isEqualTo("java.lang.IllegalStateException");
    assertThat(line.path("error.message").asText())
        .isEqualTo("Exception whose message can quote its input: java.lang.IllegalStateException");
    assertThat(line.path("error.stack_trace").asText())
        .startsWith(
            "java.lang.IllegalStateException: Exception whose message can quote its input: "
                + "java.lang.IllegalStateException"
                + System.lineSeparator()
                + "\tat ");
  }

  @Test
  void encode_shouldWriteEveryLogFieldsKey() throws Exception {
    List<String> keys = logFieldsKeys();

    assertThat(keys).isNotEmpty();
    for (String key : keys) {
      String value = "value of " + key;
      JsonNode line = encode(logged(() -> LOG.atInfo().addKeyValue(key, value).log("Logged")));
      JsonNode written =
          key.startsWith("error.") ? line.path(key) : line.at("/" + key.replace('.', '/'));
      assertThat(written.asText()).as(key).isEqualTo(value);
    }
  }

  private static List<String> logFieldsKeys() throws IllegalAccessException {
    List<String> keys = new ArrayList<>();
    for (Field field : LogFields.class.getFields()) {
      if (field.getType() == String.class) {
        keys.add((String) field.get(null));
      }
    }
    return keys;
  }

  private static ILoggingEvent logged(ThrowingRunnable logging) {
    return loggedBy(EcsEventEncoderTest.class, logging).getFirst();
  }

  private JsonNode encode(ILoggingEvent event) throws IOException {
    return JSON.readTree(encoder.encode(event));
  }
}
