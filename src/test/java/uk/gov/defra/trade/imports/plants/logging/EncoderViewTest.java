package uk.gov.defra.trade.imports.plants.logging;

import static org.assertj.core.api.Assertions.assertThat;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.LoggerContext;
import ch.qos.logback.classic.spi.LoggingEvent;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.slf4j.Marker;
import org.slf4j.MarkerFactory;
import org.slf4j.event.KeyValuePair;

class EncoderViewTest {

  private static final Map<String, String> NESTED_MDC = Map.of(LogFields.TRACE_ID, "t-1");
  private static final Map<String, String> FLAT_MDC = Map.of("cloud.region", "eu-west-2");

  private LoggingEvent original;
  private EncoderView event;

  @BeforeEach
  void setUp() {
    original = eventWith(null);
    original.addMarker(MarkerFactory.getMarker("AUDIT"));
    original.setTimeStamp(1_700_000_000_123L);
    original.setSequenceNumber(7L);
    event = new EncoderView(original, NESTED_MDC, FLAT_MDC);
  }

  @Test
  void getMdc_shouldReturnTheFlatMdcInPlaceOfTheOriginals() {
    assertThat(event.getMdc()).isEqualTo(FLAT_MDC);
    assertThat(event.getMDCPropertyMap()).isEqualTo(FLAT_MDC);
  }

  @Test
  void getThreadNameAndLoggerName_shouldBeNull() {
    assertThat(event.getThreadName()).isNull();
    assertThat(event.getLoggerName()).isNull();
  }

  @Test
  void getKeyValuePairs_shouldBeEmpty() {
    original.addKeyValuePair(new KeyValuePair("tenant.message", "x"));

    assertThat(event.getKeyValuePairs()).isEmpty();
  }

  @Test
  void getLevelAndMessages_shouldComeFromTheOriginalEvent() {
    assertThat(event.getLevel()).isEqualTo(Level.WARN);
    assertThat(event.getMessage()).isEqualTo("Hello {}");
    assertThat(event.getArgumentArray()).containsExactly("world");
    assertThat(event.getFormattedMessage()).isEqualTo("Hello world");
  }

  @Test
  void getTimingAndSequence_shouldComeFromTheOriginalEvent() {
    assertThat(event.getTimeStamp()).isEqualTo(1_700_000_000_123L);
    assertThat(event.getNanoseconds()).isEqualTo(original.getNanoseconds());
    assertThat(event.getSequenceNumber()).isEqualTo(7L);
  }

  @Test
  void getMarkerList_shouldComeFromTheOriginalEvent() {
    assertThat(event.getMarkerList()).extracting(Marker::getName).containsExactly("AUDIT");
  }

  @Test
  void getThrowableProxy_shouldBeTheOriginalsThrowable_whenItIsNotAStandIn() {
    LoggingEvent failing = eventWith(new IllegalStateException("boom"));

    EncoderView view = new EncoderView(failing, NESTED_MDC, FLAT_MDC);

    assertThat(view.getThrowableProxy().getMessage()).isEqualTo("boom");
    assertThat(view.standIn()).isEmpty();
  }

  @Test
  void getThrowableProxy_shouldBeNullAndTheStandInHeldApart_whenTheThrowableIsAStandIn() {
    ExceptionWithoutInput standIn =
        ExceptionWithoutInput.standingInFor(new IllegalArgumentException("secret input"));
    LoggingEvent failing = eventWith(standIn);

    EncoderView view = new EncoderView(failing, NESTED_MDC, FLAT_MDC);

    assertThat(view.getThrowableProxy()).isNull();
    assertThat(view.standIn()).containsSame(standIn);
  }

  @Test
  void nestedMdc_shouldHoldTheEntriesTheEncoderNests() {
    assertThat(event.nestedMdc()).isEqualTo(NESTED_MDC);
  }

  private static LoggingEvent eventWith(Throwable throwable) {
    Logger logger = new LoggerContext().getLogger("some.logger");
    return new LoggingEvent(
        Logger.class.getName(), logger, Level.WARN, "Hello {}", throwable, new Object[] {"world"});
  }
}
