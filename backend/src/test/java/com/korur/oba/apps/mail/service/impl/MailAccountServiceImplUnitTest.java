package com.korur.oba.apps.mail.service.impl;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

// 2. Third-party
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

// 3. Java SDK
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.mail.dto.internal.MailAccountDomain;
import com.korur.oba.apps.mail.dto.internal.MailAccountOwner;
import com.korur.oba.apps.mail.entity.MailAccount;
import com.korur.oba.apps.mail.helper.MailAccountSyncHelper;
import com.korur.oba.apps.mail.properties.MailAccountProperties;
import com.korur.oba.apps.mail.repository.MailAccountRepository;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.identity.enums.UserKind;
import com.korur.oba.shrine.identity.service.UserQueryService;

import static org.assertj.core.api.Assertions.assertThat;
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
@DisplayName("Choosing whose mail accounts are brought in line")
class MailAccountServiceImplUnitTest {

    private final UUID organizationId = UUID.randomUUID();
    private final UUID userId = UUID.randomUUID();

    @Mock
    private MailAccountRepository repository;
    @Mock
    private MailAccountSyncHelper syncHelper;
    @Mock
    private UserQueryService userQueryService;

    private MailAccountServiceImpl service;

    @BeforeEach
    void setUp() {
        MailAccountProperties properties = new MailAccountProperties();
        properties.setDomains(List.of(organizationId + ":example.test:try.example.test"));
        service = new MailAccountServiceImpl(properties, repository, syncHelper, userQueryService,
                new LoggingService());
    }

    private void haveUser(UUID organization, String email, UserKind kind) {
        when(userQueryService.getUserEntitiesByIdsIncludingDeleted(organization, List.of(userId)))
                .thenReturn(List.of(User.builder().id(userId).email(email).kind(kind).build()));
    }

    @Nested
    @DisplayName("Bringing an account in line")
    class SyncAccount {

        private MailAccountOwner findOwner() {
            ArgumentCaptor<MailAccountOwner> owner = ArgumentCaptor.forClass(MailAccountOwner.class);
            verify(syncHelper).sync(owner.capture());
            return owner.getValue();
        }

        @Test
        @DisplayName("The mailbox is named by the address in Oba, in lower case")
        void member_isBroughtInLine() {
            // Arrange: an address with a capital letter.
            haveUser(organizationId, "Ayla@example.test", UserKind.HUMAN);

            // Act: bring it in line.
            service.syncAccount(organizationId, userId);

            // Assert: the person and the domains of the organization.
            assertThat(findOwner().user().getId()).isEqualTo(userId);
            assertThat(findOwner().localPart()).isEqualTo("ayla");
            assertThat(findOwner().domain()).isEqualTo(new MailAccountDomain("example.test", "try.example.test"));
        }

        @Test
        @DisplayName("A deleted user with an account from before is still handled")
        void deletedUser_isHandledByTheStoredAccount() {
            // Arrange: the address is gone, the account is not.
            MailAccount stored = MailAccount.builder().userId(userId).accountId("a0").build();
            haveUser(organizationId, "deleted-1@anonymized.local", UserKind.HUMAN);
            when(repository.findAllByUserIdAndMailDomain(userId, "try.example.test")).thenReturn(List.of(stored));

            // Act: bring it in line.
            service.syncAccount(organizationId, userId);

            // Assert: without an address, but with the account to block.
            assertThat(findOwner().localPart()).isEmpty();
            assertThat(findOwner().earlier()).containsExactly(stored);
        }

        @Test
        @DisplayName("An address that only ends like the organization's names no mailbox")
        void addressElsewhere_isPassedOver() {
            // Arrange: another domain.
            haveUser(organizationId, "ayla@notexample.test", UserKind.HUMAN);

            // Act: bring it in line.
            service.syncAccount(organizationId, userId);

            // Assert: nothing to do.
            verifyNoInteractions(syncHelper);
        }

        @Test
        @DisplayName("An agent has no mailbox")
        void agent_isPassedOver() {
            // Arrange: an agent with an address of the organization.
            haveUser(organizationId, "helper@example.test", UserKind.AGENT);

            // Act: bring it in line.
            service.syncAccount(organizationId, userId);

            // Assert: nothing to do.
            verifyNoInteractions(syncHelper);
        }

        @Test
        @DisplayName("An organization without a mail domain has no mailboxes")
        void organizationWithoutMail_isPassedOver() {
            // Arrange: the same person in an organization that was not set up.
            UUID other = UUID.randomUUID();
            haveUser(other, "ayla@example.test", UserKind.HUMAN);

            // Act: bring it in line.
            service.syncAccount(other, userId);

            // Assert: nothing to do.
            verifyNoInteractions(syncHelper);
        }

        @Test
        @DisplayName("A user Oba does not know is passed over")
        void unknownUser_isPassedOver() {
            // Act: nobody has this id.
            service.syncAccount(organizationId, userId);

            // Assert: nothing to do.
            verifyNoInteractions(syncHelper);
        }
    }
}
