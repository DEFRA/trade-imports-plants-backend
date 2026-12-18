package uk.gov.defra.trade.imports.plants.notification;

import io.micrometer.core.annotation.Timed;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.constraints.Min;
import java.util.List;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import uk.gov.defra.trade.imports.plants.filter.RequestTracingFilter;
import uk.gov.defra.trade.imports.plants.logging.LogFields;
import uk.gov.defra.trade.imports.plants.logging.NamedValuesText;

/**
 * The notification endpoints the administration service calls, which act across organisations
 * rather than within one. Every route declared here is named by {@code AdminNotificationRoutes}.
 */
@RestController
@RequestMapping("/notifications")
@Tag(name = "Notification admin API",
    description = "Privileged notification operations for the plants journey")
@Slf4j
@RequiredArgsConstructor
@Validated
public class AdminNotificationController {

    private final NotificationService notificationService;

    @GetMapping("/reference-numbers")
    @Operation(summary = "List notification reference numbers",
        description = "Returns a paginated list of notification reference numbers without loading full documents")
    @ApiResponse(responseCode = "200", description = "Paginated reference numbers returned",
        content = @Content(schema = @Schema(implementation = ReferenceNumberPageResponse.class)))
    @Timed("controller.getAllReferenceNumbers.time")
    public ReferenceNumberPageResponse findAllReferenceNumbers(
        @RequestParam(defaultValue = "0") @Min(0) int page) {
        LogFields.withTenantMessage(log.atDebug(), NamedValuesText.of("page", page))
            .log("Reference numbers page requested");
        return notificationService.findAllReferenceNumbers(page);
    }

    @DeleteMapping
    @Operation(summary = "Delete notifications", description = "Hard-deletes notifications by reference numbers")
    @ApiResponse(responseCode = "204", description = "Notifications deleted")
    @ApiResponse(responseCode = "400", description = "No reference numbers supplied", content = @Content)
    @ApiResponse(responseCode = "401", description = "Unauthorised", content = @Content)
    @ApiResponse(responseCode = "404", description = "At least one reference number does not exist", content = @Content)
    @Timed("controller.deleteNotifications.time")
    public ResponseEntity<Void> delete(@RequestBody List<String> referenceNumbers,
        @RequestHeader(RequestTracingFilter.TRACE_ID_HEADER_PROPERTY) String traceId,
        @RequestHeader(NotificationController.HEADER_USER_ID) String userId) {
        if (referenceNumbers == null || referenceNumbers.isEmpty()) {
            return ResponseEntity.badRequest().build();
        }
        LogFields.withUserId(
                LogFields.withTenantMessage(
                    log.atInfo(),
                    NamedValuesText.of(NotificationLogFields.NOTIFICATION_COUNT, referenceNumbers.size())),
                userId)
            .log("Delete of notifications requested");
        notificationService.deleteByReferenceNumbers(referenceNumbers, new AuditContext(traceId, userId));
        return ResponseEntity.noContent().build();
    }

    @DeleteMapping("/all")
    @Operation(summary = "Delete every notification",
        description = "Hard-deletes every notification in the journey, whatever its status, and answers with how many went")
    @ApiResponse(responseCode = "200", description = "Notifications deleted",
        content = @Content(schema = @Schema(implementation = DeleteAllResponse.class)))
    @ApiResponse(responseCode = "401", description = "Unauthorised", content = @Content)
    @Timed("controller.deleteAllNotifications.time")
    public ResponseEntity<DeleteAllResponse> deleteAll(
        @RequestHeader(RequestTracingFilter.TRACE_ID_HEADER_PROPERTY) String traceId,
        @RequestHeader(NotificationController.HEADER_USER_ID) String userId) {
        LogFields.withUserId(log.atInfo(), userId).log("Delete of all notifications requested");
        int notificationsDeleted = notificationService.deleteAll(new AuditContext(traceId, userId));
        return ResponseEntity.ok(new DeleteAllResponse(notificationsDeleted));
    }
}
