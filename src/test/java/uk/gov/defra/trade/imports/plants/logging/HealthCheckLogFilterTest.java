package uk.gov.defra.trade.imports.plants.logging;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.classic.spi.LoggingEvent;
import ch.qos.logback.core.spi.FilterReply;
import java.util.Map;
import org.junit.jupiter.api.Test;

class HealthCheckLogFilterTest {

  private final HealthCheckLogFilter filter = new HealthCheckLogFilter();

  @Test
  void decide_shouldDeny_whenTheRequestPathIsTheHealthCheck() {
    assertThat(filter.decide(eventForPath("/health"))).isEqualTo(FilterReply.DENY);
  }

  @Test
  void decide_shouldStayNeutral_whenTheRequestPathIsAnotherPage() {
    assertThat(filter.decide(eventForPath("/notifications"))).isEqualTo(FilterReply.NEUTRAL);
  }

  @Test
  void decide_shouldStayNeutral_whenTheLineHasNoRequestPath() {
    assertThat(filter.decide(eventWithMdc(Map.of()))).isEqualTo(FilterReply.NEUTRAL);
  }

  @Test
  void decide_shouldStayNeutral_whenTheHealthPathIsUnderAnotherKey() {
    assertThat(filter.decide(eventWithMdc(Map.of("url.full", "http://localhost/health"))))
        .isEqualTo(FilterReply.NEUTRAL);
  }

  @Test
  void decide_shouldStayNeutral_whenTheLineHasNoMdc() {
    ILoggingEvent event = mock(ILoggingEvent.class);
    when(event.getMDCPropertyMap()).thenReturn(null);

    assertThat(filter.decide(event)).isEqualTo(FilterReply.NEUTRAL);
  }

  @Test
  void decide_shouldStayNeutral_whenAWarningIsLoggedForTheHealthCheck() {
    assertThat(filter.decide(eventForPath("/health", Level.WARN))).isEqualTo(FilterReply.NEUTRAL);
  }

  @Test
  void decide_shouldDeny_whenAnInfoLineIsLoggedForTheHealthCheck() {
    assertThat(filter.decide(eventForPath("/health", Level.INFO))).isEqualTo(FilterReply.DENY);
  }

  private static ILoggingEvent eventForPath(String path) {
    return eventForPath(path, Level.INFO);
  }

  private static ILoggingEvent eventForPath(String path, Level level) {
    return eventWithMdc(Map.of(LogFields.URL_PATH, path), level);
  }

  private static ILoggingEvent eventWithMdc(Map<String, String> mdc) {
    return eventWithMdc(mdc, Level.INFO);
  }

  private static ILoggingEvent eventWithMdc(Map<String, String> mdc, Level level) {
    LoggingEvent event = new LoggingEvent();
    event.setLevel(level);
    event.setMDCPropertyMap(mdc);
    return event;
  }
}
