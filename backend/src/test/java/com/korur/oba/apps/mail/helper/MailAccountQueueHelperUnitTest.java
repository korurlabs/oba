package com.korur.oba.apps.mail.helper;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

// 3. Java SDK
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.mail.dto.internal.MailAccountSyncPayload;
import com.korur.oba.apps.mail.properties.MailAccountProperties;
import com.korur.oba.connect.outbox.dto.OutboxCreateDTO;
import com.korur.oba.connect.outbox.enums.ConnectOutboxSystem;
import com.korur.oba.connect.outbox.enums.OutboxEventType;
import com.korur.oba.connect.outbox.service.OutboxEventService;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.organization.dto.projection.OrganizationMemberSummaryProjection;
import com.korur.oba.shrine.organization.service.OrganizationMemberQueryService;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

/**
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-25
 * @updated 2026-12-25
 */
@DisplayName("Queueing mail accounts")
class MailAccountQueueHelperUnitTest {

    private final UUID organizationId = UUID.randomUUID();
    private final UUID sisterId = UUID.randomUUID();
    private final UUID userId = UUID.randomUUID();
    private final OrganizationMemberQueryService organizationMemberQueryService =
            mock(OrganizationMemberQueryService.class);
    private final OutboxEventService outboxEventService = mock(OutboxEventService.class);

    private MailAccountQueueHelper helper;

    @BeforeEach
    void setUp() {
        MailAccountProperties properties = new MailAccountProperties();
        properties.setDomains(List.of(organizationId + ":example.test", sisterId + ":other.test"));
        helper = new MailAccountQueueHelper(properties, organizationMemberQueryService, outboxEventService,
                new LoggingService(), Clock.fixed(Instant.parse("2026-12-24T10:00:00Z"), ZoneOffset.UTC));
    }

    private OutboxCreateDTO sync(UUID organization, UUID memberId) {
        return new OutboxCreateDTO(new MailAccountSyncPayload(organization, memberId),
                OutboxEventType.MAIL_ACCOUNT_SYNC, ConnectOutboxSystem.STALWART);
    }

    @Nested
    @DisplayName("Queueing")
    class Queue {

        @Test
        @DisplayName("One member of one organization gives one event, with ids only")
        void member_givesOneEvent() {
            // Act: somebody joined.
            helper.queue(userId, organizationId);

            // Assert: that one.
            verify(outboxEventService).create(sync(organizationId, userId));
            verifyNoMoreInteractions(outboxEventService);
        }

        @Test
        @DisplayName("Without an organization the member is queued for each with a mail domain")
        void noOrganization_meansEveryOne() {
            // Act: somebody was disabled.
            int queued = helper.queue(userId, null);

            // Assert: both, and the caller is told.
            assertThat(queued).isEqualTo(2);
            verify(outboxEventService).create(sync(organizationId, userId));
            verify(outboxEventService).create(sync(sisterId, userId));
        }

        @Test
        @DisplayName("Without a member each active one of the organization is queued")
        void noMember_meansEveryActiveOne() {
            // Arrange: one member.
            OrganizationMemberSummaryProjection member = mock(OrganizationMemberSummaryProjection.class);
            when(member.getUserId()).thenReturn(userId);
            when(organizationMemberQueryService.listActiveMemberSummaries(eq(organizationId), any()))
                    .thenReturn(List.of(member));

            // Act: the organization was disabled.
            helper.queue(null, organizationId);

            // Assert: that member.
            verify(outboxEventService).create(sync(organizationId, userId));
        }

        @Test
        @DisplayName("An organization without a mail domain gives none")
        void otherOrganization_isPassedOver() {
            // Act: somebody joined an organization that was not set up.
            helper.queue(userId, UUID.randomUUID());

            // Assert: nothing is stored.
            verifyNoInteractions(outboxEventService);
        }
    }
}
