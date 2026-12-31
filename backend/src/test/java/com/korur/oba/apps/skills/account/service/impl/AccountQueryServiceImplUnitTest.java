package com.korur.oba.apps.skills.account.service.impl;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

// 3. Java SDK
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.skills.account.entity.Account;
import com.korur.oba.apps.skills.account.enums.AccountProvider;
import com.korur.oba.apps.skills.account.mapper.AccountMapper;
import com.korur.oba.apps.skills.account.repository.AccountRepository;
import com.korur.oba.apps.skills.account.repository.AccountUserRepository;
import com.korur.oba.dojo.logging.service.LoggingService;

/**
 * Other domains look accounts up through this service: the session list filters by one account and names the
 * account each session ran under. Both stay inside the organization of the request, and only Claude accounts can
 * match the emails a session reported.
 */
@ExtendWith(MockitoExtension.class)
class AccountQueryServiceImplUnitTest {

    @Mock
    private AccountRepository accountRepository;
    @Mock
    private AccountUserRepository accountUserRepository;
    @Mock
    private AccountMapper accountMapper;
    @Mock
    private LoggingService loggingService;

    private AccountQueryServiceImpl accountQueryService;
    private UUID organizationId;

    @BeforeEach
    void setUp() {
        accountQueryService = new AccountQueryServiceImpl(accountRepository, accountUserRepository, accountMapper,
                loggingService);
        organizationId = UUID.randomUUID();
    }

    @Nested
    @DisplayName("Looking up one account of the organization for a filter of another domain")
    class FindEntityById {

        @Test
        @DisplayName("An account of the organization is found")
        void accountOfTheOrganization_isFound() {
            // Arrange: the organization has the account.
            Account account = anAccount("ada@claude.example");
            when(accountRepository.findByIdAndOrganizationId(account.getId(), organizationId))
                    .thenReturn(Optional.of(account));

            // Act: the session list looks up the account it filters by.
            Optional<Account> found = accountQueryService.findEntityById(organizationId, account.getId());

            // Assert: the account is found.
            assertSame(account, found.orElseThrow());
        }

        @Test
        @DisplayName("An account of another organization is not found, the same as an unknown id")
        void accountOfAnotherOrganization_isNotFound() {
            // Arrange: the repository finds no account of that id within the organization of the request.
            UUID foreignAccountId = UUID.randomUUID();
            when(accountRepository.findByIdAndOrganizationId(foreignAccountId, organizationId))
                    .thenReturn(Optional.empty());

            // Act: the session list looks up the account it filters by.
            Optional<Account> found = accountQueryService.findEntityById(organizationId, foreignAccountId);

            // Assert: no account is found.
            assertTrue(found.isEmpty());
        }
    }

    @Nested
    @DisplayName("Reading the Claude accounts a page of sessions ran under, by their emails")
    class FindEntitiesByEmails {

        @Test
        @DisplayName("Only Claude accounts of the organization are asked for, in one query for every email")
        void emails_readClaudeAccountsInOneQuery() {
            // Arrange: a page of sessions reported two account emails, and the organization has both accounts.
            Set<String> accountEmails = Set.of("ada@claude.example", "bo@claude.example");
            Account ada = anAccount("ada@claude.example");
            Account bo = anAccount("bo@claude.example");
            when(accountRepository.findByOrganizationIdAndProviderAndAccountEmailIn(organizationId,
                    AccountProvider.CLAUDE, accountEmails)).thenReturn(List.of(ada, bo));

            // Act: the session list reads the accounts of the page.
            List<Account> accounts = accountQueryService.findEntitiesByEmails(organizationId, accountEmails);

            // Assert: both accounts come back from one query that asks for Claude accounts only.
            assertEquals(List.of(ada, bo), accounts);
            verify(accountRepository).findByOrganizationIdAndProviderAndAccountEmailIn(organizationId,
                    AccountProvider.CLAUDE, accountEmails);
        }

        @Test
        @DisplayName("No emails means no accounts and no query")
        void noEmails_readNothingWithoutAQuery() {
            // Arrange: a page of sessions that reported no account.
            Set<String> accountEmails = Set.of();

            // Act: the session list reads the accounts of the page.
            List<Account> accounts = accountQueryService.findEntitiesByEmails(organizationId, accountEmails);

            // Assert: no accounts, and the database was not asked.
            assertTrue(accounts.isEmpty());
            verifyNoInteractions(accountRepository);
        }
    }

    private Account anAccount(String accountEmail) {
        return Account.builder()
                .id(UUID.randomUUID())
                .organizationId(organizationId)
                .provider(AccountProvider.CLAUDE)
                .accountEmail(accountEmail)
                .accountOrganizationName("Acme")
                .build();
    }
}
