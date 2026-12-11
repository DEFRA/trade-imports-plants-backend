package uk.gov.defra.trade.imports.plants.exceptions;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static uk.gov.defra.trade.imports.plants.logging.LogFields.TRACE_ID;
import static uk.gov.defra.trade.imports.plants.testsupport.CapturedLogs.asWrittenByEcsEncoder;
import static uk.gov.defra.trade.imports.plants.testsupport.CapturedLogs.assertOneLineWithFieldsAndCause;
import static uk.gov.defra.trade.imports.plants.testsupport.CapturedLogs.loggedBy;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.spi.ILoggingEvent;
import java.lang.reflect.Method;
import java.net.URI;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;
import org.springframework.core.MethodParameter;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.mock.http.MockHttpInputMessage;
import org.springframework.validation.BindingResult;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import uk.gov.defra.trade.imports.plants.logging.ExceptionWithoutInput;

class GlobalExceptionHandlerTest {

    private GlobalExceptionHandler exceptionHandler;

    @BeforeEach
    void setUp() {
        exceptionHandler = new GlobalExceptionHandler();
        MDC.clear();
    }

    @AfterEach
    void tearDown() {
        MDC.clear();
    }

    @Test
    void handleValidationException_shouldReturnBadRequestWithFieldErrors() {
        String traceId = "test-trace-123";
        MDC.put(TRACE_ID, traceId);

        MethodArgumentNotValidException exception = createValidationException(
            new FieldError("notification", "origin", "must not be null"),
            new FieldError("notification", "commodity", "must not be blank")
        );

        ProblemDetail problemDetail = exceptionHandler.handleValidationException(exception);

        assertThat(problemDetail).isNotNull();
        assertThat(problemDetail.getStatus()).isEqualTo(HttpStatus.BAD_REQUEST.value());
        assertThat(problemDetail.getTitle()).isEqualTo("Validation Error");
        assertThat(problemDetail.getDetail()).isEqualTo("Validation failed for one or more fields");
        assertThat(problemDetail.getType()).isEqualTo(URI.create("https://api.cdp.defra.cloud/problems/validation-error"));
        assertThat(problemDetail.getProperties()).containsKey("traceId");
        assertThat(problemDetail.getProperties().get("traceId")).isEqualTo(traceId);

        @SuppressWarnings("unchecked")
        Map<String, String> errors = (Map<String, String>) problemDetail.getProperties().get("errors");
        assertThat(errors).hasSize(2);
        assertThat(errors.get("origin")).isEqualTo("must not be null");
        assertThat(errors.get("commodity")).isEqualTo("must not be blank");
    }

    @Test
    void handleValidationException_shouldHandleNullTraceId() {
        MethodArgumentNotValidException exception = createValidationException(
            new FieldError("notification", "origin", "must not be null")
        );

        ProblemDetail problemDetail = exceptionHandler.handleValidationException(exception);

        assertThat(problemDetail).isNotNull();
        assertThat(problemDetail.getStatus()).isEqualTo(HttpStatus.BAD_REQUEST.value());
        Map<String, Object> properties = problemDetail.getProperties();
        if (properties != null) {
            assertThat(properties).doesNotContainKey("traceId");
        }
    }

    @Test
    void handleValidationException_shouldLogTheStandInAndNoRejectedValue() {
        MethodArgumentNotValidException exception = createValidationException(
            new FieldError(
                "notification", "origin", "rejected-origin-value", false, null, null, "must not be null"));

        ILoggingEvent line = assertOneLineWithFieldsAndCause(
            loggedBy(GlobalExceptionHandler.class, Level.WARN,
                () -> exceptionHandler.handleValidationException(exception)),
            Level.WARN,
            "Validation error",
            Map.of(),
            ExceptionWithoutInput.class,
            "Exception whose message can quote its input: "
                + MethodArgumentNotValidException.class.getName());

        assertThat(asWrittenByEcsEncoder(line).toString()).doesNotContain("rejected-origin-value");
    }

    @Test
    void handleUnreadableRequestBody_shouldReturnBadRequestWithoutEchoingTheParserMessage() {
        String traceId = "test-trace-321";
        MDC.put(TRACE_ID, traceId);
        HttpMessageNotReadableException exception = unreadableRequestBodyException();

        ProblemDetail problemDetail = exceptionHandler.handleUnreadableRequestBody(exception);

        assertThat(problemDetail).isNotNull();
        assertThat(problemDetail.getStatus()).isEqualTo(HttpStatus.BAD_REQUEST.value());
        assertThat(problemDetail.getTitle()).isEqualTo("Malformed Request");
        assertThat(problemDetail.getType())
            .isEqualTo(URI.create("https://api.cdp.defra.cloud/problems/malformed-request"));
        assertThat(problemDetail.getProperties()).containsEntry("traceId", traceId);
        assertThat(problemDetail.getDetail()).isEqualTo(
            "Request body could not be read. Check the JSON is well-formed, that each date-only "
                + "field is a date, for example 2026-12-12, and that each timestamp is "
                + "an RFC 3339 instant, for example 2026-12-12T00:00:00Z");

        assertThat(problemDetail.getProperties()).doesNotContainKey("errors");

        String[] parserMessageMarkers = {
            "JSON parse error",
            "java.time.LocalDate",
            "DateTimeParseException",
            "1999-07-04T00:00:00Z",
            "NotificationRequest",
            "reference chain"
        };

        assertThat(exception.getMessage()).contains(parserMessageMarkers);
        assertThat(problemDetail.getDetail()).doesNotContain(parserMessageMarkers);
    }

    @Test
    void handleUnreadableRequestBody_shouldLogTheStandInWithoutTheParserMessage() {
        HttpMessageNotReadableException exception = unreadableRequestBodyException();

        List<ILoggingEvent> lines =
            loggedBy(
                GlobalExceptionHandler.class,
                Level.WARN,
                () -> exceptionHandler.handleUnreadableRequestBody(exception));

        ILoggingEvent line = assertOneLineWithFieldsAndCause(
            lines,
            Level.WARN,
            "Unreadable request body",
            Map.of(),
            ExceptionWithoutInput.class,
            "Exception whose message can quote its input: "
                + HttpMessageNotReadableException.class.getName());
        assertThat(line.getThrowableProxy().getCause()).isNull();
    }

    @Test
    void handleUnreadableRequestBody_shouldHandleNullTraceId() {
        HttpMessageNotReadableException exception = unreadableRequestBodyException();

        ProblemDetail problemDetail = exceptionHandler.handleUnreadableRequestBody(exception);

        assertThat(problemDetail).isNotNull();
        assertThat(problemDetail.getStatus()).isEqualTo(HttpStatus.BAD_REQUEST.value());
        Map<String, Object> properties = problemDetail.getProperties();
        if (properties != null) {
            assertThat(properties).doesNotContainKey("traceId");
        }
    }

    private static HttpMessageNotReadableException unreadableRequestBodyException() {
        String parserMessage = "JSON parse error: Cannot deserialize value of type "
            + "`java.time.LocalDate` from String \"1999-07-04T00:00:00Z\": Failed to deserialize "
            + "java.time.LocalDate: (java.time.format.DateTimeParseException) Text "
            + "'1999-07-04T00:00:00Z' could not be parsed, unparsed text found at index 10 "
            + "(through reference chain: "
            + "uk.gov.defra.trade.imports.plants.notification.NotificationRequest[\"arrivalDate\"])";
        return new HttpMessageNotReadableException(
            parserMessage,
            new MockHttpInputMessage(
                "{\"arrivalDate\":\"1999-07-04T00:00:00Z\"}".getBytes(UTF_8)));
    }

    @Test
    void handleNotFoundException_shouldReturnNotFound() {
        String traceId = "test-trace-456";
        MDC.put(TRACE_ID, traceId);
        NotFoundException exception = new NotFoundException("Notification with id 12345 not found");

        ProblemDetail problemDetail = exceptionHandler.handleNotFoundException(exception);

        assertThat(problemDetail).isNotNull();
        assertThat(problemDetail.getStatus()).isEqualTo(HttpStatus.NOT_FOUND.value());
        assertThat(problemDetail.getTitle()).isEqualTo("Resource Not Found");
        assertThat(problemDetail.getDetail()).isEqualTo("Notification with id 12345 not found");
        assertThat(problemDetail.getType()).isEqualTo(URI.create("https://api.cdp.defra.cloud/problems/not-found"));
        assertThat(problemDetail.getProperties()).containsKey("traceId");
        assertThat(problemDetail.getProperties().get("traceId")).isEqualTo(traceId);
    }

    @Test
    void handleNotFoundException_shouldHandleNullTraceId() {
        NotFoundException exception = new NotFoundException("Resource not found");

        ProblemDetail problemDetail = exceptionHandler.handleNotFoundException(exception);

        assertThat(problemDetail).isNotNull();
        assertThat(problemDetail.getStatus()).isEqualTo(HttpStatus.NOT_FOUND.value());
        Map<String, Object> properties = problemDetail.getProperties();
        if (properties != null) {
            assertThat(properties).doesNotContainKey("traceId");
        }
    }

    @Test
    void handleConflictException_shouldReturnConflict() {
        String traceId = "test-trace-789";
        MDC.put(TRACE_ID, traceId);
        ConflictException exception = new ConflictException("Notification with reference DRAFT.IMP.2026.001 already exists");

        ProblemDetail problemDetail = exceptionHandler.handleConflictException(exception);

        assertThat(problemDetail).isNotNull();
        assertThat(problemDetail.getStatus()).isEqualTo(HttpStatus.CONFLICT.value());
        assertThat(problemDetail.getTitle()).isEqualTo("Resource Conflict");
        assertThat(problemDetail.getDetail()).isEqualTo("Notification with reference DRAFT.IMP.2026.001 already exists");
        assertThat(problemDetail.getType()).isEqualTo(URI.create("https://api.cdp.defra.cloud/problems/conflict"));
        assertThat(problemDetail.getProperties()).containsKey("traceId");
        assertThat(problemDetail.getProperties().get("traceId")).isEqualTo(traceId);
    }

    @Test
    void handleConflictException_shouldHandleNullTraceId() {
        ConflictException exception = new ConflictException("Resource conflict");

        ProblemDetail problemDetail = exceptionHandler.handleConflictException(exception);

        assertThat(problemDetail).isNotNull();
        assertThat(problemDetail.getStatus()).isEqualTo(HttpStatus.CONFLICT.value());
        Map<String, Object> properties = problemDetail.getProperties();
        if (properties != null) {
            assertThat(properties).doesNotContainKey("traceId");
        }
    }

    @Test
    void handleException_shouldReturnInternalServerError_forRuntimeException() {
        String traceId = "test-trace-999";
        MDC.put(TRACE_ID, traceId);
        RuntimeException exception = new RuntimeException("Unexpected database error");

        ProblemDetail problemDetail = exceptionHandler.handleException(exception);

        assertThat(problemDetail).isNotNull();
        assertThat(problemDetail.getStatus()).isEqualTo(HttpStatus.INTERNAL_SERVER_ERROR.value());
        assertThat(problemDetail.getTitle()).isEqualTo("Internal Server Error");
        assertThat(problemDetail.getDetail()).isEqualTo("An unexpected error occurred. Please try again later.");
        assertThat(problemDetail.getType()).isEqualTo(URI.create("https://api.cdp.defra.cloud/problems/internal-error"));
        assertThat(problemDetail.getProperties()).containsKey("traceId");
        assertThat(problemDetail.getProperties().get("traceId")).isEqualTo(traceId);
    }

    @Test
    void handleException_shouldReturnInternalServerError_forIllegalStateException() {
        IllegalStateException exception = new IllegalStateException("Invalid state");

        ProblemDetail problemDetail = exceptionHandler.handleException(exception);

        assertThat(problemDetail).isNotNull();
        assertThat(problemDetail.getStatus()).isEqualTo(HttpStatus.INTERNAL_SERVER_ERROR.value());
    }

    @Test
    void handleException_shouldReturnInternalServerError_forIllegalArgumentException() {
        IllegalArgumentException exception = new IllegalArgumentException("Invalid argument");

        ProblemDetail problemDetail = exceptionHandler.handleException(exception);

        assertThat(problemDetail).isNotNull();
        assertThat(problemDetail.getStatus()).isEqualTo(HttpStatus.INTERNAL_SERVER_ERROR.value());
    }

    @Test
    void handleException_shouldHandleNullTraceId() {
        RuntimeException exception = new RuntimeException("Error");

        ProblemDetail problemDetail = exceptionHandler.handleException(exception);

        assertThat(problemDetail).isNotNull();
        assertThat(problemDetail.getStatus()).isEqualTo(HttpStatus.INTERNAL_SERVER_ERROR.value());
        Map<String, Object> properties = problemDetail.getProperties();
        if (properties != null) {
            assertThat(properties).doesNotContainKey("traceId");
        }
    }

    @Test
    void handleForbiddenException_shouldReturnForbiddenWithDetail() {
        String traceId = "test-trace-forbidden-1";
        MDC.put(TRACE_ID, traceId);
        String detail =
            "Cannot read fulfilments for notification with reference number: "
                + "GBN-DP-26-ABC001 organisationId: 5900002";

        ProblemDetail problemDetail =
            exceptionHandler.handleForbiddenException(new ForbiddenException(detail));

        assertThat(problemDetail).isNotNull();
        assertThat(problemDetail.getStatus()).isEqualTo(HttpStatus.FORBIDDEN.value());
        assertThat(problemDetail.getTitle()).isEqualTo("Forbidden");
        assertThat(problemDetail.getDetail()).isEqualTo(detail);
        assertThat(problemDetail.getType())
            .isEqualTo(URI.create("https://api.cdp.defra.cloud/problems/forbidden"));
        assertThat(problemDetail.getProperties()).containsEntry("traceId", traceId);
    }

    @Test
    void handleForbiddenException_shouldLogOneFixedMessageWithTheThrowable() {
        ForbiddenException refusal = new ForbiddenException("Cannot read fulfilments");

        List<ILoggingEvent> lines =
            loggedBy(
                GlobalExceptionHandler.class,
                Level.WARN,
                () -> exceptionHandler.handleForbiddenException(refusal));

        assertOneLineWithFieldsAndCause(
            lines,
            Level.WARN,
            "Forbidden",
            Map.of(),
            ForbiddenException.class,
            "Cannot read fulfilments");
    }

    @Test
    void handleForbiddenException_shouldHandleNullTraceId() {
        ProblemDetail problemDetail =
            exceptionHandler.handleForbiddenException(
                new ForbiddenException("Organisation may not access this resource"));

        assertThat(problemDetail).isNotNull();
        assertThat(problemDetail.getStatus()).isEqualTo(HttpStatus.FORBIDDEN.value());
        Map<String, Object> properties = problemDetail.getProperties();
        assertThat(properties).satisfiesAnyOf(
            p -> assertThat(p).isNull(),
            p -> assertThat(p).doesNotContainKey("traceId"));
    }

    private MethodArgumentNotValidException createValidationException(FieldError... fieldErrors) {
        try {
            Method testMethod = this.getClass().getDeclaredMethod("setUp");
            MethodParameter methodParameter = new MethodParameter(testMethod, -1);

            BindingResult bindingResult = mock(BindingResult.class);
            when(bindingResult.getFieldErrors()).thenReturn(List.of(fieldErrors));

            return new MethodArgumentNotValidException(methodParameter, bindingResult);
        } catch (NoSuchMethodException e) {
            throw new RuntimeException("Failed to create test MethodParameter", e);
        }
    }
}
