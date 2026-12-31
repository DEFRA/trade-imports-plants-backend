package uk.gov.defra.trade.imports.plants.logging;

import static org.assertj.core.api.Assertions.assertThat;
import static uk.gov.defra.trade.imports.plants.logging.LogFields.HTTP_REQUEST_METHOD;
import static uk.gov.defra.trade.imports.plants.logging.LogFields.TENANT_ID;
import static uk.gov.defra.trade.imports.plants.logging.LogFields.TRACE_ID;
import static uk.gov.defra.trade.imports.plants.logging.LogFields.URL_PATH;
import static uk.gov.defra.trade.imports.plants.testsupport.CapturedLogs.encodedBy;
import static uk.gov.defra.trade.imports.plants.testsupport.CapturedLogs.loggedBy;
import static uk.gov.defra.trade.imports.plants.testsupport.CapturedLogs.startedEcsEncoder;

import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.status.Status;
import java.lang.reflect.Field;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

import lombok.extern.slf4j.Slf4j;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;
import tools.jackson.databind.JsonNode;
import uk.gov.defra.trade.imports.plants.testsupport.CapturedLogs.ThrowingRunnable;

@Slf4j
class EcsEventEncoderTest {

    private final EcsEventEncoder encoder = startedEcsEncoder();

  @AfterEach
  void clearMdc() {
    MDC.clear();
  }

  @Test
  void encode_shouldNestEventKeyValuePairs_withAnIntegralDuration() {
    ILoggingEvent event =
        logged(
            () ->
                log.atInfo()
                    .addKeyValue("event.category", "external-call")
                    .addKeyValue("event.action", "mongodb/find")
                    .addKeyValue("event.outcome", "success")
                    .addKeyValue("event.duration", 2_882_625L)
                    .log("External call succeeded"));

    JsonNode line = encode(event);

    JsonNode eventObject = line.path("event");
    assertThat(eventObject.isObject()).isTrue();
    assertThat(eventObject.path("category").asString()).isEqualTo("external-call");
    assertThat(eventObject.path("action").asString()).isEqualTo("mongodb/find");
    assertThat(eventObject.path("outcome").asString()).isEqualTo("success");
    assertThat(eventObject.path("duration").isIntegralNumber()).isTrue();
    assertThat(eventObject.path("duration").asLong()).isEqualTo(2_882_625L);
  }

  @Test
  void encode_shouldKeepTheThrowablesErrorFields_withTheEventObject() {
    ILoggingEvent event =
        logged(
            () ->
                log.atWarn()
                    .addKeyValue("event.outcome", "failure")
                    .setCause(new IllegalStateException("mongo unavailable"))
                    .log("External call failed"));

    JsonNode line = encode(event);

    assertThat(line.path("error.type").asString()).isEqualTo("java.lang.IllegalStateException");
    assertThat(line.path("error.message").asString()).isEqualTo("mongo unavailable");
    assertThat(line.has("error.stack_trace")).isTrue();
    assertThat(line.path("event").path("outcome").asString()).isEqualTo("failure");
  }

  @Test
  void encode_shouldWriteOnlyTheErrorKeyValuePairsAsTopLevelFields() {
    ILoggingEvent event =
        logged(
            () ->
                log.atWarn()
                    .addKeyValue("event.outcome", "failure")
                    .addKeyValue("error.type", "java.lang.IllegalStateException")
                    .addKeyValue("error.message", "mongo unavailable")
                    .log("External call failed"));

    JsonNode line = encode(event);

    assertThat(line.path("error.type").asString()).isEqualTo("java.lang.IllegalStateException");
    assertThat(line.path("error.message").asString()).isEqualTo("mongo unavailable");
    assertThat(line.has("event.outcome")).isFalse();
    assertThat(line.path("event").path("outcome").asString()).isEqualTo("failure");
  }

  @Test
  void encode_shouldNestTheMdcEntriesAndKeyValuePairsWithAMappedPrefix_andShareOneObjectPerFirstSegment() {
    MDC.put(TRACE_ID, "trace-from-the-caller");
    MDC.put(TENANT_ID, "5900001");
    MDC.put(HTTP_REQUEST_METHOD, "GET");
    MDC.put(URL_PATH, "/notifications");
    ILoggingEvent event =
        logged(
            () ->
                log.atInfo()
                    .addKeyValue("http.response.status_code", 200)
                    .addKeyValue("user.id", "user-1")
                    .addKeyValue("tenant.message", "version 3")
                    .log("Response sent"));

    JsonNode line = encode(event);

    assertThat(line.path("trace").path("id").asString()).isEqualTo("trace-from-the-caller");
    assertThat(line.path("tenant").path("id").asString()).isEqualTo("5900001");
    assertThat(line.path("tenant").path("message").asString()).isEqualTo("version 3");
    assertThat(line.path("user").path("id").asString()).isEqualTo("user-1");
    assertThat(line.path("url").path("path").asString()).isEqualTo("/notifications");
    assertThat(line.path("http").path("request").path("method").asString()).isEqualTo("GET");
    assertThat(line.path("http").path("response").path("status_code").isIntegralNumber()).isTrue();
    assertThat(line.path("http").path("response").path("status_code").asInt()).isEqualTo(200);
    assertThat(line.propertyNames()).noneMatch(name -> name.startsWith("http."));
    assertThat(line.has(TRACE_ID)).isFalse();
    assertThat(line.has(TENANT_ID)).isFalse();
  }

  @Test
  void encode_shouldNestTheServerAddressAndTheFullUrl() {
    ILoggingEvent event =
        logged(
            () ->
                log.atInfo()
                    .addKeyValue("server.address", "proxy.example:3128")
                    .addKeyValue("url.full", "http://external.example/api")
                    .log("Proxy connection failed"));

    JsonNode line = encode(event);

    assertThat(line.path("server").path("address").asString()).isEqualTo("proxy.example:3128");
    assertThat(line.path("url").path("full").asString()).isEqualTo("http://external.example/api");
    assertThat(line.has("server.address")).isFalse();
  }

  @Test
  void encode_shouldWriteTheLoggerAndThreadNestedAndNotFlat() {
    JsonNode line = encode(logged(() -> log.info("Started")));

    assertThat(line.path("log").path("logger").asString()).isEqualTo(EcsEventEncoderTest.class.getName());
    assertThat(line.path("process").path("thread").path("name").asString()).isNotBlank();
    assertThat(line.has("log.logger")).isFalse();
    assertThat(line.has("process.thread.name")).isFalse();
  }

  @Test
  void encode_shouldWriteTheLogLevelFlat() {
    JsonNode line = encode(logged(() -> log.info("Started")));

    assertThat(line.path("log.level").asString()).isEqualTo("INFO");
  }

  @Test
  void encode_shouldNestTheErrorCode() {
    ILoggingEvent event =
        logged(() -> log.atWarn().addKeyValue("error.code", "E1").log("External call failed"));

    JsonNode line = encode(event);

    assertThat(line.path("error").path("code").asString()).isEqualTo("E1");
    assertThat(line.has("error.code")).isFalse();
  }

  @Test
  void encode_shouldNotWriteAKeyValuePairWithAnUnmappedKey_andWarnNamingTheKey() {
    ILoggingEvent event =
        logged(() -> log.atInfo().addKeyValue("foo", "x").log("Unmapped pair"));

    JsonNode line = encode(event);

    assertThat(line.has("foo")).isFalse();
    assertWarned("Field foo is not written: the encoder nests no other prefix");
  }

  @Test
  void encode_shouldNotWriteAnErrorKeyValuePairOutsideTheErrorKeysItWrites_andWarnNamingTheKey() {
    ILoggingEvent event =
        logged(() -> log.atWarn().addKeyValue("error.id", "E-1").log("External call failed"));

    JsonNode line = encode(event);

    assertThat(line.has("error.id")).isFalse();
    assertThat(line.path("error").has("id")).isFalse();
    assertWarned("Field error.id is not written: the encoder writes no other error key");
  }

  @Test
  void encode_shouldWriteTheThrowablesErrorMessageOnce_whenAnErrorMessageKeyValuePairIsAlsoGiven() {
    ILoggingEvent event =
        logged(
            () ->
                log.atWarn()
                    .addKeyValue("error.message", "from the pair")
                    .setCause(new IllegalStateException("from the throwable"))
                    .log("External call failed"));

    String text = new String(encoder.encode(event), StandardCharsets.UTF_8);

    assertThat(text.split("\"error.message\"", -1)).hasSize(2);
    assertThat(encode(event).path("error.message").asString()).isEqualTo("from the throwable");
  }

  @Test
  void encode_shouldNotWriteAnErrorKeyValuePair_andWarnNamingTheKey_whenTheLineCarriesAThrowable() {
    ILoggingEvent event =
        logged(
            () ->
                log.atWarn()
                    .addKeyValue("error.type", "from the pair")
                    .setCause(new IllegalStateException("from the throwable"))
                    .log("External call failed"));

    String text = new String(encoder.encode(event), StandardCharsets.UTF_8);

    assertThat(text.split("\"error.type\"", -1)).hasSize(2);
    assertThat(text).doesNotContain("from the pair");
    assertThat(encode(event).path("error.type").asString())
        .isEqualTo("java.lang.IllegalStateException");
    assertWarned("Field error.type is not written: the line's throwable writes the error fields");
  }

  @Test
  void encode_shouldKeepTheFirstValue_andWarnNamingTheKey_whenANestedKeyIsGivenTwice() {
    ILoggingEvent event =
        logged(
            () ->
                log.atInfo()
                    .addKeyValue("event.action", "first")
                    .addKeyValue("event.action", "second")
                    .log("Action given twice"));

    JsonNode line = encode(event);

    assertThat(line.path("event").path("action").asString()).isEqualTo("first");
    assertThat(line.toString()).doesNotContain("second");
    assertWarned("Field event.action is not written: the line already holds it");
  }

  @Test
  void encode_shouldKeepTheValue_whenAFieldInsideItIsGivenAfterIt() {
    ILoggingEvent event =
        logged(
            () ->
                log.atInfo()
                    .addKeyValue("http.request", "GET /notifications")
                    .addKeyValue(HTTP_REQUEST_METHOD, "GET")
                    .log("Request received"));

    JsonNode line = encode(event);

    assertThat(line.path("http").path("request").asString()).isEqualTo("GET /notifications");
    assertThat(line.toString()).doesNotContain("\"method\"");
    assertWarned("Field http.request.method is not written: request holds a value");
  }

  @Test
  void encode_shouldKeepTheObject_whenAValueForItIsGivenAfterIt() {
    ILoggingEvent event =
        logged(
            () ->
                log.atInfo()
                    .addKeyValue(HTTP_REQUEST_METHOD, "GET")
                    .addKeyValue("http.request", "GET /notifications")
                    .log("Request received"));

    JsonNode line = encode(event);

    assertThat(line.path("http").path("request").path("method").asString()).isEqualTo("GET");
    assertThat(line.path("http").path("request").isObject()).isTrue();
    assertWarned("Field http.request is not written: it holds an object");
  }

  @Test
  void encode_shouldKeepAnMdcEntryWithAnotherPrefixFlat() {
    MDC.put("service.version", "1.2.3");

    JsonNode line = encode(logged(() -> log.info("Started")));

    assertThat(line.path("service.version").asString()).isEqualTo("1.2.3");
  }

  @Test
  void encode_shouldEscapeStringValues() {
    ILoggingEvent event =
        logged(() -> log.atInfo().addKeyValue("event.action", "say \"hi\" \\ there").log("Hi"));

    JsonNode line = encode(event);

    assertThat(line.path("event").path("action").asString()).isEqualTo("say \"hi\" \\ there");
  }

  @Test
  void encode_shouldWriteAJsonNull_whenAnEventValueIsNull() {
    ILoggingEvent event =
        logged(() -> log.atInfo().addKeyValue("event.outcome", (Object) null).log("No outcome"));

    JsonNode outcome = encode(event).path("event").path("outcome");

    assertThat(outcome.isNull()).isTrue();
  }

  @Test
  void encode_shouldWriteANonFiniteNumberAsAString() {
    ILoggingEvent event =
        logged(
            () ->
                log.atInfo()
                    .addKeyValue("event.duration", Double.NaN)
                    .addKeyValue("event.risk_score", Float.POSITIVE_INFINITY)
                    .log("Not a number"));

    JsonNode line = encode(event);

    assertThat(line.path("event").path("duration").asString()).isEqualTo("NaN");
    assertThat(line.path("event").path("risk_score").asString()).isEqualTo("Infinity");
  }

  @Test
  void encode_shouldWriteTheDatasetInsideTheEventObject_andNoFlatEventField() {
    ILoggingEvent event =
        logged(() -> log.atInfo().addKeyValue("event.outcome", "success").log("Done"));

    JsonNode line = encode(event);

    assertThat(line.path("event").path("dataset").asString())
        .isEqualTo("trade-imports-plants-backend");
    assertThat(line.propertyNames()).noneMatch(name -> name.startsWith("event."));
  }

  @Test
  void encode_shouldKeepTheServiceNameAsTheDataset_andWarn_whenACallerGivesOne() {
    ILoggingEvent event =
        logged(
            () ->
                log.atInfo()
                    .addKeyValue("event.dataset", "from-the-caller")
                    .log("Dataset given"));

    JsonNode line = encode(event);

    assertThat(line.path("event").path("dataset").asString())
        .isEqualTo("trade-imports-plants-backend");
    assertThat(line.toString()).doesNotContain("from-the-caller");
    assertWarned("Field event.dataset is not written: it is reserved");
  }

  @Test
  void
      encode_shouldWriteTheOriginalClassAsTheOnlyErrorTypeAndNoneOfItsMessage_whenTheThrowableStandsInForAnother() {
    var original =
        new IllegalStateException("marker-4711", new IllegalArgumentException("marker-4711"));
    ILoggingEvent event =
        logged(
            () ->
                log.atWarn()
                    .setCause(ExceptionWithoutInput.standingInFor(original))
                    .log("Request body unreadable"));

    String text = new String(encoder.encode(event), StandardCharsets.UTF_8);
    JsonNode line = encode(event);

    assertThat(text).doesNotContain("marker-4711");
    assertThat(text.split("\"error.type\"", -1)).hasSize(2);
    assertThat(line.path("error.type").asString()).isEqualTo("java.lang.IllegalStateException");
    assertThat(line.path("error.message").asString())
        .isEqualTo("Exception whose message can quote its input: java.lang.IllegalStateException");
    assertThat(line.path("error.stack_trace").asString())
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
      JsonNode line = encode(logged(() -> log.atInfo().addKeyValue(key, value).log("Logged")));
      JsonNode written =
          key.startsWith("error.") ? line.path(key) : line.at("/" + key.replace('.', '/'));
      assertThat(written.asString()).as(key).isEqualTo(value);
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

  private JsonNode encode(ILoggingEvent event) {
    return encodedBy(encoder, event);
  }

  private void assertWarned(String text) {
    assertThat(encoder.getContext().getStatusManager().getCopyOfStatusList())
        .filteredOn(status -> status.getLevel() == Status.WARN)
        .extracting(Status::getMessage)
        .anyMatch(message -> message.contains(text));
  }
}
