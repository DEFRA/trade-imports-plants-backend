package uk.gov.defra.trade.imports.plants.testsupport;

import static org.assertj.core.api.Assertions.assertThat;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.LoggerContext;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.classic.spi.IThrowableProxy;
import ch.qos.logback.core.read.ListAppender;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.slf4j.LoggerFactory;
import org.slf4j.event.KeyValuePair;
import uk.gov.defra.trade.imports.plants.logging.EcsEventEncoder;
import uk.gov.defra.trade.imports.plants.logging.ExceptionWithoutInput;

public final class CapturedLogs {

  private static final ObjectMapper JSON = new ObjectMapper();

  private CapturedLogs() {}

  @FunctionalInterface
  public interface ThrowingRunnable {
    void run() throws Exception;
  }

  public static List<ILoggingEvent> loggedBy(Class<?> loggerOwner, ThrowingRunnable action) {
    Logger logger = (Logger) LoggerFactory.getLogger(loggerOwner);
    ListAppender<ILoggingEvent> appender =
        new ListAppender<>() {
          @Override
          protected void append(ILoggingEvent event) {
            event.prepareForDeferredProcessing();
            super.append(event);
          }
        };
    appender.start();
    logger.addAppender(appender);
    try {
      action.run();
    } catch (RuntimeException e) {
      throw e;
    } catch (Exception e) {
      throw new IllegalStateException(e);
    } finally {
      logger.detachAppender(appender);
    }
    return appender.list;
  }

  public static List<ILoggingEvent> loggedBy(Class<?> loggerOwner, Level level, ThrowingRunnable action) {
    return loggedBy(loggerOwner, () -> runWithLoggerAt(loggerOwner.getName(), level, action));
  }

  public static void runWithLoggerAt(String loggerName, Level level, ThrowingRunnable action)
      throws Exception {
    Logger logger = (Logger) LoggerFactory.getLogger(loggerName);
    Level configuredLevel = logger.getLevel();
    logger.setLevel(level);
    try {
      action.run();
    } finally {
      logger.setLevel(configuredLevel);
    }
  }

  public static ILoggingEvent assertOneLineWithFields(
      List<ILoggingEvent> events, Level level, String formattedMessage, Map<String, Object> fields) {
    ILoggingEvent event = assertOneLine(events, level, formattedMessage);
    assertThat(keyValues(event)).isEqualTo(fields);
    assertThat(event.getThrowableProxy()).isNull();
    return event;
  }

  public static ILoggingEvent assertOneLineWithFieldsAndCause(
      List<ILoggingEvent> events,
      Level level,
      String formattedMessage,
      Map<String, Object> fields,
      Class<? extends Throwable> causeType,
      String causeMessage) {
    ILoggingEvent event = assertOneLine(events, level, formattedMessage);
    assertThat(keyValues(event)).isEqualTo(fields);
    assertCause(event, causeType, causeMessage);
    return event;
  }

  public static ILoggingEvent assertOneLine(
      List<ILoggingEvent> events, Level level, String formattedMessage) {
    assertThat(events).hasSize(1);
    ILoggingEvent event = events.getFirst();
    assertThat(event.getLevel()).isEqualTo(level);
    assertThat(event.getFormattedMessage()).isEqualTo(formattedMessage);
    return event;
  }

  public static List<ILoggingEvent> eventsWithMessage(
      List<ILoggingEvent> events, String formattedMessage) {
    return events.stream()
        .filter(event -> event.getFormattedMessage().equals(formattedMessage))
        .toList();
  }

  public record LoggedLine(String message, String reference, String tenantMessage) {}

  public static List<LoggedLine> loggedLinesOf(List<ILoggingEvent> events) {
    return events.stream().map(CapturedLogs::loggedLine).toList();
  }

  public static void assertCause(
      ILoggingEvent event, Class<? extends Throwable> type, String message) {
    IThrowableProxy cause = event.getThrowableProxy();
    assertThat(cause).isNotNull();
    assertThat(cause.getClassName()).isEqualTo(type.getName());
    assertThat(cause.getMessage()).isEqualTo(message);
  }

  private static LoggedLine loggedLine(ILoggingEvent event) {
    Map<String, Object> keyValues = keyValues(event);
    return new LoggedLine(
        event.getFormattedMessage(),
        textOf(keyValues.get("event.reference")),
        textOf(keyValues.get("tenant.message")));
  }

  private static String textOf(Object value) {
    return value == null ? null : value.toString();
  }

  public static void assertLogsStandInFor(
      ILoggingEvent event, Class<? extends Throwable> original) {
    String message = "Exception whose message can quote its input: " + original.getName();
    assertCause(event, ExceptionWithoutInput.class, message);
    assertThat(event.getThrowableProxy().getCause()).isNull();
    JsonNode written = asWrittenByEcsEncoder(event);
    assertThat(written.path("error.type").asText()).isEqualTo(original.getName());
    assertThat(written.path("error.message").asText()).isEqualTo(message);
  }

  public static Map<String, Object> keyValues(ILoggingEvent event) {
    Map<String, Object> keyValues = new LinkedHashMap<>();
    List<KeyValuePair> pairs = event.getKeyValuePairs();
    if (pairs != null) {
      pairs.forEach(pair -> keyValues.put(pair.key, pair.value));
    }
    return keyValues;
  }

  public static JsonNode asWrittenByEcsEncoder(ILoggingEvent event) {
    EcsEventEncoder encoder = new EcsEventEncoder();
    encoder.setContext((LoggerContext) LoggerFactory.getILoggerFactory());
    encoder.setServiceName("trade-imports-plants-backend");
    encoder.start();
    try {
      return JSON.readTree(encoder.encode(event));
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    } finally {
      encoder.stop();
    }
  }
}
