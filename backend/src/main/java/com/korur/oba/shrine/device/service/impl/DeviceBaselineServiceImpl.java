package com.korur.oba.shrine.device.service.impl;

// 1. Framework-level
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

// 4. Internal
import com.korur.oba.connect.outbox.service.OutboxEventService;
import com.korur.oba.dojo.audit.mapper.AuditLogMapper;
import com.korur.oba.dojo.audit.service.AuditService;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.device.constant.DeviceBaselineConstant;
import com.korur.oba.shrine.device.constant.service.DeviceBaselineServiceLogConstant;
import com.korur.oba.shrine.device.dto.DeviceBaselineEntry;
import com.korur.oba.shrine.device.dto.request.DeviceBaselineUpdateRequest;
import com.korur.oba.shrine.device.dto.response.DeviceBaselineResponse;
import com.korur.oba.shrine.device.entity.DeviceBaseline;
import com.korur.oba.shrine.device.mapper.DeviceBaselineMapper;
import com.korur.oba.shrine.device.repository.DeviceBaselineRepository;
import com.korur.oba.shrine.device.service.DeviceBaselineDeliveryService;
import com.korur.oba.shrine.device.service.DeviceBaselineQueryService;
import com.korur.oba.shrine.device.service.DeviceBaselineService;
import com.korur.oba.shrine.device.validator.DeviceBaselineValidator;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.identity.service.UserQueryService;
import com.korur.oba.shrine.organization.enums.OrganizationMemberRole;
import com.korur.oba.shrine.organization.service.OrganizationMemberQueryService;

/**
 * Purpose:
 * Replaces an organization's device baseline for an OWNER; see {@link DeviceBaselineService}.
 *
 * Bigger picture:
 * Every managed Mac gets the change when it next connects; the minimum macOS version only sets its update target.
 * The audit row joins the transaction through {@link AuditService#logInCurrentTransaction}, so no second pooled
 * connection is needed while the baseline lock is held and a rolled-back change leaves no row. The email to
 * every OWNER is an outbox event of the same transaction, so it leaves only for a committed change. The version the
 * OWNER read is checked under the lock, so a change made from an older copy never overwrites a newer one.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-22
 * @updated 2026-12-22
 */
@Service
@RequiredArgsConstructor
public class DeviceBaselineServiceImpl implements DeviceBaselineService {

    // Tags every log line of this service with its class.
    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(DeviceBaselineServiceImpl.class);

    // Takes the baseline lock and stores the organization's row.
    private final DeviceBaselineRepository deviceBaselineRepository;

    // Reads the baseline in force: the organization's row, or the defaults.
    private final DeviceBaselineQueryService deviceBaselineQueryService;

    // Builds the stored row, the audit values and the OWNER email.
    private final DeviceBaselineMapper deviceBaselineMapper;

    // Refuses a change made from an older copy.
    private final DeviceBaselineValidator deviceBaselineValidator;

    // Queues the changed profiles and declarations on every managed Mac.
    private final DeviceBaselineDeliveryService deviceBaselineDeliveryService;

    // Writes the audit row in the change's transaction.
    private final AuditService auditService;
    private final AuditLogMapper auditLogMapper;

    // Finds the OWNERs to email and their addresses.
    private final OrganizationMemberQueryService organizationMemberQueryService;
    private final UserQueryService userQueryService;

    // Stores each email as an outbox event of the change's transaction.
    private final OutboxEventService outboxEventService;

    // Records the start, the change and the outcome.
    private final LoggingService loggingService;

    @Override
    @Transactional
    public DeviceBaselineResponse updateBaseline(User actor, UUID organizationId, DeviceBaselineUpdateRequest request) {
        // Record what was asked; the caller is on every line of the request already.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DeviceBaselineServiceLogConstant.BASELINE_UPDATING);
        // Serialise the organization's baseline changes, so parallel requests cannot both insert the first row or
        // both audit the same old baseline.
        deviceBaselineRepository.lockBaseline(String.format(DeviceBaselineConstant.BASELINE_LOCK_KEY, organizationId));
        // The organization's row, read under the lock; empty while it follows the defaults.
        Optional<DeviceBaseline> storedBaseline = deviceBaselineRepository.findByOrganizationId(organizationId);
        // A change made from an older copy than the one stored now is refused before anything is written.
        deviceBaselineValidator.ensureVersion(organizationId, storedBaseline, request.version());
        // What the Macs follow now: the organization's own baseline, or the defaults.
        DeviceBaselineEntry baselineBefore = deviceBaselineQueryService.getEffectiveBaseline(organizationId);
        // A request equal to what the Macs follow changes nothing, so nothing is written, audited or emailed.
        boolean baselineChanged = isBaselineChanged(baselineBefore, request);
        // Store the requested baseline in the organization's one row, starting the row on the first change.
        Optional<DeviceBaseline> changedBaseline = saveChangedBaseline(actor, organizationId, storedBaseline, request,
                baselineChanged);
        // Every managed Mac receives the changed payloads, still under the baseline lock, so two changes reach
        // the Macs in the order they were stored.
        int queuedCommands = deliverChangedBaseline(organizationId, changedBaseline);
        // One audit row with the old and the new values, committed with the change.
        auditBaselineChange(actor, organizationId, changedBaseline, baselineBefore, request);
        // Every active OWNER, the one who changed it included, learns that the baseline changed.
        int ownerEmailCount = queueOwnerEmails(actor, organizationId, changedBaseline);
        // The baseline in force after the request, with who changed it last and when, is what the Policy tab shows.
        DeviceBaselineResponse baselineAfter = deviceBaselineQueryService.getBaseline(organizationId);
        // Record whether the request changed the baseline and how many OWNERs were told.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DeviceBaselineServiceLogConstant.BASELINE_UPDATED,
                baselineChanged, queuedCommands, ownerEmailCount);
        return baselineAfter;
    }

    /** Whether the request differs from the baseline in force in any of its six settings. */
    private boolean isBaselineChanged(DeviceBaselineEntry baselineBefore, DeviceBaselineUpdateRequest request) {
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DeviceBaselineServiceLogConstant.STEP_STARTING,
                "isBaselineChanged");
        boolean baselineChanged = baselineBefore.fileVaultRequired() != request.fileVaultRequired()
                || baselineBefore.firewallEnabled() != request.firewallEnabled()
                || baselineBefore.screenLockSeconds() != request.screenLockSeconds()
                || baselineBefore.minimumPasswordLength() != request.minimumPasswordLength()
                || baselineBefore.updateDeadlineDays() != request.updateDeadlineDays()
                || !baselineBefore.minimumMacosVersion().equals(request.minimumMacosVersion());
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DeviceBaselineServiceLogConstant.STEP_FINISHED,
                "isBaselineChanged");
        return baselineChanged;
    }

    /**
     * Stores a changed baseline in the organization's one row; empty when the request changed nothing, so no
     * row is written.
     */
    private Optional<DeviceBaseline> saveChangedBaseline(User actor, UUID organizationId,
            Optional<DeviceBaseline> storedBaseline, DeviceBaselineUpdateRequest request, boolean baselineChanged) {
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DeviceBaselineServiceLogConstant.STEP_STARTING,
                "saveChangedBaseline");
        // An unchanged request keeps the stored row, or keeps an organization on the defaults without a row.
        if (!baselineChanged) {
            loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DeviceBaselineServiceLogConstant.BASELINE_UNCHANGED);
            loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DeviceBaselineServiceLogConstant.STEP_FINISHED,
                    "saveChangedBaseline");
            return Optional.empty();
        }
        DeviceBaseline baseline;
        // The stored row keeps its id; the organization's first change starts its row.
        if (storedBaseline.isPresent()) {
            baseline = storedBaseline.get();
            deviceBaselineMapper.updateEntity(baseline, request);
        } else {
            baseline = deviceBaselineMapper.toEntity(organizationId, request);
        }
        baseline.setUpdatedByUserId(actor.getId());
        DeviceBaseline savedBaseline = deviceBaselineRepository.save(baseline);
        // The change itself is the business event.
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, DeviceBaselineServiceLogConstant.BASELINE_CHANGED,
                savedBaseline.getId());
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DeviceBaselineServiceLogConstant.STEP_FINISHED,
                "saveChangedBaseline");
        return Optional.of(savedBaseline);
    }

    /**
     * Queues a stored change on every managed Mac; an unchanged request queues nothing.
     *
     * @return how many commands were queued
     */
    private int deliverChangedBaseline(UUID organizationId, Optional<DeviceBaseline> changedBaseline) {
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DeviceBaselineServiceLogConstant.STEP_STARTING,
                "deliverChangedBaseline");
        int queuedCommands = 0;
        // Only a stored change has anything new for the Macs.
        if (changedBaseline.isPresent()) {
            queuedCommands = deviceBaselineDeliveryService.deliverBaseline(organizationId);
        }
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DeviceBaselineServiceLogConstant.STEP_FINISHED,
                "deliverChangedBaseline");
        return queuedCommands;
    }

    /** Writes the audit row of a change with the baseline before and after; an unchanged request writes none. */
    private void auditBaselineChange(User actor, UUID organizationId, Optional<DeviceBaseline> changedBaseline,
            DeviceBaselineEntry baselineBefore, DeviceBaselineUpdateRequest request) {
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DeviceBaselineServiceLogConstant.STEP_STARTING,
                "auditBaselineChange");
        // Only a stored change is audited; the old values include the defaults when they applied before.
        if (changedBaseline.isPresent()) {
            auditService.logInCurrentTransaction(auditLogMapper.toRequest(organizationId, actor.getId(),
                    DeviceBaselineConstant.AUDIT_ACTION_BASELINE_CHANGED, DeviceBaselineConstant.AUDIT_ENTITY_TYPE,
                    changedBaseline.get().getId(), deviceBaselineMapper.toAuditValues(baselineBefore),
                    deviceBaselineMapper.toRequestedAuditValues(request)));
        }
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DeviceBaselineServiceLogConstant.STEP_FINISHED,
                "auditBaselineChange");
    }

    /**
     * Queues one email per active OWNER as an outbox event of the current transaction; an unchanged request
     * emails nobody.
     *
     * @return how many emails were queued
     */
    private int queueOwnerEmails(User actor, UUID organizationId, Optional<DeviceBaseline> changedBaseline) {
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DeviceBaselineServiceLogConstant.STEP_STARTING,
                "queueOwnerEmails");
        int queuedEmails = 0;
        // Only a stored change is announced, so the OWNERs are looked up only then.
        if (changedBaseline.isPresent()) {
            Set<UUID> ownersToTell = organizationMemberQueryService.findActiveHumanUserIdsByRoles(organizationId,
                    Set.of(OrganizationMemberRole.OWNER));
            // Every OWNER gets their own email, so each can tell whether the change was theirs to expect.
            for (UUID ownerId : ownersToTell) {
                User owner = userQueryService.getUserEntityById(ownerId);
                outboxEventService.create(deviceBaselineMapper.toBaselineChangedEmail(owner.getEmail(), actor));
                queuedEmails++;
            }
            loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DeviceBaselineServiceLogConstant.OWNER_EMAILS_QUEUED,
                    queuedEmails);
        }
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DeviceBaselineServiceLogConstant.STEP_FINISHED,
                "queueOwnerEmails");
        return queuedEmails;
    }
}
