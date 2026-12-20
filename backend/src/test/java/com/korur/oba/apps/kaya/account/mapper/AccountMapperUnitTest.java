package com.korur.oba.apps.kaya.account.mapper;

// 1. Framework-level
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

// 3. Java SDK
import java.time.Instant;
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kaya.account.dto.response.AccountDetailResponse;
import com.korur.oba.apps.kaya.account.dto.response.AccountListResponse;
import com.korur.oba.apps.kaya.account.dto.response.embedded.AccountUserEmbeddedResponse;
import com.korur.oba.apps.kaya.account.entity.Account;
import com.korur.oba.apps.kaya.account.entity.AccountUser;
import com.korur.oba.apps.kaya.account.enums.AccountProvider;
import com.korur.oba.apps.kaya.account.enums.AccountUserSource;
import com.korur.oba.apps.kaya.machine.dto.response.MachineAccountSummaryResponse;
import com.korur.oba.apps.kaya.machine.dto.response.embedded.MachineUsageResponse;
import com.korur.oba.apps.kaya.machine.enums.MachineUsageState;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.identity.entity.embedded.UserProfile;
import com.korur.oba.shrine.identity.enums.UserKind;

/**
 * Every field of an account response is copied from the account, the people and agents linked to it, and
 * the machine counts and usage the caller read for it. An account no machine uses counts zero machines.
 */
class AccountMapperUnitTest {

    private static final Instant CREATED_AT = Instant.parse("2026-12-01T08:00:00Z");
    private static final Instant UPDATED_AT = Instant.parse("2026-12-01T09:30:00Z");
    private static final Instant LAST_SEEN_AT = Instant.parse("2026-12-01T09:00:00Z");

    private final AccountMapper accountMapper = new AccountMapper();

    @Nested
    @DisplayName("Showing an account in the account list")
    class ToListResponse {

        @Test
        @DisplayName("Every field comes from the account, its users, its machine counts or its usage")
        void accountWithEveryField_carriesEveryField() {
            // Arrange
            Account account = anAccount();
            AccountUser link = aLink(aPerson(), account);
            MachineAccountSummaryResponse summary = new MachineAccountSummaryResponse(account.getId(), 3L, 2L);
            MachineUsageResponse usage = MachineUsageResponse.builder().state(MachineUsageState.NO_SNAPSHOT).build();

            // Act
            AccountListResponse response = accountMapper.toListResponse(account, List.of(link), summary, usage);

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
            // Assert: its users, its machine counts and its usage.
            assertEquals(1, response.users().size());
            assertEquals(link.getUser().getId(), response.users().getFirst().userId());
            assertEquals(3L, response.machines());
            assertEquals(2L, response.activeMachines());
            assertSame(usage, response.usage());
        }

        @Test
        @DisplayName("An account no machine uses counts zero machines and lists no users without links")
        void accountWithoutMachines_countsZero() {
            // Act
            AccountListResponse response = accountMapper.toListResponse(anAccount(), List.of(), null, null);

            // Assert
            assertEquals(0L, response.machines());
            assertEquals(0L, response.activeMachines());
            assertTrue(response.users().isEmpty());
            assertNull(response.usage());
        }
    }

    @Nested
    @DisplayName("Showing an account on its page")
    class ToDetailResponse {

        @Test
        @DisplayName("Every field comes from the account, its users, its machine counts or its usage")
        void accountWithEveryField_carriesEveryField() {
            // Arrange
            Account account = anAccount();
            AccountUser first = aLink(aPerson(), account);
            AccountUser second = aLink(aPerson(), account);
            MachineAccountSummaryResponse summary = new MachineAccountSummaryResponse(account.getId(), 5L, 1L);
            MachineUsageResponse usage = MachineUsageResponse.builder().state(MachineUsageState.NO_SNAPSHOT).build();

            // Act
            AccountDetailResponse response = accountMapper.toDetailResponse(account, List.of(first, second),
                    summary, usage);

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
            assertEquals(List.of(first.getUser().getId(), second.getUser().getId()),
                    List.of(response.users().get(0).userId(), response.users().get(1).userId()));
            assertEquals(5L, response.machines());
            assertEquals(1L, response.activeMachines());
            assertSame(usage, response.usage());
        }

        @Test
        @DisplayName("An account no machine uses counts zero machines")
        void accountWithoutMachines_countsZero() {
            // Act
            AccountDetailResponse response = accountMapper.toDetailResponse(anAccount(), List.of(), null, null);

            // Assert
            assertEquals(0L, response.machines());
            assertEquals(0L, response.activeMachines());
        }
    }

    @Nested
    @DisplayName("Showing a user of an account")
    class ToUserEmbeddedResponse {

        @Test
        @DisplayName("The user, the name shown, the kind, the source and the last time seen are copied")
        void linkedPerson_carriesEveryField() {
            // Arrange
            AccountUser link = aLink(aPerson(), anAccount());

            // Act
            AccountUserEmbeddedResponse response = accountMapper.toUserEmbeddedResponse(link);

            // Assert
            assertEquals(link.getUser().getId(), response.userId());
            assertEquals("Ada Lovelace", response.displayName());
            assertEquals(UserKind.HUMAN, response.userKind());
            assertEquals(AccountUserSource.RECORDER, response.source());
            assertEquals(LAST_SEEN_AT, response.lastSeenAt());
        }

        @Test
        @DisplayName("A user without a profile name is shown by email")
        void userWithoutProfileName_isShownByEmail() {
            // Arrange
            User person = User.builder().email("bo@example.com").build();
            person.setId(UUID.randomUUID());

            // Act
            AccountUserEmbeddedResponse response = accountMapper.toUserEmbeddedResponse(aLink(person, anAccount()));

            // Assert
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

    private static Account anAccount() {
        Account account = Account.builder()
                .organizationId(UUID.randomUUID())
                .provider(AccountProvider.CLAUDE)
                .accountEmail("ada@example.com")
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
}
