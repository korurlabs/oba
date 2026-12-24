package com.korur.oba.apps.mail.listener;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

// 3. Java SDK
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.mail.dto.internal.MailAccountSyncPayload;
import com.korur.oba.apps.mail.helper.MailAccountQueueHelper;
import com.korur.oba.apps.mail.properties.MailAccountProperties;
import com.korur.oba.connect.outbox.dto.OutboxCreateDTO;
import com.korur.oba.connect.outbox.enums.ConnectOutboxSystem;
import com.korur.oba.connect.outbox.enums.OutboxEventType;
import com.korur.oba.connect.outbox.service.OutboxEventService;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.identity.event.UserEmailChangedEvent;
import com.korur.oba.shrine.organization.dto.projection.OrganizationMemberSummaryProjection;
import com.korur.oba.shrine.organization.event.AccessGrantedEvent;
import com.korur.oba.shrine.organization.event.AccessRevokedEvent;
import com.korur.oba.shrine.organization.event.MemberRoleChangedEvent;
import com.korur.oba.shrine.organization.service.OrganizationMemberQueryService;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@DisplayName("Queueing mail accounts")
class MailAccountListenerUnitTest {

    private final UUID organizationId = UUID.randomUUID();
    private final UUID userId = UUID.randomUUID();
    private final MailAccountProperties properties = new MailAccountProperties();

    @Mock
    private OrganizationMemberQueryService organizationMemberQueryService;
    @Mock
    private OutboxEventService outboxEventService;

    private MailAccountListener listener;

    @BeforeEach
    void setUp() {
        properties.setDomains(List.of(organizationId + ":example.test"));
        listener = new MailAccountListener(new MailAccountQueueHelper(properties, organizationMemberQueryService,
                outboxEventService, new LoggingService()));
    }

    private OutboxCreateDTO sync(UUID memberId) {
        return new OutboxCreateDTO(new MailAccountSyncPayload(organizationId, memberId),
                OutboxEventType.MAIL_ACCOUNT_SYNC, ConnectOutboxSystem.STALWART);
    }

    @Nested
    @DisplayName("When access starts")
    class OnAccessGranted {

        @Test
        @DisplayName("The member's account is queued")
        void member_isQueued() {
            // Act: somebody joins.
            listener.onAccessGranted(AccessGrantedEvent.member(userId, organizationId));

            // Assert: one event, with ids only.
            verify(outboxEventService).create(sync(userId));
        }

        @Test
        @DisplayName("An organization without a mail domain changes nothing")
        void otherOrganization_isPassedOver() {
            // Act: somebody joins another organization.
            listener.onAccessGranted(AccessGrantedEvent.member(userId, UUID.randomUUID()));

            // Assert: nothing is queued.
            verifyNoInteractions(outboxEventService);
        }
    }

    @Nested
    @DisplayName("When a member is changed")
    class OnMemberChanged {

        @Test
        @DisplayName("Another role and another address queue the account")
        void roleAndAddress_areQueued() {
            // Act: each change by itself.
            listener.onMemberRoleChanged(new MemberRoleChangedEvent(userId, organizationId));
            listener.onUserEmailChanged(new UserEmailChangedEvent(userId));

            // Assert: queued both times.
            verify(outboxEventService, times(2)).create(sync(userId));
        }
    }

    @Nested
    @DisplayName("When access ends")
    class OnAccessRevoked {

        @Test
        @DisplayName("A disabled user is queued for every organization with mail")
        void disabledUser_isQueued() {
            // Act: the user is disabled everywhere.
            listener.onAccessRevoked(AccessRevokedEvent.user(userId));

            // Assert: queued for the one with a mail domain.
            verify(outboxEventService).create(sync(userId));
        }

        @Test
        @DisplayName("A disabled organization queues each of its members")
        void disabledOrganization_queuesItsMembers() {
            // Arrange: one member.
            OrganizationMemberSummaryProjection member = mock(OrganizationMemberSummaryProjection.class);
            when(member.getUserId()).thenReturn(userId);
            when(organizationMemberQueryService.listActiveMemberSummaries(eq(organizationId), any()))
                    .thenReturn(List.of(member));

            // Act: the organization is disabled.
            listener.onAccessRevoked(AccessRevokedEvent.organization(organizationId));

            // Assert: that member is queued.
            verify(outboxEventService).create(sync(userId));
        }
    }
}
