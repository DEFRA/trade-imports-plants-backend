package uk.gov.defra.trade.imports.plants.logging;

import org.slf4j.spi.LoggingEventBuilder;

/**
 * The ECS field names a log line carries, as key-value pairs or MDC entries, the names its tenant
 * message gives shared values, and helpers that add a value to a line unless it is null.
 */
public final class LogFields {

  public static final String EVENT_REFERENCE = "event.reference";
  public static final String EVENT_REASON = "event.reason";
  public static final String TENANT_ID = "tenant.id";
  public static final String USER_ID = "user.id";
  public static final String TENANT_MESSAGE = "tenant.message";
  public static final String HTTP_REQUEST_METHOD = "http.request.method";
  public static final String URL_PATH = "url.path";
  public static final String TRACE_ID = "trace.id";
  public static final String EVENT_CATEGORY = "event.category";
  public static final String EVENT_ACTION = "event.action";
  public static final String EVENT_OUTCOME = "event.outcome";
  public static final String EVENT_DURATION = "event.duration";
  public static final String HTTP_RESPONSE_STATUS_CODE = "http.response.status_code";
  public static final String ERROR_TYPE = "error.type";
  public static final String ERROR_MESSAGE = "error.message";
  public static final String NOTIFICATION_COUNT = "notificationCount";

  private LogFields() {}

  /** Adds the user id to the line, unless the id is null. */
  public static LoggingEventBuilder withUserId(LoggingEventBuilder line, String userId) {
    return userId == null ? line : line.addKeyValue(USER_ID, userId);
  }

  /** Adds the reference to the line as its event reference, unless the reference is null. */
  public static LoggingEventBuilder withReference(LoggingEventBuilder line, String referenceNumber) {
    return referenceNumber == null ? line : line.addKeyValue(EVENT_REFERENCE, referenceNumber);
  }

  /** Adds the text to the line as its tenant message, unless the text is null. */
  public static LoggingEventBuilder withTenantMessage(
      LoggingEventBuilder line, String tenantMessage) {
    return tenantMessage == null ? line : line.addKeyValue(TENANT_MESSAGE, tenantMessage);
  }

  /** Adds the reason to the line as its event reason, unless the reason is null. */
  public static LoggingEventBuilder withReason(LoggingEventBuilder builder, String reason) {
    return reason == null ? builder : builder.addKeyValue(EVENT_REASON, reason);
  }
}
