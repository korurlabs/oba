package com.korur.oba.apps.mail.service.impl;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

// 3. Java SDK
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.mail.entity.MailAccount;
import com.korur.oba.apps.mail.helper.MailAccountQueueHelper;
import com.korur.oba.apps.mail.helper.MailAccountRecorder;
import com.korur.oba.apps.mail.properties.MailAccountProperties;
import com.korur.oba.apps.mail.repository.MailAccountRepository;
import com.korur.oba.connect.stalwart.client.StalwartManagementClient;
import com.korur.oba.connect.stalwart.dto.StalwartUserAccount;
import com.korur.oba.connect.stalwart.properties.StalwartProperties;
import com.korur.oba.dojo.exception.external.InternalProcessException;
import com.korur.oba.dojo.exception.internal.business.ValidationException;
import com.korur.oba.dojo.exception.internal.infrastructure.ServiceUnavailableException;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.identity.entity.embedded.UserProfile;
import com.korur.oba.shrine.identity.enums.UserKind;
import com.korur.oba.shrine.identity.enums.UserStatus;
import com.korur.oba.shrine.identity.service.UserQueryService;
import com.korur.oba.shrine.organization.entity.Organization;
import com.korur.oba.shrine.organization.entity.OrganizationMember;
import com.korur.oba.shrine.organization.enums.OrganizationMemberRole;
import com.korur.oba.shrine.organization.enums.OrganizationMemberStatus;
import com.korur.oba.shrine.organization.enums.OrganizationStatus;
import com.korur.oba.shrine.organization.service.OrganizationMemberQueryService;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
@DisplayName("Keeping a mail account in line with the membership")
class MailAccountServiceImplUnitTest {

    private static final StalwartUserAccount OPEN = new StalwartUserAccount("a1", "ayla", true, false);
    private static final StalwartUserAccount BLOCKED = new StalwartUserAccount("a1", "ayla", true, true);

    private final UUID organizationId = UUID.randomUUID();
    private final UUID sisterId = UUID.randomUUID();
    private final UUID userId = UUID.randomUUID();
    private final StalwartProperties stalwartProperties = new StalwartProperties();
    private final MailAccountProperties properties = new MailAccountProperties();

    @Mock
    private MailAccountRepository repository;
    @Mock
    private UserQueryService userQueryService;
    @Mock
    private OrganizationMemberQueryService organizationMemberQueryService;
    @Mock
    private StalwartManagementClient managementClient;

    @Mock
    private MailAccountQueueHelper queueHelper;

    private MailAccountServiceImpl service;

    @BeforeEach
    void setUp() {
        properties.setDomains(List.of(organizationId + ":example.test:try.example.test",
                sisterId + ":example.test:try.example.test"));
        service = new MailAccountServiceImpl(stalwartProperties, properties, repository,
                new MailAccountRecorder(repository), userQueryService, organizationMemberQueryService, managementClient,
                queueHelper, new LoggingService());
        stalwartProperties.setInternalUrl("http://stalwart");
        stalwartProperties.setManagementApiKey("API_key");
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
                OrganizationMember.builder().status(status).role(OrganizationMemberRole.MEMBER)
                        .organization(Organization.builder().status(organizationStatus).build()).build()));
    }

    private void haveAccount(StalwartUserAccount account) {
        List<StalwartUserAccount> accounts = new ArrayList<>();
        if (account != null) {
            accounts.add(account);
        }
        when(managementClient.findAccounts("d1", "ayla")).thenReturn(accounts);
    }

    private void haveStored(UUID owner, StalwartUserAccount... accounts) {
        List<MailAccount> stored = new ArrayList<>();
        for (StalwartUserAccount account : accounts) {
            MailAccount one = MailAccount.builder().userId(owner).mailDomain("try.example.test")
                    .accountId(account.id()).build();
            stored.add(one);
            when(repository.findByAccountId(account.id())).thenReturn(Optional.of(one));
            when(managementClient.readAccount(account.id())).thenReturn(Optional.of(account));
        }
        when(repository.findAllByUserIdAndMailDomain(owner, "try.example.test")).thenReturn(stored);
    }

    @Nested
    @DisplayName("Queueing everybody")
    class QueueAccounts {

        @Test
        @DisplayName("Every active member is queued, and an organization without a mail domain is told so")
        void members_areQueued() {
            // Arrange: three members, and an administrator.
            User admin = User.builder().id(UUID.randomUUID()).build();
            when(queueHelper.queue(null, organizationId)).thenReturn(3);

            // Act and Assert: queued; the other organization gets an error instead of nothing.
            assertThat(service.queueAccounts(organizationId, admin)).isEqualTo(3);
            assertThatThrownBy(() -> service.queueAccounts(UUID.randomUUID(), admin))
                    .isInstanceOf(ValidationException.class);
        }

        @Test
        @DisplayName("At a start everybody is queued, but only with a key to manage the accounts")
        void start_queuesEverybody() {
            // Act: without a key, then with one.
            stalwartProperties.setManagementApiKey("");
            service.queueAllAccounts();
            verifyNoInteractions(queueHelper);
            stalwartProperties.setManagementApiKey("API_key");
            service.queueAllAccounts();

            // Assert: every member of every organization, once.
            verify(queueHelper).queue(null, null);
        }

        @Test
        @DisplayName("Without the key to manage accounts nobody is queued, and the administrator is told")
        void withoutKey_isRefused() {
            // Arrange: a mail server, and no key.
            stalwartProperties.setManagementApiKey("");

            // Act and Assert: an error, and no member waits for an account that never comes.
            assertThatThrownBy(() -> service.queueAccounts(organizationId, User.builder().id(UUID.randomUUID()).build()))
                    .isInstanceOf(ServiceUnavailableException.class);
            verifyNoInteractions(queueHelper);
        }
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
            when(managementClient.createAccount("d1", "ayla", "Ayla Demir")).thenReturn(OPEN);

            // Act: bring it in line.
            service.syncAccount(organizationId, userId);

            // Assert: created with the name others see, and remembered as theirs.
            ArgumentCaptor<MailAccount> stored = ArgumentCaptor.forClass(MailAccount.class);
            verify(repository).save(stored.capture());
            assertThat(stored.getValue().getAccountId()).isEqualTo("a1");
            assertThat(stored.getValue().getUserId()).isEqualTo(userId);
            assertThat(stored.getValue().getMailDomain()).isEqualTo("try.example.test");
        }

        @Test
        @DisplayName("A shut account that a sign-in made and Oba gave to nobody is opened and remembered")
        void accountMadeMeanwhile_isOpened() {
            // Arrange: not there when Oba looked, there when Oba made it.
            haveAccount(null);
            when(managementClient.createAccount("d1", "ayla", "Ayla Demir")).thenReturn(BLOCKED);

            // Act: bring it in line.
            service.syncAccount(organizationId, userId);

            // Assert: opened, and hers from now on.
            verify(managementClient).changeAccess(BLOCKED, false);
            ArgumentCaptor<MailAccount> saved = ArgumentCaptor.forClass(MailAccount.class);
            verify(repository).save(saved.capture());
            assertThat(saved.getValue().getUserId()).isEqualTo(userId);
            assertThat(saved.getValue().getAccountId()).isEqualTo(BLOCKED.id());
        }

        @Test
        @DisplayName("The account of a colleague whose user is gone stays shut for whoever gets the address")
        void accountOfADeletedUser_isRefused() {
            // Arrange: the row outlives its user.
            haveStored(null, BLOCKED);
            haveAccount(BLOCKED);

            // Act and Assert: refused.
            assertThatThrownBy(() -> service.syncAccount(organizationId, userId))
                    .isInstanceOf(InternalProcessException.class);
            verify(managementClient, never()).changeAccess(any(), anyBoolean());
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
    @DisplayName("Somebody with another address")
    class ChangedAddress {

        private static final StalwartUserAccount OLD = new StalwartUserAccount("a0", "ayla.old", true, false);

        @BeforeEach
        void join() {
            haveMember(organizationId, OrganizationMemberStatus.ACTIVE, OrganizationStatus.ACTIVE);
        }

        @Test
        @DisplayName("The account of the old address is blocked, that of the new one opened")
        void newAddress_blocksTheOldAccount() {
            // Arrange: an account at the old address, a shut one at the new.
            haveStored(userId, OLD);
            haveAccount(BLOCKED);

            // Act: bring it in line.
            service.syncAccount(organizationId, userId);

            // Assert: one open account.
            verify(managementClient).changeAccess(OLD, true);
            verify(managementClient).changeAccess(BLOCKED, false);
        }

        @Test
        @DisplayName("An address outside the domain, and a deleted user, leave no open account")
        void addressElsewhere_blocksByTheStoredId() {
            // Arrange: an account from before.
            haveStored(userId, OLD);

            // Act: an address elsewhere.
            haveUser("deleted-1@anonymized.local", UserKind.HUMAN, UserStatus.DISABLED);
            service.syncAccount(organizationId, userId);

            // Assert: found without the address.
            verify(managementClient).changeAccess(OLD, true);
        }

        @Test
        @DisplayName("The account of an address that was somebody else's is not handed over, opened or blocked")
        void addressOfSomebodyElse_isRefused() {
            // Arrange: opened for another user before.
            haveStored(UUID.randomUUID(), BLOCKED);
            haveAccount(BLOCKED);

            // Act and Assert: a mistake no retry repairs.
            assertThatThrownBy(() -> service.syncAccount(organizationId, userId))
                    .isInstanceOf(InternalProcessException.class);
            verify(managementClient, never()).changeAccess(any(), anyBoolean());
            verify(managementClient, never()).createAccount(any(), any(), any());
        }

        @Test
        @DisplayName("An account in another spelling is shut beside the right one")
        void otherSpelling_isBlocked() {
            // Arrange: a sign-in with a capital letter made a second one.
            StalwartUserAccount capital = new StalwartUserAccount("a2", "Ayla", true, false);
            when(managementClient.findAccounts("d1", "ayla")).thenReturn(List.of(OPEN, capital));

            // Act: bring it in line.
            service.syncAccount(organizationId, userId);

            // Assert: only that one.
            verify(managementClient).changeAccess(capital, true);
            verify(managementClient, never()).changeAccess(eq(OPEN), anyBoolean());
        }
    }

    @Nested
    @DisplayName("Somebody without access")
    class WithoutAccess {

        @Test
        @DisplayName("A member who becomes a guest has the account blocked, and opened again as a member")
        void guest_hasNoMailbox() {
            // Arrange: a guest with an account from before.
            haveStored(userId, OPEN);
            haveAccount(OPEN);
            when(organizationMemberQueryService.findMember(organizationId, userId)).thenReturn(Optional.of(
                    OrganizationMember.builder().status(OrganizationMemberStatus.ACTIVE)
                            .role(OrganizationMemberRole.GUEST).organization(Organization.builder()
                                    .status(OrganizationStatus.ACTIVE).build()).build()));

            // Act: as a guest, then as a member again.
            service.syncAccount(organizationId, userId);
            haveStored(userId, BLOCKED);
            haveAccount(BLOCKED);
            haveMember(organizationId, OrganizationMemberStatus.ACTIVE, OrganizationStatus.ACTIVE);
            service.syncAccount(organizationId, userId);

            // Assert: shut, then open.
            verify(managementClient).changeAccess(OPEN, true);
            verify(managementClient).changeAccess(BLOCKED, false);
        }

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
