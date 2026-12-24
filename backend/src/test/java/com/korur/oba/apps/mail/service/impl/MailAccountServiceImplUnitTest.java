package com.korur.oba.apps.mail.service.impl;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

// 3. Java SDK
import java.util.List;
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.mail.properties.MailAccountProperties;
import com.korur.oba.connect.stalwart.client.StalwartManagementClient;
import com.korur.oba.connect.stalwart.dto.StalwartUserAccount;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.identity.entity.embedded.UserProfile;
import com.korur.oba.shrine.identity.enums.UserKind;
import com.korur.oba.shrine.identity.enums.UserStatus;
import com.korur.oba.shrine.identity.service.UserQueryService;
import com.korur.oba.shrine.organization.entity.Organization;
import com.korur.oba.shrine.organization.entity.OrganizationMember;
import com.korur.oba.shrine.organization.enums.OrganizationMemberStatus;
import com.korur.oba.shrine.organization.enums.OrganizationStatus;
import com.korur.oba.shrine.organization.service.OrganizationMemberQueryService;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
@DisplayName("Keeping a mail account in line with the membership")
class MailAccountServiceImplUnitTest {

    private static final StalwartUserAccount OPEN = new StalwartUserAccount("a1", false, false);
    private static final StalwartUserAccount BLOCKED = new StalwartUserAccount("a1", true, true);

    private final UUID organizationId = UUID.randomUUID();
    private final UUID sisterId = UUID.randomUUID();
    private final UUID userId = UUID.randomUUID();
    private final MailAccountProperties properties = new MailAccountProperties();

    @Mock
    private UserQueryService userQueryService;
    @Mock
    private OrganizationMemberQueryService organizationMemberQueryService;
    @Mock
    private StalwartManagementClient managementClient;

    private MailAccountServiceImpl service;

    @BeforeEach
    void setUp() {
        properties.setDomains(List.of(organizationId + ":example.test:try.example.test",
                sisterId + ":example.test:try.example.test"));
        service = new MailAccountServiceImpl(properties, userQueryService, organizationMemberQueryService,
                managementClient, new LoggingService());
        haveUser("Ayla@example.test", UserKind.HUMAN, UserStatus.ACTIVE);
        when(managementClient.findDomainId("try.example.test")).thenReturn("d1");
    }

    private void haveUser(String email, UserKind kind, UserStatus status) {
        User user = User.builder().id(userId).email(email).kind(kind).status(status)
                .profile(UserProfile.builder().firstName("Ayla").lastName("Demir").build()).build();
        when(userQueryService.getUserEntitiesByIdsIncludingDeleted(organizationId, List.of(userId)))
                .thenReturn(List.of(user));
    }

    private void haveMember(UUID id, OrganizationMemberStatus status, OrganizationStatus organizationStatus) {
        when(organizationMemberQueryService.findMember(id, userId)).thenReturn(Optional.of(
                OrganizationMember.builder().status(status)
                        .organization(Organization.builder().status(organizationStatus).build()).build()));
    }

    private void haveAccount(StalwartUserAccount account) {
        when(managementClient.findAccount("d1", "ayla")).thenReturn(Optional.ofNullable(account));
    }

    @Nested
    @DisplayName("An active member")
    class ActiveMember {

        @BeforeEach
        void join() {
            haveMember(organizationId, OrganizationMemberStatus.ACTIVE, OrganizationStatus.ACTIVE);
        }

        @Test
        @DisplayName("Gets an account at the mail domain, by the name before the @")
        void withoutAccount_getsOne() {
            // Arrange: none yet.
            haveAccount(null);

            // Act: bring it in line.
            service.syncAccount(organizationId, userId);

            // Assert: created with the name others see.
            verify(managementClient).createAccount("d1", "ayla", "Ayla Demir");
        }

        @Test
        @DisplayName("Who came back gets the blocked account opened, and doing it again changes nothing")
        void blockedAccount_isOpenedOnce() {
            // Act: once with the account blocked, once with it open.
            haveAccount(BLOCKED);
            service.syncAccount(organizationId, userId);
            haveAccount(OPEN);
            service.syncAccount(organizationId, userId);

            // Assert: one change.
            verify(managementClient).changeAccess(BLOCKED, false);
            verify(managementClient, never()).changeAccess(OPEN, false);
            verify(managementClient, never()).createAccount(any(), any(), any());
        }
    }

    @Nested
    @DisplayName("Somebody without access")
    class WithoutAccess {

        @Test
        @DisplayName("Who left has the account blocked, and gets none when there is none")
        void whoLeft_isBlocked() {
            // Act: with an account, and without one.
            haveAccount(OPEN);
            service.syncAccount(organizationId, userId);
            haveAccount(null);
            service.syncAccount(organizationId, userId);

            // Assert: blocked once, never created.
            verify(managementClient).changeAccess(OPEN, true);
            verify(managementClient, never()).createAccount(any(), any(), any());
        }

        @Test
        @DisplayName("A disabled user, a disabled membership and a disabled organization all block")
        void everyDisabledState_blocks() {
            // Arrange: an open account.
            haveAccount(OPEN);

            // Act: each state by itself.
            haveMember(organizationId, OrganizationMemberStatus.DISABLED, OrganizationStatus.ACTIVE);
            service.syncAccount(organizationId, userId);
            haveMember(organizationId, OrganizationMemberStatus.ACTIVE, OrganizationStatus.DISABLED);
            service.syncAccount(organizationId, userId);
            haveMember(organizationId, OrganizationMemberStatus.ACTIVE, OrganizationStatus.ACTIVE);
            haveUser("ayla@example.test", UserKind.HUMAN, UserStatus.DISABLED);
            service.syncAccount(organizationId, userId);

            // Assert: blocked each time.
            verify(managementClient, times(3)).changeAccess(OPEN, true);
        }

        @Test
        @DisplayName("Who is still in another organization with the same mail domain keeps the mailbox")
        void memberOfASisterOrganization_keepsIt() {
            // Arrange: gone from one, active in the other.
            haveAccount(OPEN);
            haveMember(sisterId, OrganizationMemberStatus.ACTIVE, OrganizationStatus.ACTIVE);

            // Act: bring it in line.
            service.syncAccount(organizationId, userId);

            // Assert: left alone.
            verify(managementClient, never()).changeAccess(any(), anyBoolean());
        }
    }

    @Nested
    @DisplayName("Somebody who gets no account")
    class NotEntitled {

        @Test
        @DisplayName("A guest with an address elsewhere, an agent, and an organization without mail")
        void others_neverReachTheMailServer() {
            // Act: a guest whose domain only ends like ours, an agent, and an organization that was not set up.
            haveUser("ayla@notexample.test", UserKind.HUMAN, UserStatus.ACTIVE);
            service.syncAccount(organizationId, userId);
            haveUser("ayla@example.test", UserKind.AGENT, UserStatus.ACTIVE);
            service.syncAccount(organizationId, userId);
            service.syncAccount(UUID.randomUUID(), userId);

            // Assert: the mail server is not asked.
            verifyNoInteractions(managementClient);
        }
    }
}
