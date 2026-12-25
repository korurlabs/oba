package com.korur.oba.apps.mail.listener;

// 1. Framework-level
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.mail.helper.MailAccountQueueHelper;
import com.korur.oba.shrine.identity.event.UserEmailChangedEvent;
import com.korur.oba.shrine.organization.event.AccessGrantedEvent;
import com.korur.oba.shrine.organization.event.AccessRevokedEvent;
import com.korur.oba.shrine.organization.event.MemberRoleChangedEvent;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

/**
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-25
 * @updated 2026-12-25
 */
@DisplayName("Queueing mail accounts when a membership changes")
class MailAccountListenerUnitTest {

    private final UUID organizationId = UUID.randomUUID();
    private final UUID userId = UUID.randomUUID();
    private final MailAccountQueueHelper queueHelper = mock(MailAccountQueueHelper.class);
    private final MailAccountListener listener = new MailAccountListener(queueHelper);

    @Nested
    @DisplayName("When access starts")
    class OnAccessGranted {

        @Test
        @DisplayName("The member's account is queued")
        void member_isQueued() {
            // Act: somebody joins.
            listener.onAccessGranted(AccessGrantedEvent.member(userId, organizationId));

            // Assert: that member in that organization.
            verify(queueHelper).queue(userId, organizationId);
        }
    }

    @Nested
    @DisplayName("When access ends")
    class OnAccessRevoked {

        @Test
        @DisplayName("A disabled user is queued everywhere")
        void disabledUser_isQueuedEverywhere() {
            // Act: the user is disabled.
            listener.onAccessRevoked(AccessRevokedEvent.user(userId));

            // Assert: in every organization.
            verify(queueHelper).queue(userId, null);
        }

        @Test
        @DisplayName("A disabled organization is queued with everybody in it")
        void disabledOrganization_isQueuedWhole() {
            // Act: the organization is disabled.
            listener.onAccessRevoked(AccessRevokedEvent.organization(organizationId));

            // Assert: every member.
            verify(queueHelper).queue(null, organizationId);
        }
    }

    @Nested
    @DisplayName("When a role changes")
    class OnMemberRoleChanged {

        @Test
        @DisplayName("The member's account is queued, because a guest has no mailbox")
        void member_isQueued() {
            // Act: another role.
            listener.onMemberRoleChanged(new MemberRoleChangedEvent(userId, organizationId));

            // Assert: that member in that organization.
            verify(queueHelper).queue(userId, organizationId);
        }
    }

    @Nested
    @DisplayName("When an address changes")
    class OnUserEmailChanged {

        @Test
        @DisplayName("The user is queued everywhere, because the address names the mailbox")
        void user_isQueuedEverywhere() {
            // Act: another address.
            listener.onUserEmailChanged(new UserEmailChangedEvent(userId));

            // Assert: in every organization.
            verify(queueHelper).queue(userId, null);
        }
    }
}
