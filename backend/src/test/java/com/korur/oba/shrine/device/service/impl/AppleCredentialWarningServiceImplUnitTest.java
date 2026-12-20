package com.korur.oba.shrine.device.service.impl;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

// 3. Java SDK
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.UUID;

// 4. Internal
import com.korur.oba.connect.apple.enums.AppleExpiringCredential;
import com.korur.oba.connect.apple.event.AppleCredentialEndingEvent;
import com.korur.oba.connect.outbox.dto.OutboxCreateDTO;
import com.korur.oba.connect.outbox.service.OutboxEventService;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.device.mapper.AppleCredentialWarningMapper;
import com.korur.oba.shrine.device.repository.AppleCredentialWarningRepository;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.identity.service.UserQueryService;
import com.korur.oba.shrine.organization.enums.OrganizationMemberRole;
import com.korur.oba.shrine.organization.service.OrganizationMemberQueryService;

/**
 * Purpose:
 * Pins the warning emails of an ending Apple credential: the threshold reached, once per threshold, and one
 * email per active OWNER and ADMIN.
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("Warning admins of an ending Apple credential")
class AppleCredentialWarningServiceImplUnitTest {

    private static final Instant NOW = Instant.parse("2026-12-20T04:45:00Z");

    private final UUID organizationId = UUID.randomUUID();
    private final UUID connectionId = UUID.randomUUID();

    @Mock
    private AppleCredentialWarningRepository appleCredentialWarningRepository;

    @Mock
    private OrganizationMemberQueryService organizationMemberQueryService;

    @Mock
    private UserQueryService userQueryService;

    @Mock
    private OutboxEventService outboxEventService;

    @Mock
    private LoggingService loggingService;

    private AppleCredentialWarningServiceImpl service;

    @BeforeEach
    void setUp() {
        service = new AppleCredentialWarningServiceImpl(appleCredentialWarningRepository,
                organizationMemberQueryService, userQueryService, outboxEventService,
                new AppleCredentialWarningMapper(), Clock.fixed(NOW, ZoneOffset.UTC), loggingService);
    }

    private AppleCredentialEndingEvent endingIn(Duration remaining) {
        return new AppleCredentialEndingEvent(organizationId, connectionId, AppleExpiringCredential.APNS_CERTIFICATE,
                NOW.plus(remaining));
    }

    private User userWithEmail(String email) {
        User user = mock(User.class);
        when(user.getEmail()).thenReturn(email);
        return user;
    }

    @Nested
    @DisplayName("warnAdmins")
    class WarnAdmins {

        @Test
        @DisplayName("A credential ending in 20 days is warned about at the 30 day threshold, one email per admin")
        void endingIn20Days_emailsEachAdminAt30() {
            // Arrange: the warning is new; the organization has an OWNER and an ADMIN.
            AppleCredentialEndingEvent event = endingIn(Duration.ofDays(20));
            when(appleCredentialWarningRepository.insertIfAbsent(organizationId, connectionId, "APNS_CERTIFICATE",
                    event.notAfter(), 30)).thenReturn(1);
            UUID ownerId = UUID.randomUUID();
            UUID adminId = UUID.randomUUID();
            Set<UUID> adminIds = new LinkedHashSet<>();
            adminIds.add(ownerId);
            adminIds.add(adminId);
            when(organizationMemberQueryService.findActiveHumanUserIdsByRoles(organizationId,
                    Set.of(OrganizationMemberRole.OWNER, OrganizationMemberRole.ADMIN))).thenReturn(adminIds);
            User owner = userWithEmail("owner@example.com");
            User admin = userWithEmail("admin@example.com");
            when(userQueryService.getUserEntityById(ownerId)).thenReturn(owner);
            when(userQueryService.getUserEntityById(adminId)).thenReturn(admin);

            // Act
            service.warnAdmins(event);

            // Assert: two emails in the outbox.
            verify(outboxEventService, times(2)).create(any(OutboxCreateDTO.class));
        }

        @Test
        @DisplayName("A credential ending in 5 days is recorded at the 7 day threshold")
        void endingIn5Days_recordsAt7() {
            // Arrange
            AppleCredentialEndingEvent event = endingIn(Duration.ofDays(5));
            when(organizationMemberQueryService.findActiveHumanUserIdsByRoles(eq(organizationId), any()))
                    .thenReturn(Set.of());
            when(appleCredentialWarningRepository.insertIfAbsent(organizationId, connectionId, "APNS_CERTIFICATE",
                    event.notAfter(), 7)).thenReturn(1);

            // Act
            service.warnAdmins(event);

            // Assert
            verify(appleCredentialWarningRepository).insertIfAbsent(organizationId, connectionId,
                    "APNS_CERTIFICATE", event.notAfter(), 7);
        }

        @Test
        @DisplayName("An ended credential is recorded at the 0 day threshold")
        void ended_recordsAt0() {
            // Arrange
            AppleCredentialEndingEvent event = endingIn(Duration.ofDays(-2));
            when(organizationMemberQueryService.findActiveHumanUserIdsByRoles(eq(organizationId), any()))
                    .thenReturn(Set.of());
            when(appleCredentialWarningRepository.insertIfAbsent(organizationId, connectionId, "APNS_CERTIFICATE",
                    event.notAfter(), 0)).thenReturn(1);

            // Act
            service.warnAdmins(event);

            // Assert
            verify(appleCredentialWarningRepository).insertIfAbsent(organizationId, connectionId,
                    "APNS_CERTIFICATE", event.notAfter(), 0);
        }

        @Test
        @DisplayName("A warning recorded before emails nobody")
        void alreadyRecorded_emailsNobody() {
            // Arrange: the 30 day warning was sent on an earlier day.
            AppleCredentialEndingEvent event = endingIn(Duration.ofDays(29));
            when(appleCredentialWarningRepository.insertIfAbsent(organizationId, connectionId, "APNS_CERTIFICATE",
                    event.notAfter(), 30)).thenReturn(0);

            // Act
            service.warnAdmins(event);

            // Assert
            verifyNoInteractions(organizationMemberQueryService, outboxEventService);
        }

        @Test
        @DisplayName("An end beyond every threshold records and emails nothing")
        void beyondThresholds_doesNothing() {
            // Arrange
            AppleCredentialEndingEvent event = endingIn(Duration.ofDays(31));

            // Act
            service.warnAdmins(event);

            // Assert
            verify(appleCredentialWarningRepository, never()).insertIfAbsent(any(), any(), any(), any(), anyInt());
            verifyNoInteractions(outboxEventService);
        }
    }
}
