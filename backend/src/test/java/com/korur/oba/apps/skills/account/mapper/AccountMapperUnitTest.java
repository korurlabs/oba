package com.korur.oba.apps.skills.account.mapper;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

// 3. Java SDK
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.skills.account.dto.response.AccountDetailResponse;
import com.korur.oba.apps.skills.account.dto.response.AccountListResponse;
import com.korur.oba.apps.skills.account.dto.response.embedded.AccountUserEmbeddedResponse;
import com.korur.oba.apps.skills.account.entity.Account;
import com.korur.oba.apps.skills.account.entity.AccountUser;
import com.korur.oba.apps.skills.account.enums.AccountProvider;
import com.korur.oba.apps.skills.account.enums.AccountUserSource;
import com.korur.oba.apps.skills.machine.dto.response.MachineAccountSummaryResponse;
import com.korur.oba.apps.skills.machine.dto.response.embedded.MachineUsageResponse;
import com.korur.oba.apps.skills.machine.enums.MachineUsageState;
import com.korur.oba.apps.skills.machine.service.MachineQueryService;
import com.korur.oba.apps.skills.machine.service.MachineUsageQueryService;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.identity.entity.embedded.UserProfile;
import com.korur.oba.shrine.identity.enums.UserKind;

/**
 * Every field of an account response is copied from the account, the people and agents linked to it, and the
 * machine counts and usage the mapper reads once per list. An account no machine uses counts zero machines.
 */
@ExtendWith(MockitoExtension.class)
class AccountMapperUnitTest {

    private static final Instant NOW = Instant.parse("2026-12-01T10:00:00Z");
    private static final Instant CREATED_AT = Instant.parse("2026-12-01T08:00:00Z");
    private static final Instant UPDATED_AT = Instant.parse("2026-12-01T09:30:00Z");
    private static final Instant LAST_SEEN_AT = Instant.parse("2026-12-01T09:00:00Z");

    @Mock
    private MachineQueryService machineQueryService;
    @Mock
    private MachineUsageQueryService machineUsageQueryService;

    private AccountMapper accountMapper;

    @BeforeEach
    void setUp() {
        accountMapper = new AccountMapper(machineQueryService, machineUsageQueryService,
                Clock.fixed(NOW, ZoneOffset.UTC));
    }

    @Nested
    @DisplayName("Showing the accounts of an organization in the account list")
    class ToListResponses {

        @Test
        @DisplayName("Every field comes from the account, its users, its machine counts or its usage")
        void accountWithEveryField_carriesEveryField() {
            // Arrange: an account with one user, three machines of which two are active, and a usage.
            Account account = anAccount(UUID.randomUUID(), "ada@example.com");
            AccountUser link = aLink(aPerson(), account);
            MachineUsageResponse usage = MachineUsageResponse.builder().state(MachineUsageState.NO_SNAPSHOT).build();
            when(machineQueryService.getAccountSummaries(account.getOrganizationId(), List.of(account.getId())))
                    .thenReturn(Map.of(account.getId(), new MachineAccountSummaryResponse(account.getId(), 3L, 2L)));
            when(machineUsageQueryService.usageForAccounts(account.getOrganizationId(), List.of(account.getId()), NOW))
                    .thenReturn(Map.of(account.getId(), usage));

            // Act: the account list shows the account.
            List<AccountListResponse> rows = accountMapper.toListResponses(List.of(account),
                    Map.of(account.getId(), List.of(link)));

            // Assert: the account.
            AccountListResponse row = rows.getFirst();
            assertEquals(account.getId(), row.id());
            assertEquals(AccountProvider.CLAUDE, row.provider());
            assertEquals("ada@example.com", row.accountEmail());
            assertEquals("org-uuid-1", row.accountOrganizationUuid());
            assertEquals("Korur", row.accountOrganizationName());
            assertEquals("stripe_subscription", row.billingType());
            assertEquals("claude_team", row.organizationType());
            assertEquals("team", row.seatTier());
            assertEquals(LAST_SEEN_AT, row.lastSeenAt());
            // Assert: its users, its machine counts and its usage.
            assertEquals(List.of(anEmbeddedUser(link)), row.users());
            assertEquals(3L, row.machines());
            assertEquals(2L, row.activeMachines());
            assertSame(usage, row.usage());
        }

        @Test
        @DisplayName("A list of three accounts reads the machine counts once and the usage once, in the list's order")
        void threeAccounts_readCountsAndUsageOnce() {
            // Arrange: three accounts of one organization; only the first has users, machines and usage.
            UUID organizationId = UUID.randomUUID();
            Account first = anAccount(organizationId, "ada@example.com");
            Account second = anAccount(organizationId, "bo@example.com");
            Account third = anAccount(organizationId, "cy@example.com");
            AccountUser link = aLink(aPerson(), first);
            MachineUsageResponse usage = MachineUsageResponse.builder().state(MachineUsageState.NO_SNAPSHOT).build();
            List<UUID> listedAccounts = List.of(first.getId(), second.getId(), third.getId());
            when(machineQueryService.getAccountSummaries(organizationId, listedAccounts))
                    .thenReturn(Map.of(first.getId(), new MachineAccountSummaryResponse(first.getId(), 4L, 1L)));
            when(machineUsageQueryService.usageForAccounts(organizationId, listedAccounts, NOW))
                    .thenReturn(Map.of(first.getId(), usage));

            // Act: the account list shows the three accounts.
            List<AccountListResponse> rows = accountMapper.toListResponses(List.of(first, second, third),
                    Map.of(first.getId(), List.of(link)));

            // Assert: one lookup per kind for the whole list.
            verify(machineQueryService, times(1)).getAccountSummaries(any(), any());
            verify(machineUsageQueryService, times(1)).usageForAccounts(any(), any(), any());
            // Assert: each value lands on its own row, in the list's order.
            assertEquals(listedAccounts, List.of(rows.get(0).id(), rows.get(1).id(), rows.get(2).id()));
            assertEquals(List.of(anEmbeddedUser(link)), rows.get(0).users());
            assertEquals(4L, rows.get(0).machines());
            assertSame(usage, rows.get(0).usage());
            // Assert: an account without users, machines or usage shows none.
            assertTrue(rows.get(1).users().isEmpty());
            assertEquals(0L, rows.get(1).machines());
            assertEquals(0L, rows.get(1).activeMachines());
            assertNull(rows.get(1).usage());
        }

        @Test
        @DisplayName("A person who uses two accounts is shown on both, and the list still reads the counts and usage once")
        void samePersonOnTwoAccounts_isShownOnBothWithOneLookupEach() {
            // Arrange: one person uses both accounts of the list; neither has machines or usage.
            UUID organizationId = UUID.randomUUID();
            User ada = aPerson();
            Account first = anAccount(organizationId, "ada@example.com");
            Account second = anAccount(organizationId, "ada-work@example.com");
            AccountUser firstLink = aLink(ada, first);
            AccountUser secondLink = aLink(ada, second);
            List<UUID> listedAccounts = List.of(first.getId(), second.getId());
            when(machineQueryService.getAccountSummaries(organizationId, listedAccounts)).thenReturn(Map.of());
            when(machineUsageQueryService.usageForAccounts(organizationId, listedAccounts, NOW)).thenReturn(Map.of());

            // Act: the account list shows both accounts.
            List<AccountListResponse> rows = accountMapper.toListResponses(List.of(first, second),
                    Map.of(first.getId(), List.of(firstLink), second.getId(), List.of(secondLink)));

            // Assert: one lookup per kind for the whole list.
            verify(machineQueryService, times(1)).getAccountSummaries(any(), any());
            verify(machineUsageQueryService, times(1)).usageForAccounts(any(), any(), any());
            // Assert: the person shows on both rows, with the same name.
            assertEquals(List.of(anEmbeddedUser(firstLink)), rows.get(0).users());
            assertEquals(List.of(anEmbeddedUser(secondLink)), rows.get(1).users());
            assertEquals(ada.getId(), rows.get(1).users().getFirst().userId());
        }

        @Test
        @DisplayName("An organization without accounts gets no rows")
        void noAccounts_giveNoRows() {
            // Act: an organization without accounts.
            List<AccountListResponse> rows = accountMapper.toListResponses(List.of(), Map.of());

            // Assert: the list is empty.
            assertTrue(rows.isEmpty());
        }
    }

    @Nested
    @DisplayName("Showing an account on its page")
    class ToDetailResponse {

        @Test
        @DisplayName("Every field comes from the account, its users, its machine counts or its usage")
        void accountWithEveryField_carriesEveryField() {
            // Arrange: an account with two users, five machines of which one is active, and a usage.
            Account account = anAccount(UUID.randomUUID(), "ada@example.com");
            AccountUser first = aLink(aPerson(), account);
            AccountUser second = aLink(aPerson(), account);
            MachineUsageResponse usage = MachineUsageResponse.builder().state(MachineUsageState.NO_SNAPSHOT).build();
            when(machineQueryService.getAccountSummaries(account.getOrganizationId(), List.of(account.getId())))
                    .thenReturn(Map.of(account.getId(), new MachineAccountSummaryResponse(account.getId(), 5L, 1L)));
            when(machineUsageQueryService.usageForAccounts(account.getOrganizationId(), List.of(account.getId()), NOW))
                    .thenReturn(Map.of(account.getId(), usage));

            // Act: the account page shows the account.
            AccountDetailResponse response = accountMapper.toDetailResponse(account, List.of(first, second));

            // Assert: the account.
            assertEquals(account.getId(), response.id());
            assertEquals(AccountProvider.CLAUDE, response.provider());
            assertEquals("ada@example.com", response.accountEmail());
            assertEquals("org-uuid-1", response.accountOrganizationUuid());
            assertEquals("Korur", response.accountOrganizationName());
            assertEquals("stripe_subscription", response.billingType());
            assertEquals("claude_team", response.organizationType());
            assertEquals("team", response.seatTier());
            assertEquals(LAST_SEEN_AT, response.lastSeenAt());
            assertEquals(CREATED_AT, response.createdAt());
            assertEquals(UPDATED_AT, response.updatedAt());
            // Assert: its users in the caller's order, its machine counts and its usage.
            assertEquals(List.of(anEmbeddedUser(first), anEmbeddedUser(second)), response.users());
            assertEquals(5L, response.machines());
            assertEquals(1L, response.activeMachines());
            assertSame(usage, response.usage());
        }

        @Test
        @DisplayName("An account no machine uses counts zero machines and shows no usage")
        void accountWithoutMachines_countsZero() {
            // Arrange: the machine domain knows no machine and no usage of the account.
            Account account = anAccount(UUID.randomUUID(), "ada@example.com");
            when(machineQueryService.getAccountSummaries(account.getOrganizationId(), List.of(account.getId())))
                    .thenReturn(Map.of());
            when(machineUsageQueryService.usageForAccounts(account.getOrganizationId(), List.of(account.getId()), NOW))
                    .thenReturn(Map.of());

            // Act: the account page shows the account, which nobody uses.
            AccountDetailResponse response = accountMapper.toDetailResponse(account, List.of());

            // Assert: zero machines, no usage and no users.
            assertEquals(0L, response.machines());
            assertEquals(0L, response.activeMachines());
            assertNull(response.usage());
            assertTrue(response.users().isEmpty());
        }
    }

    @Nested
    @DisplayName("Showing a user of an account")
    class ToUserEmbeddedResponse {

        @Test
        @DisplayName("The user, the name shown, the kind, the source and the last time seen are copied")
        void linkedPerson_carriesEveryField() {
            // Arrange: a person with a profile name linked to an account by the recorder.
            AccountUser link = aLink(aPerson(), anAccount(UUID.randomUUID(), "ada@example.com"));

            // Act: the account shows its user.
            AccountUserEmbeddedResponse response = accountMapper.toUserEmbeddedResponse(link);

            // Assert: every field of the link and the person is copied.
            assertEquals(link.getUser().getId(), response.userId());
            assertEquals("Ada Lovelace", response.displayName());
            assertEquals(UserKind.HUMAN, response.userKind());
            assertEquals(AccountUserSource.RECORDER, response.source());
            assertEquals(LAST_SEEN_AT, response.lastSeenAt());
        }

        @Test
        @DisplayName("A user without a profile name is shown by email")
        void userWithoutProfileName_isShownByEmail() {
            // Arrange: a user who has not filled in a profile name.
            User person = User.builder().email("bo@example.com").build();
            person.setId(UUID.randomUUID());

            // Act: the account shows the user.
            AccountUserEmbeddedResponse response = accountMapper.toUserEmbeddedResponse(
                    aLink(person, anAccount(UUID.randomUUID(), "ada@example.com")));

            // Assert: the user is named by email.
            assertEquals("bo@example.com", response.displayName());
        }
    }

    private static User aPerson() {
        User person = User.builder()
                .email("ada@example.com")
                .kind(UserKind.HUMAN)
                .profile(UserProfile.builder().firstName("Ada").lastName("Lovelace").build())
                .build();
        person.setId(UUID.randomUUID());
        return person;
    }

    private static Account anAccount(UUID organizationId, String accountEmail) {
        Account account = Account.builder()
                .organizationId(organizationId)
                .provider(AccountProvider.CLAUDE)
                .accountEmail(accountEmail)
                .accountOrganizationUuid("org-uuid-1")
                .accountOrganizationName("Korur")
                .billingType("stripe_subscription")
                .organizationType("claude_team")
                .seatTier("team")
                .lastSeenAt(LAST_SEEN_AT)
                .build();
        account.setId(UUID.randomUUID());
        ReflectionTestUtils.setField(account, "createdAt", CREATED_AT);
        ReflectionTestUtils.setField(account, "updatedAt", UPDATED_AT);
        return account;
    }

    private static AccountUser aLink(User user, Account account) {
        AccountUser link = AccountUser.builder()
                .organizationId(account.getOrganizationId())
                .account(account)
                .user(user)
                .source(AccountUserSource.RECORDER)
                .lastSeenAt(LAST_SEEN_AT)
                .build();
        link.setId(UUID.randomUUID());
        return link;
    }

    /** The user of an account as every account response shows the person of {@link #aPerson()}. */
    private static AccountUserEmbeddedResponse anEmbeddedUser(AccountUser link) {
        return AccountUserEmbeddedResponse.builder()
                .userId(link.getUser().getId())
                .displayName("Ada Lovelace")
                .userKind(UserKind.HUMAN)
                .source(AccountUserSource.RECORDER)
                .lastSeenAt(LAST_SEEN_AT)
                .build();
    }
}
