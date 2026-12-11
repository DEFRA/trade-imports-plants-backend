package uk.gov.defra.trade.imports.plants.metrics;

import static org.assertj.core.api.Assertions.assertThat;
import static uk.gov.defra.trade.imports.plants.testsupport.CapturedLogs.assertOneLine;
import static uk.gov.defra.trade.imports.plants.testsupport.CapturedLogs.assertOneLineWithFields;
import static uk.gov.defra.trade.imports.plants.testsupport.CapturedLogs.keyValues;
import static uk.gov.defra.trade.imports.plants.testsupport.CapturedLogs.loggedBy;
import static uk.gov.defra.trade.imports.plants.testsupport.ExternalCallMeters.MONGODB_FIND;
import static uk.gov.defra.trade.imports.plants.testsupport.ExternalCallMeters.MONGODB_INSERT;
import static uk.gov.defra.trade.imports.plants.testsupport.ExternalCallMeters.durationSampleCount;
import static uk.gov.defra.trade.imports.plants.testsupport.ExternalCallMeters.failureSampleCount;
import static uk.gov.defra.trade.imports.plants.testsupport.ExternalCallMeters.failureTotal;
import static uk.gov.defra.trade.imports.plants.testsupport.ExternalCallMeters.timedFailureLineFields;
import static uk.gov.defra.trade.imports.plants.testsupport.ExternalCallMeters.totalDurationMillis;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.spi.ILoggingEvent;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class ExternalCallRecorderTest {

  private final SimpleMeterRegistry meterRegistry = new SimpleMeterRegistry();
  private final ExternalCallRecorder recorder = new ExternalCallRecorder(meterRegistry);

  @Test
  void recordSuccess_shouldRecordTheDurationAndAZeroFailure() {
    recorder.recordSuccess(MONGODB_INSERT, Duration.ofMillis(7));

    assertThat(durationSampleCount(meterRegistry, MONGODB_INSERT)).isEqualTo(1);
    assertThat(totalDurationMillis(meterRegistry, MONGODB_INSERT)).isEqualTo(7);
    assertThat(failureSampleCount(meterRegistry, MONGODB_INSERT)).isEqualTo(1);
    assertThat(failureTotal(meterRegistry, MONGODB_INSERT)).isZero();
  }

  @Test
  void recordFailure_shouldRecordTheDurationAndAFailureOfOne() {
    recorder.recordFailure(MONGODB_FIND, Duration.ofMillis(3), new IllegalStateException());

    assertThat(durationSampleCount(meterRegistry, MONGODB_FIND)).isEqualTo(1);
    assertThat(totalDurationMillis(meterRegistry, MONGODB_FIND)).isEqualTo(3);
    assertThat(failureSampleCount(meterRegistry, MONGODB_FIND)).isEqualTo(1);
    assertThat(failureTotal(meterRegistry, MONGODB_FIND)).isEqualTo(1);
  }

  @Test
  void recordSuccess_shouldLogOneInfoLineWithTheEventFieldsAndANanosecondDuration() {
    List<ILoggingEvent> lines =
        loggedBy(
            ExternalCallRecorder.class,
            () -> recorder.recordSuccess(MONGODB_INSERT, Duration.ofMillis(2)));

    ILoggingEvent line =
        assertOneLine(lines, Level.INFO, "External call succeeded");
    assertThat(keyValues(line))
        .containsEntry("event.category", "external-call")
        .containsEntry("event.action", "mongodb/insert")
        .containsEntry("event.outcome", "success")
        .containsEntry("event.duration", 2_000_000L);
  }

  @Test
  void recordFailure_shouldLogOneWarnLineWithTheCausesClassAndMessageAndNoStackTrace() {
    IllegalStateException cause = new IllegalStateException("The collection does not exist");

    List<ILoggingEvent> lines =
        loggedBy(
            ExternalCallRecorder.class,
            () -> recorder.recordFailure(MONGODB_FIND, Duration.ofMillis(4), cause));

    assertOneLineWithFields(
        lines,
        Level.WARN,
        "External call failed",
        timedFailureLineFields("mongodb/find", Duration.ofMillis(4), cause));
  }

  @Test
  void recordFailure_shouldLeaveOutTheErrorMessage_whenTheCauseHasNone() {
    List<ILoggingEvent> lines =
        loggedBy(
            ExternalCallRecorder.class,
            () ->
                recorder.recordFailure(
                    MONGODB_FIND, Duration.ofMillis(4), new IllegalStateException()));

    assertOneLineWithFields(
        lines,
        Level.WARN,
        "External call failed",
        Map.of(
            "event.category", "external-call",
            "event.action", "mongodb/find",
            "event.outcome", "failure",
            "event.duration", 4_000_000L,
            "error.type", "java.lang.IllegalStateException"));
  }
}
