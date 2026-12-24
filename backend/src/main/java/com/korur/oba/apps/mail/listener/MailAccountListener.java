package com.korur.oba.apps.mail.listener;

// 1. Framework-level
import org.springframework.context.event.EventListener;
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
import com.korur.oba.shrine.identity.event.UserEmailChangedEvent;
import com.korur.oba.shrine.organization.dto.projection.OrganizationMemberSummaryProjection;
import com.korur.oba.shrine.organization.event.AccessGrantedEvent;
import com.korur.oba.shrine.organization.event.AccessRevokedEvent;
import com.korur.oba.shrine.organization.event.MemberRoleChangedEvent;
import com.korur.oba.shrine.organization.service.OrganizationMemberQueryService;

/**
 * Queues a mail account to be brought in line whenever a member gains or loses access, or gets
 * another role or address. It writes the outbox event in
 * the transaction of that change, so neither happens without the other, and the change never waits for the mail
 * server. Organizations without a mail domain are passed over.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-24
 * @updated 2026-12-24
 */
@Component
@RequiredArgsConstructor
public class MailAccountListener {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(MailAccountListener.class);

    private final MailAccountProperties mailAccountProperties;
    private final OrganizationMemberQueryService organizationMemberQueryService;
    private final OutboxEventService outboxEventService;
    private final LoggingService loggingService;

    /**
     * Queues the accounts of the members who gained access.
     *
     * @param event who gained access to which organization
     */
    @EventListener
    public void onAccessGranted(AccessGrantedEvent event) {
        queue(event.userId(), event.organizationId());
    }

    /**
     * Queues the accounts of the members who lost access.
     *
     * @param event who lost access to which organization
     */
    @EventListener
    public void onAccessRevoked(AccessRevokedEvent event) {
        queue(event.userId(), event.organizationId());
    }

    /**
     * Queues the account of a member with another role: a guest has no mailbox.
     *
     * @param event who has another role in which organization
     */
    @EventListener
    public void onMemberRoleChanged(MemberRoleChangedEvent event) {
        queue(event.userId(), event.organizationId());
    }

    /**
     * Queues the accounts of a user with another address, which names the mailbox.
     *
     * @param event who has another address
     */
    @EventListener
    public void onUserEmailChanged(UserEmailChangedEvent event) {
        queue(event.userId(), null);
    }

    private void queue(UUID userId, UUID organizationId) {
        for (UUID managedId : mailAccountProperties.getDomains().keySet()) {
            // No organization in the event means every one the user is in
            if (organizationId == null || organizationId.equals(managedId)) {
                // Each event is written here and now, so a change that fails leaves none behind
                List<UUID> memberIds = selectMembers(userId, managedId);
                for (UUID memberId : memberIds) {
                    outboxEventService.create(new OutboxCreateDTO(new MailAccountSyncPayload(managedId, memberId),
                            OutboxEventType.MAIL_ACCOUNT_SYNC, ConnectOutboxSystem.STALWART));
                }
                loggingService.info(LOG_PREFIX, LogLayer.HANDLER, MailAccountLogConstant.SYNC_QUEUED, managedId,
                        memberIds.size());
            }
        }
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
