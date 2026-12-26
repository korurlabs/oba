package com.korur.oba.apps.mail.helper;

// 1. Framework-level
import org.springframework.stereotype.Component;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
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
import com.korur.oba.shrine.organization.service.OrganizationMemberQueryService;

/**
 * Queues mail accounts to be brought in line with the memberships. Organizations without a mail domain are passed over.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-25
 * @updated 2026-12-25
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
     * Queues accounts, in the transaction of the caller, so that a change that fails leaves none behind.
     *
     * @param userId         the member, or null for every active member
     * @param organizationId the organization, or null for every one with a mail domain
     * @return how many were queued
     */
    public int queue(UUID userId, UUID organizationId) {
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, MailAccountLogConstant.QUEUEING, userId, organizationId);
        // Only these have mailboxes
        List<UUID> organizations = selectOrganizations(organizationId);
        // Whose account in which organization
        List<MailAccountSyncPayload> accounts = selectAccounts(userId, organizations);
        // Each by itself, so that one that fails does not hold up the others
        createEvents(accounts);
        loggingService.info(LOG_PREFIX, LogLayer.HELPER, MailAccountLogConstant.QUEUED, accounts.size(), userId,
                organizationId);
        return accounts.size();
    }

    private List<UUID> selectOrganizations(UUID organizationId) {
        List<UUID> organizations = new ArrayList<>();
        // One without a mail domain is never among them
        for (UUID managedId : mailAccountProperties.getDomains().keySet()) {
            // A change of the user, not of one membership, counts for every one
            if (organizationId == null || organizationId.equals(managedId)) {
                organizations.add(managedId);
            }
        }
        return organizations;
    }

    private List<MailAccountSyncPayload> selectAccounts(UUID userId, List<UUID> organizations) {
        List<MailAccountSyncPayload> accounts = new ArrayList<>();
        // The same person can have a mailbox in more than one
        for (UUID organizationId : organizations) {
            // One who is not a member there is passed over when the event is handled
            if (userId != null) {
                accounts.add(new MailAccountSyncPayload(organizationId, userId));
                continue;
            }
            // The whole organization changed: also for one who was invited and has not signed in yet
            for (UUID memberId : organizationMemberQueryService.listActiveMemberUserIds(organizationId)) {
                accounts.add(new MailAccountSyncPayload(organizationId, memberId));
            }
        }
        return accounts;
    }

    private void createEvents(List<MailAccountSyncPayload> accounts) {
        // Stored here and now: storing many at once happens on another thread, outside this transaction
        for (MailAccountSyncPayload account : accounts) {
            outboxEventService.create(new OutboxCreateDTO(account, OutboxEventType.MAIL_ACCOUNT_SYNC,
                    ConnectOutboxSystem.STALWART));
        }
    }
}
