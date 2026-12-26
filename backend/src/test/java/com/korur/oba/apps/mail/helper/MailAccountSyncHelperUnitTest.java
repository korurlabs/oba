package com.korur.oba.apps.mail.helper;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

// 2. Third-party
import org.mockito.InOrder;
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
import com.korur.oba.apps.mail.dto.internal.MailAccountDomain;
import com.korur.oba.apps.mail.dto.internal.MailAccountOwner;
import com.korur.oba.apps.mail.entity.MailAccount;
import com.korur.oba.apps.mail.properties.MailAccountProperties;
import com.korur.oba.apps.mail.repository.MailAccountRepository;
import com.korur.oba.apps.mail.validator.MailboxValidator;
import com.korur.oba.connect.stalwart.client.StalwartManagementClient;
import com.korur.oba.connect.stalwart.dto.StalwartUserAccount;
import com.korur.oba.connect.stalwart.exception.ExceptionDomainStalwartError;
import com.korur.oba.dojo.exception.external.InternalProcessException;
import com.korur.oba.dojo.exception.internal.infrastructure.BadGatewayException;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.identity.entity.embedded.UserProfile;
import com.korur.oba.shrine.identity.enums.UserStatus;
import com.korur.oba.shrine.organization.entity.Organization;
import com.korur.oba.shrine.organization.entity.OrganizationMember;
import com.korur.oba.shrine.organization.enums.OrganizationMemberRole;
import com.korur.oba.shrine.organization.enums.OrganizationMemberStatus;
import com.korur.oba.shrine.organization.enums.OrganizationStatus;
import com.korur.oba.shrine.organization.service.OrganizationMemberQueryService;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-25
 * @updated 2026-12-25
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
@DisplayName("Bringing mail accounts in line")
class MailAccountSyncHelperUnitTest {

    private static final StalwartUserAccount OPEN = new StalwartUserAccount("a1", "ayla", true, false);
    private static final StalwartUserAccount BLOCKED = new StalwartUserAccount("a1", "ayla", true, true);
    private static final StalwartUserAccount OLD = new StalwartUserAccount("a0", "ayla.old", true, false);
    private static final MailAccountDomain DOMAIN = new MailAccountDomain("example.test", "example.test");

    private final UUID organizationId = UUID.randomUUID();
    private final UUID sisterId = UUID.randomUUID();
    private final UUID userId = UUID.randomUUID();
    private final List<MailAccount> earlier = new ArrayList<>();

    @Mock
    private MailAccountRepository repository;
    @Mock
    private MailAccountRecorder recorder;
    @Mock
    private OrganizationMemberQueryService organizationMemberQueryService;
    @Mock
    private StalwartManagementClient managementClient;

    private MailAccountSyncHelper helper;

    @BeforeEach
    void setUp() {
        MailAccountProperties properties = new MailAccountProperties();
        properties.setDomains(List.of(organizationId + ":example.test:example.test",
                sisterId + ":example.test:example.test"));
        helper = new MailAccountSyncHelper(properties, repository, recorder,
                new MailboxValidator(new LoggingService()), organizationMemberQueryService, managementClient,
                new LoggingService());
        when(managementClient.findDomainId("example.test")).thenReturn("d1");
    }

    private void sync(UserStatus status, String localPart) {
        User user = User.builder().id(userId).status(status)
                .profile(UserProfile.builder().firstName("Ayla").lastName("Demir").build()).build();
        helper.sync(new MailAccountOwner(user, DOMAIN, localPart, earlier, false));
    }

    private void syncActive() {
        sync(UserStatus.ACTIVE, "ayla");
    }

    private void haveMember(UUID id, OrganizationMemberRole role, OrganizationMemberStatus status,
                            OrganizationStatus organizationStatus) {
        when(organizationMemberQueryService.findMember(id, userId)).thenReturn(Optional.of(
                OrganizationMember.builder().status(status).role(role)
                        .organization(Organization.builder().status(organizationStatus).build()).build()));
    }

    private void haveActiveMember(UUID id) {
        haveMember(id, OrganizationMemberRole.MEMBER, OrganizationMemberStatus.ACTIVE, OrganizationStatus.ACTIVE);
    }

    private void haveAtAddress(StalwartUserAccount... accounts) {
        when(managementClient.findAccounts("d1", "ayla")).thenReturn(List.of(accounts));
    }

    private void haveOpenedBefore(UUID owner, StalwartUserAccount account) {
        MailAccount stored = MailAccount.builder().userId(owner).mailDomain("example.test")
                .accountId(account.id()).build();
        when(repository.findByAccountId(account.id())).thenReturn(Optional.of(stored));
        when(managementClient.readAccount(account.id())).thenReturn(Optional.of(account));
        if (userId.equals(owner)) {
            earlier.add(stored);
        }
    }

    @Nested
    @DisplayName("Somebody who works here")
    class Entitled {

        @BeforeEach
        void join() {
            haveActiveMember(organizationId);
        }

        @Test
        @DisplayName("Without an account gets one with the name others see")
        void withoutAccount_getsOne() {
            // Arrange: the server makes it shut.
            when(managementClient.createAccount("d1", "ayla", "Ayla Demir")).thenReturn(BLOCKED);

            // Act: bring them in line.
            syncActive();

            // Assert: it is written down as theirs before it lets them in.
            InOrder order = inOrder(recorder, managementClient);
            order.verify(managementClient).createAccount("d1", "ayla", "Ayla Demir");
            order.verify(recorder).record(userId, "example.test", "a1");
            order.verify(managementClient).openAccount(BLOCKED, "Ayla Demir");
        }

        @Test
        @DisplayName("A new account that cannot be written down stays shut")
        void failedRecord_leavesItShut() {
            // Arrange: the database does not answer.
            when(managementClient.createAccount("d1", "ayla", "Ayla Demir")).thenReturn(BLOCKED);
            doThrow(new IllegalStateException("no connection")).when(recorder).record(any(), any(), any());

            // Act and Assert: it fails, and nobody can sign in to what Oba does not know.
            assertThatThrownBy(MailAccountSyncHelperUnitTest.this::syncActive)
                    .isInstanceOf(IllegalStateException.class);
            verify(managementClient, never()).changeAccess(any(), anyBoolean());
            verify(managementClient, never()).openAccount(any(), any());
        }

        @Test
        @DisplayName("After a lost answer the shut account at the address is written down and opened")
        void lostAnswer_isMadeGoodByTheRetry() {
            // Arrange: it is there when Oba looks again.
            loseTheAnswer();
            haveAtAddress(BLOCKED);

            // Act: the outbox tries again.
            syncActive();

            // Assert: the same account, once.
            InOrder order = inOrder(recorder, managementClient);
            order.verify(recorder).record(userId, "example.test", "a1");
            order.verify(managementClient).openAccount(BLOCKED, "Ayla Demir");
            verify(managementClient).createAccount(any(), any(), any());
        }

        @Test
        @DisplayName("After a lost answer and another address only the account at the new one opens")
        void lostAnswerAndNewAddress_opensOnlyTheNewOne() {
            // Arrange: the retry no longer looks at the first address.
            StalwartUserAccount fresh = new StalwartUserAccount("a9", "ayla.new", true, true);
            loseTheAnswer();
            when(managementClient.createAccount("d1", "ayla.new", "Ayla Demir")).thenReturn(fresh);

            // Act: the outbox tries again.
            sync(UserStatus.ACTIVE, "ayla.new");

            // Assert: the one Oba does not know was made shut and stays so.
            verify(recorder).record(userId, "example.test", "a9");
            verify(managementClient).openAccount(fresh, "Ayla Demir");
            verify(managementClient, times(1)).openAccount(any(), any());
            verify(managementClient, never()).changeAccess(any(), anyBoolean());
        }

        @Test
        @DisplayName("After a lost answer and a deleted user nothing opens")
        void lostAnswerAndDeletedUser_opensNothing() {
            // Arrange: a deleted user has no address any more.
            loseTheAnswer();

            // Act: the outbox tries again.
            sync(UserStatus.DISABLED, "");

            // Assert: the account Oba does not know was made shut and stays so.
            verify(managementClient, never()).changeAccess(any(), anyBoolean());
            verify(managementClient, never()).openAccount(any(), any());
            verifyNoInteractions(recorder);
        }

        // The server makes the account, but Oba never hears so.
        private void loseTheAnswer() {
            when(managementClient.createAccount("d1", "ayla", "Ayla Demir"))
                    .thenThrow(new BadGatewayException(ExceptionDomainStalwartError.UPS_STALWART_UNAVAILABLE));
            assertThatThrownBy(MailAccountSyncHelperUnitTest.this::syncActive)
                    .isInstanceOf(BadGatewayException.class);
        }

        @Test
        @DisplayName("An account that a sign-in made meanwhile is opened and written down as theirs")
        void accountMadeMeanwhile_isOpened() {
            // Arrange: not there when Oba looked, there when Oba wanted to make it.
            when(managementClient.createAccount("d1", "ayla", "Ayla Demir")).thenReturn(BLOCKED);

            // Act: bring them in line.
            syncActive();

            // Assert: that one.
            verify(recorder).record(userId, "example.test", "a1");
            verify(managementClient).openAccount(BLOCKED, "Ayla Demir");
        }

        @Test
        @DisplayName("An open account that Oba does not know gets the name others see")
        void openUnknownAccount_getsTheName() {
            // Arrange: made by an administrator of the mail server, without a name.
            haveAtAddress(OPEN);

            // Act: bring them in line.
            syncActive();

            // Assert: written down and named.
            verify(recorder).record(userId, "example.test", "a1");
            verify(managementClient).openAccount(OPEN, "Ayla Demir");
        }

        @Test
        @DisplayName("An account that another request wrote down for somebody else meanwhile stays shut")
        void accountOfSomebodyElseMeanwhile_staysShut() {
            // Arrange: known by the time it is written down.
            haveAtAddress(BLOCKED);
            when(recorder.record(any(), any(), any())).thenReturn(Optional.of(
                    MailAccount.builder().userId(UUID.randomUUID()).accountId("a1").build()));

            // Act and Assert: refused.
            assertThatThrownBy(MailAccountSyncHelperUnitTest.this::syncActive)
                    .isInstanceOf(InternalProcessException.class);
            verify(managementClient, never()).openAccount(any(), any());
        }

        @Test
        @DisplayName("With an open account keeps it as it is")
        void openAccount_staysAsItIs() {
            // Arrange: in line already.
            haveAtAddress(OPEN);
            haveOpenedBefore(userId, OPEN);

            // Act: bring them in line again.
            syncActive();

            // Assert: nothing changes.
            verify(managementClient, never()).changeAccess(any(), anyBoolean());
            verify(managementClient, never()).openAccount(any(), any());
            verify(managementClient, never()).createAccount(any(), any(), any());
            verifyNoInteractions(recorder);
        }

        @Test
        @DisplayName("Who came back gets the blocked account opened")
        void blockedAccount_isOpened() {
            // Arrange: shut when they left.
            haveAtAddress(BLOCKED);
            haveOpenedBefore(userId, BLOCKED);

            // Act: bring them in line.
            syncActive();

            // Assert: the same account.
            verify(managementClient).openAccount(BLOCKED, "Ayla Demir");
        }

        @Test
        @DisplayName("An account is written down as theirs before it opens")
        void unknownAccount_isRecordedFirst() {
            // Arrange: a sign-in made a shut one that Oba does not know.
            haveAtAddress(BLOCKED);

            // Act: bring them in line.
            syncActive();

            // Assert: otherwise a failure in between would leave an open one that nobody blocks later.
            InOrder order = inOrder(recorder, managementClient);
            order.verify(recorder).record(userId, "example.test", "a1");
            order.verify(managementClient).openAccount(BLOCKED, "Ayla Demir");
        }

        @Test
        @DisplayName("With another address has the account of the old one blocked")
        void newAddress_blocksTheOldAccount() {
            // Arrange: an account at the old address and one at the new.
            haveOpenedBefore(userId, OLD);
            haveAtAddress(OPEN);

            // Act: bring them in line.
            syncActive();

            // Assert: only the old one.
            verify(managementClient).changeAccess(OLD, true);
            verify(managementClient, never()).changeAccess(eq(OPEN), anyBoolean());
        }

        @Test
        @DisplayName("Has an account in another spelling of the address blocked")
        void otherSpelling_isBlocked() {
            // Arrange: a sign-in with a capital letter made a second one.
            StalwartUserAccount capital = new StalwartUserAccount("a2", "Ayla", true, false);
            haveAtAddress(OPEN, capital);

            // Act: bring them in line.
            syncActive();

            // Assert: only that one.
            verify(managementClient).changeAccess(capital, true);
            verify(managementClient, never()).changeAccess(eq(OPEN), anyBoolean());
        }

        @Test
        @DisplayName("An earlier account that an administrator deleted is passed over")
        void deletedAccount_isPassedOver() {
            // Arrange: the server no longer has it.
            haveOpenedBefore(userId, OLD);
            when(managementClient.readAccount("a0")).thenReturn(Optional.empty());
            haveAtAddress(OPEN);

            // Act: bring them in line.
            syncActive();

            // Assert: there is nothing to block.
            verify(managementClient, never()).changeAccess(any(), anyBoolean());
        }
    }

    @Nested
    @DisplayName("An address that was somebody else's")
    class AddressOfSomebodyElse {

        @BeforeEach
        void setUp() {
            haveActiveMember(organizationId);
            haveOpenedBefore(UUID.randomUUID(), BLOCKED);
            haveAtAddress(BLOCKED);
        }

        @Test
        @DisplayName("Its account is not handed over")
        void account_isNotHandedOver() {
            // Act and Assert: a mistake no retry repairs, and the account stays shut.
            assertThatThrownBy(MailAccountSyncHelperUnitTest.this::syncActive)
                    .isInstanceOf(InternalProcessException.class);
            verify(managementClient, never()).openAccount(BLOCKED, "Ayla Demir");
            verifyNoInteractions(recorder);
        }

        @Test
        @DisplayName("The account of a colleague whose user is gone stays shut")
        void accountOfADeletedUser_isNotHandedOver() {
            // Arrange: the record outlives its user.
            haveOpenedBefore(null, BLOCKED);

            // Act and Assert: the mail in it is still not theirs.
            assertThatThrownBy(MailAccountSyncHelperUnitTest.this::syncActive)
                    .isInstanceOf(InternalProcessException.class);
            verify(managementClient, never()).changeAccess(any(), anyBoolean());
            verify(managementClient, never()).openAccount(any(), any());
        }

        @Test
        @DisplayName("The user's own earlier account is blocked all the same")
        void ownEarlierAccount_isStillBlocked() {
            // Arrange: an account at the address they had before.
            haveOpenedBefore(userId, OLD);

            // Act: refused because of the new address.
            assertThatThrownBy(MailAccountSyncHelperUnitTest.this::syncActive)
                    .isInstanceOf(InternalProcessException.class);

            // Assert: the refusal leaves no open account behind.
            verify(managementClient).changeAccess(OLD, true);
        }

        @Test
        @DisplayName("Somebody without access does not get it blocked for its owner")
        void withoutAccess_leavesItAlone() {
            // Arrange: its owner works here, the user at hand does not.
            haveAtAddress(OPEN);

            // Act: a disabled user with this address.
            sync(UserStatus.DISABLED, "ayla");

            // Assert: the owner's own membership decides about it.
            verify(managementClient, never()).changeAccess(any(), anyBoolean());
            verify(managementClient, never()).openAccount(any(), any());
        }
    }

    @Nested
    @DisplayName("Mailboxes at a domain of their own")
    class OtherDomain {

        private static final MailAccountDomain TRY = new MailAccountDomain("example.test", "try.example.test");

        @BeforeEach
        void setUp() {
            MailAccountProperties properties = new MailAccountProperties();
            properties.setDomains(List.of(organizationId + ":example.test:try.example.test"));
            helper = new MailAccountSyncHelper(properties, repository, recorder,
                    new MailboxValidator(new LoggingService()), organizationMemberQueryService, managementClient,
                    new LoggingService());
            when(managementClient.findDomainId("try.example.test")).thenReturn("d1");
            when(managementClient.createAccount("d1", "ayla", "Ayla Demir")).thenReturn(BLOCKED);
            haveActiveMember(organizationId);
        }

        private void sync(boolean isVisitor) {
            User user = User.builder().id(userId).status(UserStatus.ACTIVE)
                    .profile(UserProfile.builder().firstName("Ayla").lastName("Demir").build()).build();
            helper.sync(new MailAccountOwner(user, TRY, "ayla", earlier, isVisitor));
        }

        @Test
        @DisplayName("Nobody gets one before they come for it")
        void notHereYet_getsNone() {
            // Act: their membership is handled.
            sync(false);

            // Assert: nothing is made.
            verify(managementClient, never()).createAccount(any(), any(), any());
            verifyNoInteractions(recorder);
        }

        @Test
        @DisplayName("One that a sign-in made stays shut until its owner comes for it")
        void madeByASignIn_staysShut() {
            // Arrange: Oba cannot tell whose sign-in it was.
            haveAtAddress(BLOCKED);

            // Act: their membership is handled.
            sync(false);

            // Assert: not opened, and not given to anybody.
            verify(managementClient, never()).openAccount(any(), any());
            verifyNoInteractions(recorder);
        }

        @Test
        @DisplayName("Whoever comes for theirs gets it, under their name")
        void visitor_getsOne() {
            // Act: their first visit.
            sync(true);

            // Assert: written down, then opened.
            InOrder order = inOrder(recorder, managementClient);
            order.verify(recorder).record(userId, "try.example.test", "a1");
            order.verify(managementClient).openAccount(BLOCKED, "Ayla Demir");
        }

        @Test
        @DisplayName("One that was made in advance earlier stays open")
        void madeInAdvance_staysOpen() {
            // Arrange: open, and theirs.
            haveAtAddress(OPEN);
            haveOpenedBefore(userId, OPEN);

            // Act: their membership is handled.
            sync(false);

            // Assert: left as it is.
            verify(managementClient, never()).changeAccess(any(), anyBoolean());
            verify(managementClient, never()).openAccount(any(), any());
        }

        @Test
        @DisplayName("Who came back to the organization gets the known one opened again")
        void knownOne_isOpenedAgain() {
            // Arrange: shut when they left.
            haveAtAddress(BLOCKED);
            haveOpenedBefore(userId, BLOCKED);

            // Act: their membership is handled.
            sync(false);

            // Assert: mail to them arrives again.
            verify(managementClient).openAccount(BLOCKED, "Ayla Demir");
        }
    }

    @Nested
    @DisplayName("Somebody without access")
    class NotEntitled {

        @BeforeEach
        void setUp() {
            haveAtAddress(OPEN);
            haveOpenedBefore(userId, OPEN);
        }

        @Test
        @DisplayName("Who left has the account blocked")
        void whoLeft_isBlocked() {
            // Act: no membership any more.
            syncActive();

            // Assert: shut.
            verify(managementClient).changeAccess(OPEN, true);
        }

        @Test
        @DisplayName("A guest has the account blocked")
        void guest_isBlocked() {
            // Arrange: no longer a member of the staff.
            haveMember(organizationId, OrganizationMemberRole.GUEST, OrganizationMemberStatus.ACTIVE,
                    OrganizationStatus.ACTIVE);

            // Act: bring them in line.
            syncActive();

            // Assert: shut.
            verify(managementClient).changeAccess(OPEN, true);
        }

        @Test
        @DisplayName("A disabled membership blocks the account")
        void disabledMembership_isBlocked() {
            // Arrange: an administrator disabled it.
            haveMember(organizationId, OrganizationMemberRole.MEMBER, OrganizationMemberStatus.DISABLED,
                    OrganizationStatus.ACTIVE);

            // Act: bring them in line.
            syncActive();

            // Assert: shut.
            verify(managementClient).changeAccess(OPEN, true);
        }

        @Test
        @DisplayName("A disabled organization blocks the account")
        void disabledOrganization_isBlocked() {
            // Arrange: the whole organization is off.
            haveMember(organizationId, OrganizationMemberRole.MEMBER, OrganizationMemberStatus.ACTIVE,
                    OrganizationStatus.DISABLED);

            // Act: bring them in line.
            syncActive();

            // Assert: shut.
            verify(managementClient).changeAccess(OPEN, true);
        }

        @Test
        @DisplayName("A disabled user has the account blocked, whatever the membership says")
        void disabledUser_isBlocked() {
            // Arrange: still a member.
            haveActiveMember(organizationId);

            // Act: bring them in line.
            sync(UserStatus.DISABLED, "ayla");

            // Assert: shut.
            verify(managementClient).changeAccess(OPEN, true);
        }

        @Test
        @DisplayName("An address elsewhere leaves the earlier account blocked, found without the address")
        void addressElsewhere_blocksByTheStoredId() {
            // Arrange: still a member.
            haveActiveMember(organizationId);

            // Act: their address names no mailbox any more.
            sync(UserStatus.ACTIVE, "");

            // Assert: shut, and no address was looked for.
            verify(managementClient).changeAccess(OPEN, true);
            verify(managementClient, never()).findAccounts(any(), any());
        }

        @Test
        @DisplayName("An address that is a group's by now leaves the earlier account blocked all the same")
        void addressOfAGroup_stillBlocksTheAccount() {
            // Arrange: the mail server refuses to take the group for a person's account.
            when(managementClient.findAccounts("d1", "ayla"))
                    .thenThrow(new BadGatewayException(ExceptionDomainStalwartError.UPS_STALWART_UNAVAILABLE));

            // Act and Assert: it fails, but only after the account was shut.
            assertThatThrownBy(MailAccountSyncHelperUnitTest.this::syncActive)
                    .isInstanceOf(BadGatewayException.class);
            verify(managementClient).changeAccess(OPEN, true);
        }

        @Test
        @DisplayName("No account is created for them")
        void withoutAccount_getsNone() {
            // Arrange: never had one.
            haveAtAddress();
            earlier.clear();

            // Act: bring them in line.
            syncActive();

            // Assert: none.
            verify(managementClient, never()).createAccount(any(), any(), any());
        }

        @Test
        @DisplayName("Who is still in another organization with the same mail domain keeps the mailbox")
        void memberOfASisterOrganization_keepsIt() {
            // Arrange: gone from one, active in the other.
            haveActiveMember(sisterId);

            // Act: bring them in line.
            syncActive();

            // Assert: left alone.
            verify(managementClient, never()).changeAccess(any(), anyBoolean());
            verify(managementClient, never()).openAccount(any(), any());
        }
    }
}
