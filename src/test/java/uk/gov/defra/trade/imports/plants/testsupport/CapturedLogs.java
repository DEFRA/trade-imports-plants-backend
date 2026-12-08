package uk.gov.defra.trade.imports.plants.testsupport;

import static org.assertj.core.api.Assertions.assertThat;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.slf4j.LoggerFactory;
import org.slf4j.event.KeyValuePair;

public final class CapturedLogs {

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
    Logger logger = (Logger) LoggerFactory.getLogger(loggerOwner);
    Level configuredLevel = logger.getLevel();
    logger.setLevel(level);
    try {
      return loggedBy(loggerOwner, action);
    } finally {
      logger.setLevel(configuredLevel);
    }
  }

  public static ILoggingEvent assertOneLine(
      List<ILoggingEvent> lines, Level level, String formattedMessage) {
    assertThat(lines).hasSize(1);
    ILoggingEvent line = lines.getFirst();
    assertThat(line.getLevel()).isEqualTo(level);
    assertThat(line.getFormattedMessage()).isEqualTo(formattedMessage);
    return line;
  }

  public static void assertOnlyRefusalLogged(
      Class<?> loggerOwner, ThrowingRunnable action, String eventReason) {
    List<ILoggingEvent> lines = loggedBy(loggerOwner, action);
    ILoggingEvent line = assertOneLine(lines, Level.WARN, "Refused privileged request");
    assertThat(keyValues(line)).containsEntry("event.reason", eventReason).hasSize(1);
  }

  public record LoggedLine(String message, String reference, String tenantMessage) {}

  public static List<LoggedLine> loggedLinesOf(List<ILoggingEvent> lines) {
    return lines.stream().map(CapturedLogs::loggedLine).toList();
  }

  public static void assertThrowable(ILoggingEvent line, String className, String message) {
    assertThat(line.getThrowableProxy()).isNotNull();
    assertThat(line.getThrowableProxy().getClassName()).isEqualTo(className);
    assertThat(line.getThrowableProxy().getMessage()).isEqualTo(message);
  }

  private static LoggedLine loggedLine(ILoggingEvent line) {
    Map<String, Object> keyValues = keyValues(line);
    return new LoggedLine(
        line.getFormattedMessage(),
        textOf(keyValues.get("event.reference")),
        textOf(keyValues.get("tenant.message")));
  }

  private static String textOf(Object value) {
    return value == null ? null : value.toString();
  }

  public static Map<String, Object> keyValues(ILoggingEvent event) {
    Map<String, Object> keyValues = new LinkedHashMap<>();
    List<KeyValuePair> pairs = event.getKeyValuePairs();
    if (pairs != null) {
      pairs.forEach(pair -> keyValues.put(pair.key, pair.value));
    }
    return keyValues;
  }
}
