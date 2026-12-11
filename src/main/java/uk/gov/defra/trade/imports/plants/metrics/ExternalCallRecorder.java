package uk.gov.defra.trade.imports.plants.metrics;

import io.micrometer.core.instrument.DistributionSummary;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Tags;
import io.micrometer.core.instrument.Timer;
import java.time.Duration;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.slf4j.event.Level;
import org.slf4j.spi.LoggingEventBuilder;
import org.springframework.stereotype.Component;
import uk.gov.defra.trade.imports.plants.logging.LogFields;

/**
 * Records each call to a dependency as the timer {@code external.call.duration} and the
 * distribution summary {@code external.call.failure} (1 for a failure, 0 for a success), both
 * tagged {@code dependency} and {@code operation}, and logs it with the ECS {@code event.*} fields.
 * A failure's line also carries the throwable.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class ExternalCallRecorder {

  private final MeterRegistry meterRegistry;

  /**
   * Records a call that succeeded.
   *
   * @param call the call made
   * @param elapsed how long the call took
   */
  public void recordSuccess(ExternalCall call, Duration elapsed) {
    durationOf(call).record(elapsed);
    failureOf(call).record(0);
    logCall(Level.INFO, call, "success", elapsed, null, "External call succeeded");
  }

  /**
   * Records a call that failed.
   *
   * @param call the call made
   * @param elapsed how long the call took
   * @param cause why it failed
   */
  public void recordFailure(ExternalCall call, Duration elapsed, Throwable cause) {
    durationOf(call).record(elapsed);
    failureOf(call).record(1);
    logCall(Level.WARN, call, "failure", elapsed, cause, "External call failed");
  }

  private Timer durationOf(ExternalCall call) {
    return Timer.builder("external.call.duration").tags(tagsOf(call)).register(meterRegistry);
  }

  private DistributionSummary failureOf(ExternalCall call) {
    return DistributionSummary.builder("external.call.failure")
        .tags(tagsOf(call))
        .register(meterRegistry);
  }

  private static Tags tagsOf(ExternalCall call) {
    return Tags.of(call.dependency().tag()).and("operation", call.operation());
  }

  private static void logCall(
      Level level,
      ExternalCall call,
      String outcome,
      Duration elapsed,
      Throwable cause,
      String message) {
    String action = call.dependency().tagValue() + "/" + call.operation();
    LoggingEventBuilder line =
        log.atLevel(level)
            .addKeyValue(LogFields.EVENT_CATEGORY, "external-call")
            .addKeyValue(LogFields.EVENT_ACTION, action)
            .addKeyValue(LogFields.EVENT_OUTCOME, outcome)
            .addKeyValue(LogFields.EVENT_DURATION, elapsed.toNanos());
    if (cause != null) {
      line.addKeyValue(LogFields.ERROR_TYPE, cause.getClass().getName());
      if (cause.getMessage() != null) {
        line.addKeyValue(LogFields.ERROR_MESSAGE, cause.getMessage());
      }
    }
    line.log(message);
  }
}
