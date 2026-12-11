package uk.gov.defra.trade.imports.plants.testsupport;

import io.micrometer.core.instrument.DistributionSummary;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import uk.gov.defra.trade.imports.plants.metrics.Dependency;
import uk.gov.defra.trade.imports.plants.metrics.ExternalCall;

public final class ExternalCallMeters {

  public static final ExternalCall MONGODB_INSERT = mongodb("insert");
  public static final ExternalCall MONGODB_FIND = mongodb("find");

  private static final String DURATION = "external.call.duration";
  private static final String FAILURE = "external.call.failure";

  private ExternalCallMeters() {}

  public static ExternalCall mongodb(String operation) {
    return new ExternalCall(Dependency.MONGODB, operation);
  }

  public static long durationSampleCount(MeterRegistry registry, ExternalCall call) {
    return duration(registry, call).count();
  }

  public static double totalDurationMillis(MeterRegistry registry, ExternalCall call) {
    return duration(registry, call).totalTime(TimeUnit.MILLISECONDS);
  }

  public static long failureSampleCount(MeterRegistry registry, ExternalCall call) {
    return failure(registry, call).count();
  }

  public static double failureTotal(MeterRegistry registry, ExternalCall call) {
    return failure(registry, call).totalAmount();
  }

  public static long baselineDurationSampleCount(MeterRegistry registry, ExternalCall call) {
    Timer timer = registry.find(DURATION).tags(tagsOf(call)).timer();
    return timer == null ? 0 : timer.count();
  }

  public static double baselineFailureTotal(MeterRegistry registry, ExternalCall call) {
    DistributionSummary summary = registry.find(FAILURE).tags(tagsOf(call)).summary();
    return summary == null ? 0 : summary.totalAmount();
  }

  public static double availability(MeterRegistry registry, Dependency dependency) {
    return registry
        .get("external.dependency.available")
        .tag("dependency", dependency.tagValue())
        .gauge()
        .value();
  }

  public static Map<String, Object> failureLineFields(String action, Throwable cause) {
    Map<String, Object> fields = new LinkedHashMap<>();
    fields.put("event.category", "external-call");
    fields.put("event.action", action);
    fields.put("event.outcome", "failure");
    fields.put("error.type", cause.getClass().getName());
    fields.put("error.message", cause.getMessage());
    return fields;
  }

  public static Map<String, Object> timedFailureLineFields(
      String action, Duration elapsed, Throwable cause) {
    Map<String, Object> fields = failureLineFields(action, cause);
    fields.put("event.duration", elapsed.toNanos());
    return fields;
  }

  private static Timer duration(MeterRegistry registry, ExternalCall call) {
    return registry.get(DURATION).tags(tagsOf(call)).timer();
  }

  private static DistributionSummary failure(MeterRegistry registry, ExternalCall call) {
    return registry.get(FAILURE).tags(tagsOf(call)).summary();
  }

  private static String[] tagsOf(ExternalCall call) {
    return new String[] {
      "dependency", call.dependency().tagValue(), "operation", call.operation()
    };
  }
}
