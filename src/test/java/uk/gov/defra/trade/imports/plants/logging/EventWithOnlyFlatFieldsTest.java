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

class EventWithOnlyFlatFieldsTest {

  private static final Map<String, String> FLAT_MDC = Map.of(LogFields.TRACE_ID, "t-1");

  private LoggingEvent original;
  private EventWithOnlyFlatFields event;

  @BeforeEach
  void setUp() {
    Logger logger = new LoggerContext().getLogger("some.logger");
    original =
        new LoggingEvent(
            Logger.class.getName(), logger, Level.WARN, "Hello {}", null, new Object[] {"world"});
    original.addMarker(MarkerFactory.getMarker("AUDIT"));
    original.setTimeStamp(1_700_000_000_123L);
    original.setSequenceNumber(7L);
    event = new EventWithOnlyFlatFields(original, Map.of(), FLAT_MDC);
  }

  @Test
  void getMdc_shouldReturnTheFlatMdcInPlaceOfTheOriginals() {
    assertThat(event.getMdc()).isEqualTo(FLAT_MDC);
    assertThat(event.getMDCPropertyMap()).isEqualTo(FLAT_MDC);
  }

  @Test
  void getThreadNameAndLoggerName_shouldBeNullSoTheEncoderLeavesThemOut() {
    assertThat(event.getThreadName()).isNull();
    assertThat(event.getLoggerName()).isNull();
  }

  @Test
  void getKeyValuePairs_shouldBeEmptySoTheEncoderWritesNoneOfThem() {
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
  void getThrowableProxy_shouldComeFromTheOriginalEvent() {
    Logger logger = new LoggerContext().getLogger("some.logger");
    LoggingEvent failing =
        new LoggingEvent(
            Logger.class.getName(),
            logger,
            Level.ERROR,
            "Failed",
            new IllegalStateException("boom"),
            null);

    EventWithOnlyFlatFields wrapper = new EventWithOnlyFlatFields(failing, Map.of(), FLAT_MDC);

    assertThat(wrapper.getThrowableProxy().getMessage()).isEqualTo("boom");
  }
}
