package uk.gov.defra.trade.imports.plants.notification;

import io.micrometer.core.annotation.Timed;
import java.time.Clock;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.domain.Sort.Direction;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import uk.gov.defra.trade.imports.plants.audit.Action;
import uk.gov.defra.trade.imports.plants.audit.Audit;
import uk.gov.defra.trade.imports.plants.audit.AuditRepository;
import uk.gov.defra.trade.imports.plants.audit.Result;
import uk.gov.defra.trade.imports.plants.configuration.NotificationTtlConfig;
import uk.gov.defra.trade.imports.plants.exceptions.BadRequestException;
import uk.gov.defra.trade.imports.plants.exceptions.ForbiddenException;
import uk.gov.defra.trade.imports.plants.exceptions.NotFoundException;
import uk.gov.defra.trade.imports.plants.logging.LogFields;
import uk.gov.defra.trade.imports.plants.logging.NamedValuesText;

/**
 * Owns the notification lifecycle: the DRAFT / SUBMITTED / AMEND / DELETED status machine,
 * optimistic concurrency on {@code concurrencyToken}, reference-number generation with retry,
 * amend baselines, non-prod expiry stamping and hard deletion with an audit record.
 */
@Service
@Slf4j
public class NotificationService {

    private static final String CANNOT_FIND_NOTIFICATION_WITH_REFERENCE_NUMBER =
        "Cannot find notification with reference number: ";

    private final NotificationRepository notificationRepository;
    private final AuditRepository auditRepository;
    private final NotificationCopyMapper notificationCopyMapper;
    private final NotificationContentMapper notificationContentMapper;
    private final ReferenceNumberGenerator referenceNumberGenerator;
    private final NotificationTtlConfig ttlConfig;
    private final Clock clock;
    private final int listPageSize;
    private final int adminPageSize;

    public NotificationService(
        NotificationRepository notificationRepository,
        AuditRepository auditRepository,
        NotificationCopyMapper notificationCopyMapper,
        NotificationContentMapper notificationContentMapper,
        ReferenceNumberGenerator referenceNumberGenerator,
        NotificationTtlConfig ttlConfig,
        Clock clock,
        @Value("${notification.list.page-size}") int listPageSize,
        @Value("${notification.admin.page-size}") int adminPageSize) {
        this.notificationRepository = notificationRepository;
        this.auditRepository = auditRepository;
        this.notificationCopyMapper = notificationCopyMapper;
        this.notificationContentMapper = notificationContentMapper;
        this.referenceNumberGenerator = referenceNumberGenerator;
        this.ttlConfig = ttlConfig;
        this.clock = clock;
        this.listPageSize = listPageSize;
        this.adminPageSize = adminPageSize;
    }

    /** Creates a notification when the DTO carries no reference number, otherwise updates that one. */
    @Timed("service.saveNotification.time")
    public NotificationAggregate saveNotification(NotificationDto notificationDto, String organisationId) {
        String referenceNumber = notificationDto.getReferenceNumber();
        if (referenceNumber == null || referenceNumber.isBlank()) {
            return createNotification(notificationDto, organisationId);
        }
        return replaceContent(referenceNumber, notificationDto, organisationId);
    }

    /** Replaces the content of a DRAFT or AMEND notification, and refuses any other status. */
    @Transactional
    @Timed("service.replace.time")
    public NotificationAggregate replace(String referenceNumber, NotificationDto dto, String organisationId) {
        return replaceContent(referenceNumber, dto, organisationId);
    }

    private NotificationAggregate replaceContent(
        String referenceNumber, NotificationDto dto, String organisationId) {
        NotificationAggregate notificationAggregate = requireTraderNotification(referenceNumber, organisationId);
        if (notificationAggregate.getStatus() != NotificationStatus.DRAFT
            && notificationAggregate.getStatus() != NotificationStatus.AMEND) {
            throw new BadRequestException(
                "Cannot replace notification content with status: " + notificationAggregate.getStatus());
        }
        if (dto.getConcurrencyToken() == null) {
            throw new BadRequestException("concurrencyToken is required to replace a notification");
        }
        notificationAggregate.setConcurrencyToken(dto.getConcurrencyToken());
        LogFields.withReference(log.atInfo(), referenceNumber).log("Updating notification");
        replaceFulfilmentsEnsuringNotification(dto, notificationAggregate);
        return saveWithStatus(notificationAggregate, notificationAggregate.getStatus());
    }

    /** Creates a new DRAFT copied from an existing notification. */
    @Transactional
    @Timed("service.copyNotification.time")
    public NotificationAggregate copyNotification(
        String referenceNumber, Long expectedConcurrencyToken, String organisationId) {
        NotificationAggregate source = requireTraderNotification(referenceNumber, organisationId);
        if (source.getStatus() != NotificationStatus.DRAFT
            && source.getStatus() != NotificationStatus.SUBMITTED
            && source.getStatus() != NotificationStatus.AMEND) {
            throw new BadRequestException("Cannot copy notification with status: " + source.getStatus());
        }
        if (expectedConcurrencyToken == null || source.getConcurrencyToken() == null) {
            throw new IllegalStateException(
                "Cannot check copy source concurrencyToken for " + referenceNumber
                    + ": expectedConcurrencyToken=" + expectedConcurrencyToken
                    + ", source.concurrencyToken=" + source.getConcurrencyToken());
        }
        if (!source.getConcurrencyToken().equals(expectedConcurrencyToken)) {
            throw new OptimisticLockingFailureException(
                "Copy source " + referenceNumber + " has advanced from expected concurrencyToken "
                    + expectedConcurrencyToken + " to " + source.getConcurrencyToken());
        }
        LogFields.withReference(log.atInfo(), referenceNumber).log("Copying notification");
        return createNotification(notificationCopyMapper.toCopyDto(source), organisationId);
    }

    /**
     * Returns the fulfilment view for a notification owned by the caller's organisation.
     *
     * @throws ForbiddenException when the reference exists under another organisation
     * @throws NotFoundException when no notification exists with the reference
     */
    @Timed("service.findFulfilmentsView.time")
    public NotificationFulfilmentsView findFulfilmentsView(String referenceNumber, String organisationId) {
        Optional<NotificationFulfilmentsView> scoped =
            notificationRepository.findFulfilmentsViewByReferenceNumberAndOrganisationId(
                referenceNumber, organisationId);
        if (scoped.isPresent()) {
            return scoped.get();
        }
        if (notificationRepository.existsByReferenceNumber(referenceNumber)) {
            logAccessDenied(referenceNumber);
            throw new ForbiddenException(
                "Cannot read fulfilments for notification with reference number: "
                    + referenceNumber + " organisationId: " + organisationId);
        }
        logNotFound(referenceNumber);
        throw new NotFoundException(CANNOT_FIND_NOTIFICATION_WITH_REFERENCE_NUMBER + referenceNumber);
    }

    @Timed("service.findDashboardPage.time")
    public NotificationPageResponse findDashboardPage(
        int page, String sort, String referenceNumber, String organisationId) {
        List<NotificationStatus> dashboardStatuses = List.of(
            NotificationStatus.DRAFT, NotificationStatus.SUBMITTED, NotificationStatus.AMEND);
        var pageable = PageRequest.of(page - 1, listPageSize, NotificationSort.toSort(sort));

        String trimmedReferenceNumber = trimToNull(referenceNumber);
        if (trimmedReferenceNumber != null) {
            LogFields.withReference(log.atDebug(), trimmedReferenceNumber)
                .log("Fetching notification by reference for dashboard");
            Page<NotificationView> matched = notificationRepository
                .findViewByReferenceNumberAndStatusInAndOrganisationId(
                    trimmedReferenceNumber, dashboardStatuses, organisationId)
                .<Page<NotificationView>>map(notification ->
                    new PageImpl<>(List.of(notification), pageable, 1))
                .orElseGet(() -> Page.empty(pageable));
            LogFields.withTenantMessage(
                    LogFields.withReference(log.atDebug(), trimmedReferenceNumber),
                    NamedValuesText.of(NotificationLogFields.NOTIFICATION_COUNT, matched.getNumberOfElements()))
                .log("Found notifications for reference");
            return NotificationPageResponse.from(matched);
        }

        LogFields.withTenantMessage(
                log.atDebug(), NamedValuesText.of("page", page, "pageSize", listPageSize, "sort", sort))
            .log("Fetching notifications page");
        Page<NotificationView> result = notificationRepository.findAllViewByStatusInAndOrganisationId(
            dashboardStatuses, organisationId, pageable);
        LogFields.withTenantMessage(
                log.atDebug(), NamedValuesText.of(
                    NotificationLogFields.NOTIFICATION_COUNT, result.getNumberOfElements(),
                    "page", result.getNumber() + 1,
                    "totalPages", result.getTotalPages()))
            .log("Found notifications on page");
        return NotificationPageResponse.from(result);
    }

    /** DRAFT or AMEND to SUBMITTED. A re-submission from AMEND clears the amend baselines. */
    @Transactional
    @Timed("service.submitNotification.time")
    public NotificationAggregate submitNotification(String referenceNumber, String organisationId) {
        NotificationAggregate notificationAggregate =
            requireTraderNotification(referenceNumber, organisationId);

        if (notificationAggregate.getStatus() != NotificationStatus.DRAFT
            && notificationAggregate.getStatus() != NotificationStatus.AMEND) {
            throw new BadRequestException(
                "Cannot submit notification with status: " + notificationAggregate.getStatus());
        }

        applySubmission(notificationAggregate);
        return saveWithStatus(notificationAggregate, NotificationStatus.SUBMITTED);
    }

    /** SUBMITTED to AMEND, snapshotting the current content and fulfilments as the restore point. */
    @Transactional
    @Timed("service.amendNotification.time")
    public NotificationAggregate amendNotification(String referenceNumber, String organisationId) {
        NotificationAggregate notificationAggregate =
            requireTraderNotification(referenceNumber, organisationId);

        if (notificationAggregate.getStatus() != NotificationStatus.SUBMITTED) {
            throw new BadRequestException(
                "Cannot amend notification with status: " + notificationAggregate.getStatus());
        }

        notificationAggregate.setSubmittedNotificationBaseline(
            notificationContentMapper.deepClone(notificationAggregate.getNotification()));
        notificationAggregate.setSubmittedFulfilmentsBaseline(
            Fulfilments.deepCopy(notificationAggregate.getFulfilments()));

        return saveWithStatus(notificationAggregate, NotificationStatus.AMEND);
    }

    /** AMEND back to SUBMITTED, restoring the snapshot taken when the amendment started. */
    @Transactional
    @Timed("service.cancelAmendNotification.time")
    public NotificationAggregate cancelAmendNotification(String referenceNumber, String organisationId) {
        NotificationAggregate notificationAggregate =
            requireTraderNotification(referenceNumber, organisationId);

        if (notificationAggregate.getStatus() != NotificationStatus.AMEND) {
            throw new BadRequestException(
                "Cannot cancel amendment for notification with status: " + notificationAggregate.getStatus());
        }
        if (notificationAggregate.getSubmittedNotificationBaseline() == null) {
            throw new BadRequestException(
                "Cannot cancel amendment: no submitted baseline stored for notification");
        }

        notificationAggregate.setNotification(
            notificationContentMapper.deepClone(notificationAggregate.getSubmittedNotificationBaseline()));
        notificationAggregate.setSubmittedNotificationBaseline(null);
        notificationAggregate.setFulfilments(
            Fulfilments.deepCopy(notificationAggregate.getSubmittedFulfilmentsBaseline()));
        notificationAggregate.setSubmittedFulfilmentsBaseline(null);
        return saveWithStatus(notificationAggregate, NotificationStatus.SUBMITTED);
    }

    private NotificationAggregate saveWithStatus(NotificationAggregate notificationAggregate,
        NotificationStatus targetStatus) {
        NotificationStatus previousStatus = notificationAggregate.getStatus();
        notificationAggregate.setStatus(targetStatus);
        notificationAggregate.setUpdated(clock.instant());
        NotificationAggregate saved = notificationRepository.save(notificationAggregate);
        if (previousStatus != null && previousStatus != targetStatus) {
            LogFields.withTenantMessage(
                    LogFields.withReference(log.atInfo(), saved.getReferenceNumber()),
                    NamedValuesText.of("fromStatus", previousStatus, "toStatus", targetStatus))
                .log("Notification status changed");
        }
        return saved;
    }

    private void applySubmission(NotificationAggregate notificationAggregate) {
        if (notificationAggregate.getStatus() == NotificationStatus.AMEND) {
            notificationAggregate.setSubmittedNotificationBaseline(null);
            notificationAggregate.setSubmittedFulfilmentsBaseline(null);
        }
        notificationAggregate.setSubmittedAt(clock.instant());
    }

    /** Marks a notification DELETED, and returns one already DELETED unchanged. */
    @Transactional
    @Timed("service.softDeleteNotification.time")
    public NotificationAggregate softDeleteNotification(String referenceNumber, String organisationId) {
        NotificationAggregate notificationAggregate =
            requireTraderNotification(referenceNumber, organisationId);
        if (notificationAggregate.getStatus() == NotificationStatus.DELETED) {
            LogFields.withReference(log.atInfo(), referenceNumber)
                .log("Notification is already DELETED, nothing changed");
            return notificationAggregate;
        }
        if (notificationAggregate.getStatus() != NotificationStatus.DRAFT
            && notificationAggregate.getStatus() != NotificationStatus.SUBMITTED
            && notificationAggregate.getStatus() != NotificationStatus.AMEND) {
            throw new BadRequestException(
                "Cannot delete notification with status: " + notificationAggregate.getStatus());
        }
        return saveWithStatus(notificationAggregate, NotificationStatus.DELETED);
    }

    @Timed("service.findAllReferenceNumbers.time")
    public ReferenceNumberPageResponse findAllReferenceNumbers(int page) {
        LogFields.withTenantMessage(
                log.atDebug(), NamedValuesText.of("page", page, "pageSize", adminPageSize))
            .log("Fetching notification reference numbers page");
        Page<NotificationReferenceOnly> result = notificationRepository.findAllReferencesBy(
            PageRequest.of(page, adminPageSize, Sort.by(Direction.DESC, "created")));
        LogFields.withTenantMessage(
                log.atDebug(), NamedValuesText.of(
                    "referenceCount", result.getNumberOfElements(),
                    "page", result.getNumber() + 1,
                    "totalPages", result.getTotalPages()))
            .log("Found reference numbers on page");
        return ReferenceNumberPageResponse.from(result);
    }

    /**
     * Hard-deletes the named notifications, writing an audit record either way. Every reference
     * must exist — a single miss deletes nothing and raises {@link NotFoundException}.
     *
     * @param referenceNumbers the notifications to delete; a null or empty list is a no-op
     * @param auditContext     who asked, for the audit record
     * @throws NotFoundException if any reference number does not exist
     */
    @Transactional(noRollbackFor = NotFoundException.class)
    @Timed("service.deleteByReferenceNumbers.time")
    public void deleteByReferenceNumbers(List<String> referenceNumbers, AuditContext auditContext) {
        if (referenceNumbers == null || referenceNumbers.isEmpty()) {
            return;
        }
        List<NotificationReferenceOnly> found =
            notificationRepository.findAllReferencesByReferenceNumberIn(referenceNumbers);
        Set<String> foundReferenceNumbers = found.stream()
            .map(NotificationReferenceOnly::getReferenceNumber)
            .collect(Collectors.toSet());
        List<String> missingReferenceNumbers = referenceNumbers.stream()
            .filter(referenceNumber -> !foundReferenceNumbers.contains(referenceNumber))
            .toList();
        if (!missingReferenceNumbers.isEmpty()) {
            createNotificationAuditRecord(referenceNumbers, auditContext, Result.FAILURE);
            LogFields.withTenantMessage(
                    log.atWarn(), NamedValuesText.of("missingReferenceNumbers", missingReferenceNumbers))
                .addKeyValue(LogFields.EVENT_REASON, "notification-not-found")
                .log("Notifications to delete not found");
            throw new NotFoundException(
                "Cannot find notifications with reference numbers: "
                    + String.join(", ", missingReferenceNumbers));
        }
        LogFields.withTenantMessage(
                log.atInfo(),
                NamedValuesText.of(
                    NotificationLogFields.NOTIFICATION_COUNT, found.size(), "referenceNumbers", referenceNumbers))
            .log("Deleting notifications");
        notificationRepository.deleteAllByReferenceNumberIn(referenceNumbers);
        createNotificationAuditRecord(referenceNumbers, auditContext, Result.SUCCESS);
    }

    /**
     * Hard-deletes every notification, whatever its status, and records one audit entry carrying
     * the number deleted and no reference numbers.
     *
     * @param auditContext who asked, for the audit record
     * @return the number of notifications deleted
     */
    @Transactional
    @Timed("service.deleteAllNotifications.time")
    public int deleteAll(AuditContext auditContext) {
        int numberOfNotifications = Math.toIntExact(notificationRepository.count());
        LogFields.withTenantMessage(
                log.atInfo(), NamedValuesText.of(NotificationLogFields.NOTIFICATION_COUNT, numberOfNotifications))
            .log("Deleting all notifications");
        notificationRepository.deleteAll();
        createDeleteAllAuditRecord(numberOfNotifications, auditContext);
        return numberOfNotifications;
    }

    private void stampExpiry(NotificationAggregate notificationAggregate) {
        ttlConfig.daysToStamp().ifPresent(days ->
            notificationAggregate.setExpireAt(notificationAggregate.getCreated().plus(days, ChronoUnit.DAYS)));
    }

    private NotificationAggregate createNotification(NotificationDto dto, String organisationId) {
        NotificationAggregate notificationAggregate = new NotificationAggregate();
        notificationAggregate.setCreated(clock.instant());
        notificationAggregate.setOrganisationId(organisationId);
        stampExpiry(notificationAggregate);
        replaceFulfilmentsEnsuringNotification(dto, notificationAggregate);
        int maxAttempts = 3;
        DuplicateKeyException lastCollision = null;
        for (int attempt = 1; attempt <= maxAttempts; attempt++) {
            notificationAggregate.setReferenceNumber(referenceNumberGenerator.generate());
            try {
                NotificationAggregate saved =
                    saveWithStatus(notificationAggregate, NotificationStatus.DRAFT);
                LogFields.withReference(log.atInfo(), saved.getReferenceNumber())
                    .log("NotificationAggregate saved");
                return saved;
            } catch (DuplicateKeyException collision) {
                LogFields.withTenantMessage(
                        LogFields.withReference(log.atWarn(), notificationAggregate.getReferenceNumber()),
                        NamedValuesText.of("attempt", attempt + "/" + maxAttempts))
                    .setCause(collision)
                    .log("Reference number collided on persistence");
                lastCollision = collision;
            }
        }
        throw new IllegalStateException(
            "Failed to generate a unique reference number after " + maxAttempts + " attempts", lastCollision);
    }

    private NotificationAggregate requireTraderNotification(String referenceNumber, String organisationId) {
        Optional<NotificationAggregate> scoped =
            notificationRepository.findByReferenceNumberAndOrganisationId(referenceNumber, organisationId);
        if (scoped.isPresent()) {
            return scoped.get();
        }
        if (notificationRepository.existsByReferenceNumber(referenceNumber)) {
            logAccessDenied(referenceNumber);
        } else {
            logNotFound(referenceNumber);
        }
        throw new NotFoundException(CANNOT_FIND_NOTIFICATION_WITH_REFERENCE_NUMBER + referenceNumber);
    }

    private static void logAccessDenied(String referenceNumber) {
        LogFields.withReference(log.atWarn(), referenceNumber)
            .addKeyValue(LogFields.EVENT_REASON, "notification-belongs-to-another-organisation")
            .log("Trader notification access denied");
    }

    private static void logNotFound(String referenceNumber) {
        LogFields.withReference(log.atWarn(), referenceNumber)
            .addKeyValue(LogFields.EVENT_REASON, "notification-not-found")
            .log("Trader notification not found");
    }

    private void replaceFulfilmentsEnsuringNotification(NotificationDto dto, NotificationAggregate notificationAggregate) {
        if (notificationAggregate.getNotification() == null) {
            notificationAggregate.setNotification(new Notification());
        }
        notificationAggregate.setFulfilments(dto.getFulfilments());
    }

    private void createNotificationAuditRecord(
        List<String> referenceNumbers, AuditContext auditContext, Result result) {
        Audit auditRecord = Audit.builder()
            .action(Action.DELETE_NOTIFICATIONS)
            .result(result)
            .notificationReferenceNumbers(referenceNumbers)
            .numberOfNotifications(referenceNumbers.size())
            .traceId(auditContext.traceId())
            .userId(auditContext.userId())
            .timestamp(clock.instant())
            .build();

        auditRepository.save(auditRecord);
    }

    private void createDeleteAllAuditRecord(int numberOfNotifications, AuditContext auditContext) {
        Audit auditRecord = Audit.builder()
            .action(Action.DELETE_ALL_NOTIFICATIONS)
            .result(Result.SUCCESS)
            .numberOfNotifications(numberOfNotifications)
            .traceId(auditContext.traceId())
            .userId(auditContext.userId())
            .timestamp(clock.instant())
            .build();

        auditRepository.save(auditRecord);
    }

    private static String trimToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.strip();
        return trimmed.isEmpty() ? null : trimmed;
    }
}
