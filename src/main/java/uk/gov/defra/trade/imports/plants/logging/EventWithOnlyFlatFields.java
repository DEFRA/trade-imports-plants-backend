package uk.gov.defra.trade.imports.plants.logging;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.classic.spi.IThrowableProxy;
import ch.qos.logback.classic.spi.LoggerContextVO;
import ch.qos.logback.classic.spi.ThrowableProxy;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.slf4j.Marker;
import org.slf4j.event.KeyValuePair;

record EventWithOnlyFlatFields(
    ILoggingEvent original, Map<String, String> nestedMdc, Map<String, String> flatMdc)
    implements ILoggingEvent {

  @Override
  public String getThreadName() {
    return null;
  }

  @Override
  public String getLoggerName() {
    return null;
  }

  @Override
  public Map<String, String> getMDCPropertyMap() {
    return flatMdc;
  }

  @Override
  public Map<String, String> getMdc() {
    return flatMdc;
  }

  @Override
  public List<KeyValuePair> getKeyValuePairs() {
    return List.of();
  }

  @Override
  public Level getLevel() {
    return original.getLevel();
  }

  @Override
  public String getMessage() {
    return original.getMessage();
  }

  @Override
  public Object[] getArgumentArray() {
    return original.getArgumentArray();
  }

  @Override
  public String getFormattedMessage() {
    return original.getFormattedMessage();
  }

  @Override
  public LoggerContextVO getLoggerContextVO() {
    return original.getLoggerContextVO();
  }

  @Override
  public IThrowableProxy getThrowableProxy() {
    return standIn().isPresent() ? null : original.getThrowableProxy();
  }

  Optional<ExceptionWithoutInput> standIn() {
    if (original.getThrowableProxy() instanceof ThrowableProxy proxy
        && proxy.getThrowable() instanceof ExceptionWithoutInput standIn) {
      return Optional.of(standIn);
    }
    return Optional.empty();
  }

  @Override
  public StackTraceElement[] getCallerData() {
    return original.getCallerData();
  }

  @Override
  public boolean hasCallerData() {
    return original.hasCallerData();
  }

  @Override
  public List<Marker> getMarkerList() {
    return original.getMarkerList();
  }

  @Override
  public long getTimeStamp() {
    return original.getTimeStamp();
  }

  @Override
  public int getNanoseconds() {
    return original.getNanoseconds();
  }

  @Override
  public long getSequenceNumber() {
    return original.getSequenceNumber();
  }

  @Override
  public void prepareForDeferredProcessing() {
    original.prepareForDeferredProcessing();
  }
}
