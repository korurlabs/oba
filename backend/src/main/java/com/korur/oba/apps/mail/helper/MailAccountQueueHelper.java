package com.korur.oba.apps.mail.helper;

// 1. Framework-level
import org.springframework.stereotype.Component;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.mail.constant.service.MailAccountLogConstant;
import com.korur.oba.apps.mail.dto.internal.MailAccountSyncPayload;
import com.korur.oba.apps.mail.properties.MailAccountProperties;
import com.korur.oba.connect.outbox.dto.OutboxCreateDTO;
import com.korur.oba.connect.outbox.enums.ConnectOutboxSystem;
import com.korur.oba.connect.outbox.enums.OutboxEventType;
import com.korur.oba.connect.outbox.service.OutboxEventService;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.organization.dto.projection.OrganizationMemberSummaryProjection;
import com.korur.oba.shrine.organization.service.OrganizationMemberQueryService;

/**
 * Queues mail accounts to be brought in line with the memberships. Organizations without a mail domain are passed over.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-24
 * @updated 2026-12-24
 */
@Component
@RequiredArgsConstructor
public class MailAccountQueueHelper {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(MailAccountQueueHelper.class);

    private final MailAccountProperties mailAccountProperties;
    private final OrganizationMemberQueryService organizationMemberQueryService;
    private final OutboxEventService outboxEventService;
    private final LoggingService loggingService;

    /**
     * Queues accounts, in the transaction of the caller.
     *
     * @param userId         the member, or null for every active member
     * @param organizationId the organization, or null for every one the user is in
     * @return how many were queued
     */
    public int queue(UUID userId, UUID organizationId) {
        int queued = 0;
        for (UUID managedId : mailAccountProperties.getDomains().keySet()) {
            if (organizationId == null || organizationId.equals(managedId)) {
                // Each event is written here and now, so a change that fails leaves none behind
                List<UUID> memberIds = selectMembers(userId, managedId);
                for (UUID memberId : memberIds) {
                    outboxEventService.create(new OutboxCreateDTO(new MailAccountSyncPayload(managedId, memberId),
                            OutboxEventType.MAIL_ACCOUNT_SYNC, ConnectOutboxSystem.STALWART));
                }
                loggingService.info(LOG_PREFIX, LogLayer.HELPER, MailAccountLogConstant.SYNC_QUEUED, managedId,
                        memberIds.size());
                queued += memberIds.size();
            }
        }
        return queued;
    }

    private List<UUID> selectMembers(UUID userId, UUID organizationId) {
        if (userId != null) {
            return List.of(userId);
        }
        List<UUID> memberIds = new ArrayList<>();
        for (OrganizationMemberSummaryProjection member : organizationMemberQueryService.listActiveMemberSummaries(
                organizationId, Instant.now())) {
            memberIds.add(member.getUserId());
        }
        return memberIds;
    }
}
