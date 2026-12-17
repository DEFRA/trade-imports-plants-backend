package uk.gov.defra.trade.imports.plants.logging;

import ch.qos.logback.classic.spi.ILoggingEvent;
import co.elastic.logging.EcsJsonSerializer;
import co.elastic.logging.JsonUtils;
import co.elastic.logging.logback.EcsEncoder;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.slf4j.event.KeyValuePair;

/**
 * The ECS encoder, writing the fields CDP keeps in the nested form CDP keeps them in.
 *
 * <p>Written nested, one object for each dot in the key, with keys that share a first segment
 * sharing one object ({@code http.response.status_code} is written as
 * {@code "http":{"response":{"status_code":200}}}): every MDC entry and key-value pair whose key
 * starts with {@code event.}, {@code tenant.}, {@code user.}, {@code http.}, {@code url.},
 * {@code server.} or {@code trace.}; the {@code error.code} key-value pair; the service name as
 * {@code event.dataset}; and the logger and thread names as {@code log.logger} and
 * {@code process.thread.name}. Nothing is written both flat and nested.
 *
 * <p>Written flat: {@code log.level}, {@code error.type}, {@code error.message},
 * {@code error.stack_trace} and any MDC entry with another prefix. A line whose throwable is an
 * {@link ExceptionWithoutInput} carries the class it stands in for as its {@code error.type}.
 *
 * <p>A field is not written, and the encoder only reports a warning to its status manager, when
 * a key-value pair's key has none of the nested prefixes and is not {@code error.type},
 * {@code error.message} or {@code error.stack_trace}; when one of those three is a key-value pair
 * on a line that carries a throwable; when a key collides
 * with a field already on the line, as {@code event.reason} does with {@code event.reason.code};
 * or when a caller sets {@code event.dataset}.
 *
 * <p>A {@link Number} value is written as a JSON number, and a non-finite one as a string. MDC
 * values are strings, so a field CDP types as a number is a key-value pair.
 */
public class EcsEventEncoder extends EcsEncoder {

  private static final Set<String> NESTED_PREFIXES =
      Set.of("event.", "tenant.", "user.", "http.", "url.", "server.", "trace.");
  private static final Set<String> FLAT_ERROR_KEYS =
      Set.of("error.type", "error.message", "error.stack_trace");
  private static final String DATASET_KEY = "event.dataset";

  private String serviceName;

  @Override
  public void setServiceName(String serviceName) {
    this.serviceName = serviceName;
    super.setServiceName(serviceName);
  }

  @Override
  public void start() {
    super.start();
    setEventDataset(null);
  }

  @Override
  public byte[] encode(ILoggingEvent event) {
    MdcEntries mdc = MdcEntries.splitting(event.getMDCPropertyMap());
    return super.encode(new EventWithOnlyFlatFields(event, mdc.nested(), mdc.flat()));
  }

  @Override
  protected void addCustomFields(ILoggingEvent encoded, StringBuilder builder) {
    EventWithOnlyFlatFields view = (EventWithOnlyFlatFields) encoded;
    ILoggingEvent event = view.original();
    Map<String, Object> nested = new LinkedHashMap<>();
    nestDataset(nested);
    nestMdcEntries(view.nestedMdc(), nested);
    nestLoggerAndThread(event, nested);
    writeKeyValuePairs(event, nested, builder);
    nested.forEach((key, value) -> appendObjectField(key, value, builder));
    view.standIn().ifPresent(standIn -> appendStandInErrorFields(standIn, builder));
  }

  private void nestDataset(Map<String, Object> nested) {
    if (serviceName != null) {
      putNestedUnlessItCollides(DATASET_KEY, serviceName, nested);
    }
  }

  private void nestMdcEntries(Map<String, String> entries, Map<String, Object> nested) {
    entries.forEach((key, value) -> nestCallerField(key, value, nested));
  }

  private void nestLoggerAndThread(ILoggingEvent event, Map<String, Object> nested) {
    if (event.getLoggerName() != null) {
      putNestedUnlessItCollides("log.logger", event.getLoggerName(), nested);
    }
    if (event.getThreadName() != null) {
      putNestedUnlessItCollides("process.thread.name", event.getThreadName(), nested);
    }
  }

  private void writeKeyValuePairs(
      ILoggingEvent event, Map<String, Object> nested, StringBuilder builder) {
    boolean throwableWritesTheErrorFields = event.getThrowableProxy() != null;
    for (KeyValuePair pair : keyValuePairsOf(event)) {
      if (isNested(pair.key)) {
        nestCallerField(pair.key, pair.value, nested);
      } else if (FLAT_ERROR_KEYS.contains(pair.key)) {
        if (throwableWritesTheErrorFields) {
          addFieldNotWrittenWarning(pair.key, "the line's throwable writes the error fields");
        } else {
          appendField(pair.key, pair.value, builder);
        }
      } else if (pair.key.startsWith("error.")) {
        addFieldNotWrittenWarning(pair.key, "CDP keeps no such error field");
      } else {
        addFieldNotWrittenWarning(pair.key, "its key has no prefix CDP keeps");
      }
    }
  }

  private void nestCallerField(String key, Object value, Map<String, Object> nested) {
    if (DATASET_KEY.equals(key)) {
      addFieldNotWrittenWarning(key, "it is reserved");
      return;
    }
    putNestedUnlessItCollides(key, value, nested);
  }

  private static boolean isNested(String key) {
    return "error.code".equals(key) || NESTED_PREFIXES.stream().anyMatch(key::startsWith);
  }

  @SuppressWarnings("unchecked")
  private void putNestedUnlessItCollides(String key, Object value, Map<String, Object> root) {
    String[] segments = key.split("\\.");
    Map<String, Object> level = root;
    for (int i = 0; i < segments.length - 1; i++) {
      Object child = level.get(segments[i]);
      if (child == null) {
        child = new LinkedHashMap<String, Object>();
        level.put(segments[i], child);
      }
      if (!(child instanceof Map)) {
        addFieldNotWrittenWarning(key, segments[i] + " holds a value");
        return;
      }
      level = (Map<String, Object>) child;
    }
    String last = segments[segments.length - 1];
    if (level.get(last) instanceof Map) {
      addFieldNotWrittenWarning(key, "it holds an object");
      return;
    }
    if (level.containsKey(last)) {
      addFieldNotWrittenWarning(key, "the line already holds it");
      return;
    }
    level.put(last, value == null ? NullValue.INSTANCE : value);
  }

  private void addFieldNotWrittenWarning(String key, String reason) {
    addWarn("Field " + key + " is not written: " + reason);
  }

  private static void appendStandInErrorFields(
      ExceptionWithoutInput standIn, StringBuilder builder) {
    StringWriter stackTrace = new StringWriter();
    standIn.printStackTrace(new PrintWriter(stackTrace));
    EcsJsonSerializer.serializeException(
        builder, standIn.originalType(), standIn.getMessage(), stackTrace.getBuffer(), false);
    builder.append(',');
  }

  private static void appendObjectField(String key, Object value, StringBuilder builder) {
    builder.append('"');
    JsonUtils.quoteAsString(key, builder);
    builder.append("\":");
    appendObjectValue(value, builder);
    builder.append(',');
  }

  @SuppressWarnings("unchecked")
  private static void appendObjectValue(Object value, StringBuilder builder) {
    if (value instanceof Map<?, ?> map) {
      builder.append('{');
      ((Map<String, Object>) map)
          .forEach((key, child) -> appendObjectField(key, child, builder));
      builder.setLength(builder.length() - 1);
      builder.append('}');
    } else {
      appendValue(value, builder);
    }
  }

  private static void appendField(String key, Object value, StringBuilder builder) {
    builder.append('"');
    JsonUtils.quoteAsString(key, builder);
    builder.append("\":");
    appendValue(value, builder);
    builder.append(',');
  }

  private static List<KeyValuePair> keyValuePairsOf(ILoggingEvent event) {
    List<KeyValuePair> pairs = event.getKeyValuePairs();
    return pairs == null ? List.of() : pairs;
  }

  private static void appendValue(Object value, StringBuilder builder) {
    if (value == null || value == NullValue.INSTANCE) {
      builder.append("null");
    } else if (value instanceof Number number && isFinite(number)) {
      builder.append(number);
    } else {
      builder.append('"');
      JsonUtils.quoteAsString(value.toString(), builder);
      builder.append('"');
    }
  }

  private static boolean isFinite(Number number) {
    return switch (number) {
      case Double d -> Double.isFinite(d);
      case Float f -> Float.isFinite(f);
      default -> true;
    };
  }

  private record MdcEntries(Map<String, String> nested, Map<String, String> flat) {

    private static MdcEntries splitting(Map<String, String> entries) {
      Map<String, String> nested = new LinkedHashMap<>();
      Map<String, String> flat = new LinkedHashMap<>();
      entries.forEach((key, value) -> (isNested(key) ? nested : flat).put(key, value));
      return new MdcEntries(nested, flat);
    }
  }

  private enum NullValue {
    INSTANCE
  }
}
