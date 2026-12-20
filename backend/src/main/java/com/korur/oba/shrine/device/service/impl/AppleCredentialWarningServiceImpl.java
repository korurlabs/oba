package com.korur.oba.shrine.device.service.impl;

// 1. Framework-level
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;

// 4. Internal
import com.korur.oba.connect.apple.event.AppleCredentialEndingEvent;
import com.korur.oba.connect.outbox.dto.OutboxCreateDTO;
import com.korur.oba.connect.outbox.service.OutboxEventService;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.device.constant.AppleCredentialWarningConstant;
import com.korur.oba.shrine.device.constant.service.AppleCredentialWarningServiceLogConstant;
import com.korur.oba.shrine.device.mapper.AppleCredentialWarningMapper;
import com.korur.oba.shrine.device.repository.AppleCredentialWarningRepository;
import com.korur.oba.shrine.device.service.AppleCredentialWarningService;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.identity.service.UserQueryService;
import com.korur.oba.shrine.organization.enums.OrganizationMemberRole;
import com.korur.oba.shrine.organization.service.OrganizationMemberQueryService;

/**
 * Purpose:
 * Emails the warning that an Apple credential ends; see {@link AppleCredentialWarningService}.
 *
 * Bigger picture:
 * The warning row is inserted first; only a new row is emailed, and the emails are outbox events of the
 * same transaction, so they leave only when the row commits. A failure rolls both back and the next daily
 * check tries again.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-20
 * @updated 2026-12-20
 */
@Service
@RequiredArgsConstructor
public class AppleCredentialWarningServiceImpl implements AppleCredentialWarningService {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(AppleCredentialWarningServiceImpl.class);

    private final AppleCredentialWarningRepository appleCredentialWarningRepository;
    private final OrganizationMemberQueryService organizationMemberQueryService;
    private final UserQueryService userQueryService;
    private final OutboxEventService outboxEventService;
    private final AppleCredentialWarningMapper appleCredentialWarningMapper;
    private final Clock clock;
    private final LoggingService loggingService;

    @Override
    @Transactional
    public void warnAdmins(AppleCredentialEndingEvent event) {
        // Record what was asked.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, AppleCredentialWarningServiceLogConstant.WARNING_STARTED,
                event.connectionId(), event.credential(), event.notAfter());
        // The threshold the credential has reached today; none while its end is further away than all of them.
        Integer thresholdDays = selectThresholdDays(event.notAfter(), Instant.now(clock));
        if (thresholdDays == null) {
            loggingService.info(LOG_PREFIX, LogLayer.SERVICE,
                    AppleCredentialWarningServiceLogConstant.WARNING_OUTSIDE_THRESHOLDS, event.connectionId(),
                    event.credential());
            return;
        }
        // Record the warning; a warning recorded before was emailed before.
        int recorded = appleCredentialWarningRepository.insertIfAbsent(event.organizationId(),
                event.connectionId(), event.credential().name(), event.notAfter(), thresholdDays);
        if (recorded == 0) {
            loggingService.info(LOG_PREFIX, LogLayer.SERVICE,
                    AppleCredentialWarningServiceLogConstant.WARNING_ALREADY_SENT, event.connectionId(),
                    event.credential(), thresholdDays);
            return;
        }
        // Every active OWNER and ADMIN, the roles that can renew the credential under Integrations > Apple.
        Set<UUID> adminIds = organizationMemberQueryService.findActiveHumanUserIdsByRoles(event.organizationId(),
                Set.of(OrganizationMemberRole.OWNER, OrganizationMemberRole.ADMIN));
        // One email per person, written in this transaction so it leaves only with the warning row.
        List<OutboxCreateDTO> warningEmails = buildWarningEmails(adminIds, event, thresholdDays);
        for (OutboxCreateDTO warningEmail : warningEmails) {
            outboxEventService.create(warningEmail);
        }
        // Record the outcome with ids and counts only.
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, AppleCredentialWarningServiceLogConstant.WARNING_SENT,
                event.connectionId(), event.credential(), thresholdDays, warningEmails.size());
    }

    /**
     * The smallest threshold the credential's end falls within: 0 once it has ended, else the first number
     * of days that reaches its end. Null while the end lies beyond the largest threshold.
     */
    private static Integer selectThresholdDays(Instant notAfter, Instant now) {
        for (Integer thresholdDays : AppleCredentialWarningConstant.THRESHOLD_DAYS) {
            Instant thresholdEnd = now.plus(Duration.ofDays(thresholdDays));
            if (!notAfter.isAfter(thresholdEnd)) {
                return thresholdDays;
            }
        }
        return null;
    }

    private List<OutboxCreateDTO> buildWarningEmails(Set<UUID> adminIds, AppleCredentialEndingEvent event,
                                                     int thresholdDays) {
        List<OutboxCreateDTO> warningEmails = new ArrayList<>();
        for (UUID adminId : adminIds) {
            User admin = userQueryService.getUserEntityById(adminId);
            warningEmails.add(appleCredentialWarningMapper.toWarningEmail(admin.getEmail(), event, thresholdDays));
        }
        return warningEmails;
    }
}
