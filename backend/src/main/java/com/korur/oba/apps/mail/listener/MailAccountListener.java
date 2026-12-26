package com.korur.oba.apps.mail.listener;

// 1. Framework-level
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 4. Internal
import com.korur.oba.apps.mail.helper.MailAccountQueueHelper;
import com.korur.oba.shrine.identity.event.UserEmailChangedEvent;
import com.korur.oba.shrine.organization.event.AccessGrantedEvent;
import com.korur.oba.shrine.organization.event.AccessRevokedEvent;
import com.korur.oba.shrine.organization.event.MemberRoleChangedEvent;

/**
 * Queues a mail account to be brought in line whenever a member gains or loses access, or gets another role or
 * address. It writes the outbox event in the transaction of that change, so neither happens without the other, and the
 * change never waits for the mail server.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-24
 * @updated 2026-12-24
 */
@Component
@RequiredArgsConstructor
public class MailAccountListener {

    private final MailAccountQueueHelper mailAccountQueueHelper;

    /**
     * Queues the accounts of the members who gained access.
     *
     * @param event who gained access to which organization
     */
    @EventListener
    public void onAccessGranted(AccessGrantedEvent event) {
        // A new member needs an account, and one who comes back needs theirs opened
        mailAccountQueueHelper.queue(event.userId(), event.organizationId());
    }

    /**
     * Queues the accounts of the members who lost access.
     *
     * @param event who lost access to which organization
     */
    @EventListener
    public void onAccessRevoked(AccessRevokedEvent event) {
        // Without an organization or a user the event means all of them
        mailAccountQueueHelper.queue(event.userId(), event.organizationId());
    }

    /**
     * Queues the account of a member with another role: a guest has no mailbox.
     *
     * @param event who has another role in which organization
     */
    @EventListener
    public void onMemberRoleChanged(MemberRoleChangedEvent event) {
        // The role decides when the event is handled
        mailAccountQueueHelper.queue(event.userId(), event.organizationId());
    }

    /**
     * Queues the accounts of a user with another address, which names the mailbox.
     *
     * @param event who has another address
     */
    @EventListener
    public void onUserEmailChanged(UserEmailChangedEvent event) {
        // The same address counts in every organization of the user
        mailAccountQueueHelper.queue(event.userId(), null);
    }
}
