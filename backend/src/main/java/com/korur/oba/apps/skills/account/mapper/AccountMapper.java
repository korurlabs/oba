package com.korur.oba.apps.skills.account.mapper;

// 1. Framework-level
import org.springframework.stereotype.Component;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.skills.account.dto.response.AccountDetailResponse;
import com.korur.oba.apps.skills.account.dto.response.AccountListResponse;
import com.korur.oba.apps.skills.account.dto.response.embedded.AccountUserEmbeddedResponse;
import com.korur.oba.apps.skills.account.entity.Account;
import com.korur.oba.apps.skills.account.entity.AccountUser;
import com.korur.oba.apps.skills.identity.helper.UserDisplayNameHelper;
import com.korur.oba.apps.skills.machine.dto.response.MachineAccountSummaryResponse;
import com.korur.oba.apps.skills.machine.dto.response.embedded.MachineUsageResponse;
import com.korur.oba.apps.skills.machine.service.MachineQueryService;
import com.korur.oba.apps.skills.machine.service.MachineUsageQueryService;

/**
 * Purpose:
 * Maps accounts to the rows of the account list and to the account page, field by field, each with the people and
 * agents who use it, how many machines sign in with it and the usage of its subscription.
 *
 * Bigger picture:
 * Called inside the read-only transactions of
 * {@link com.korur.oba.apps.skills.account.service.impl.AccountQueryServiceImpl}. The machine counts and the usage
 * belong to the machine domain, so this mapper reads them itself through {@link MachineQueryService} and
 * {@link MachineUsageQueryService}, once for a whole list. The user links come from the caller, for the reason given
 * on {@link #toListResponses}. An account no machine uses has no summary and counts zero machines.
 *
 * @docType STANDARD
 * @author Kadir Kara
 * @since 2026-12-20
 * @updated 2026-12-20
 */
@Component
@RequiredArgsConstructor
public class AccountMapper {

    private final MachineQueryService machineQueryService;
    private final MachineUsageQueryService machineUsageQueryService;
    // A usage window resets at a fixed time, so the usage is read as of the moment of the request.
    private final Clock clock;

    /**
     * Purpose:
     * Maps the accounts of one organization to the rows of the account list, in the given order, each with its users,
     * its machine counts and the usage of its subscription.
     *
     * Bigger picture:
     * Called inside the read-only transaction of
     * {@link com.korur.oba.apps.skills.account.service.impl.AccountQueryServiceImpl#getAccounts}. The machine counts
     * and the usage of the whole list are read in one lookup each, however many accounts it holds. The user links
     * come from the caller because they are rows of the account domain's own table, which the caller reads through
     * its repository and orders by the name every response shows; a mapper reads no repository, and the account query
     * service that could read them calls this mapper.
     *
     * @docType STANDARD
     * @author Kadir Kara
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param accounts           the accounts of one organization, in the order to keep
     * @param usersOnEachAccount the users linked to each account, by account id, in the order to show; an account
     *                           without users has no entry
     * @return one row per account, in the same order
     */
    public List<AccountListResponse> toListResponses(List<Account> accounts,
            Map<UUID, List<AccountUser>> usersOnEachAccount) {
        // The organization of the list; every account of one list belongs to it
        UUID organizationId = selectOrganizationId(accounts);

        // The accounts of the list, asked about together in each lookup
        List<UUID> listedAccounts = selectListedAccounts(accounts);

        // How many machines sign in with each account and how many of them are active, in one query for the list
        Map<UUID, MachineAccountSummaryResponse> machinesOnEachAccount = machineQueryService.getAccountSummaries(
                organizationId, listedAccounts);

        // The usage of each account's subscription as its newest snapshot reports it now, for the whole list at once
        Map<UUID, MachineUsageResponse> usageOnEachAccount = machineUsageQueryService.usageForAccounts(organizationId,
                listedAccounts, Instant.now(clock));

        // The people and agents who use each account, each with the name every response shows
        Map<UUID, List<AccountUserEmbeddedResponse>> usersShownOnEachAccount = buildUsersShownOnEachAccount(accounts,
                usersOnEachAccount);

        // One row per account, in the list's order
        return buildListRows(accounts, usersShownOnEachAccount, machinesOnEachAccount, usageOnEachAccount);
    }

    /**
     * Purpose:
     * Maps one account to its page, with its users, its machine counts and the usage of its subscription.
     *
     * Bigger picture:
     * Called inside the read-only transaction of
     * {@link com.korur.oba.apps.skills.account.service.impl.AccountQueryServiceImpl#getAccount}. The machine counts and
     * the usage are read here, as {@link #toListResponses} reads them; the user links come from the caller for the
     * reason given there.
     *
     * @docType STANDARD
     * @author Kadir Kara
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param account the account
     * @param users   the users linked to it, in the order to show
     * @return the detail
     */
    public AccountDetailResponse toDetailResponse(Account account, List<AccountUser> users) {
        // How many machines sign in with the account and how many of them are active; none when no machine does
        MachineAccountSummaryResponse machineSummary = machineQueryService.getAccountSummaries(
                account.getOrganizationId(), List.of(account.getId())).get(account.getId());

        // The usage of the account's subscription as its newest snapshot reports it now
        MachineUsageResponse usage = machineUsageQueryService.usageForAccounts(account.getOrganizationId(),
                List.of(account.getId()), Instant.now(clock)).get(account.getId());

        // The people and agents who use the account, each with the name every response shows
        List<AccountUserEmbeddedResponse> usersShown = buildUsersShown(users);

        // An account no machine uses has no summary and counts zero machines
        long machines = countMachines(machineSummary);
        long activeMachines = countActiveMachines(machineSummary);

        return AccountDetailResponse.builder()
                .id(account.getId())
                .provider(account.getProvider())
                .accountEmail(account.getAccountEmail())
                .accountOrganizationUuid(account.getAccountOrganizationUuid())
                .accountOrganizationName(account.getAccountOrganizationName())
                .billingType(account.getBillingType())
                .organizationType(account.getOrganizationType())
                .seatTier(account.getSeatTier())
                .lastSeenAt(account.getLastSeenAt())
                .users(usersShown)
                .machines(machines)
                .activeMachines(activeMachines)
                .usage(usage)
                .createdAt(account.getCreatedAt())
                .updatedAt(account.getUpdatedAt())
                .build();
    }

    /**
     * Purpose:
     * Maps one user's link to an account, with the user's name and whether the user is a person or an agent.
     *
     * Bigger picture:
     * Both account responses, the row of the account list and the account page, show the users of an account this
     * way, so a user looks the same on both.
     *
     * @docType STANDARD
     * @author Kadir Kara
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param link the link between the account and the user
     * @return the user of the account
     */
    public AccountUserEmbeddedResponse toUserEmbeddedResponse(AccountUser link) {
        // The name shown for the user: the profile name, or the email while the profile has none
        String displayName = UserDisplayNameHelper.displayNameOf(link.getUser());

        return AccountUserEmbeddedResponse.builder()
                .userId(link.getUser().getId())
                .displayName(displayName)
                .userKind(link.getUser().getKind())
                .source(link.getSource())
                .lastSeenAt(link.getLastSeenAt())
                .build();
    }

    private UUID selectOrganizationId(List<Account> accounts) {
        // An empty list names no organization; its lookups then have no ids and ask nothing
        if (accounts.isEmpty()) {
            return null;
        }
        return accounts.getFirst().getOrganizationId();
    }

    private List<UUID> selectListedAccounts(List<Account> accounts) {
        List<UUID> listedAccounts = new ArrayList<>();
        // Every account of the list is asked about, in the list's order
        for (Account account : accounts) {
            listedAccounts.add(account.getId());
        }
        return listedAccounts;
    }

    private Map<UUID, List<AccountUserEmbeddedResponse>> buildUsersShownOnEachAccount(List<Account> accounts,
            Map<UUID, List<AccountUser>> usersOnEachAccount) {
        Map<UUID, List<AccountUserEmbeddedResponse>> usersShownOnEachAccount = new HashMap<>();
        // Every account gets its list of users, an empty one when nobody uses it
        for (Account account : accounts) {
            List<AccountUserEmbeddedResponse> usersShown = new ArrayList<>();
            List<AccountUser> users = usersOnEachAccount.get(account.getId());
            // An account without users has no entry in the caller's map and shows none
            if (users != null) {
                // One entry per linked user, in the order the caller read them
                for (AccountUser link : users) {
                    usersShown.add(toUserEmbeddedResponse(link));
                }
            }
            usersShownOnEachAccount.put(account.getId(), usersShown);
        }
        return usersShownOnEachAccount;
    }

    private List<AccountListResponse> buildListRows(List<Account> accounts,
            Map<UUID, List<AccountUserEmbeddedResponse>> usersShownOnEachAccount,
            Map<UUID, MachineAccountSummaryResponse> machinesOnEachAccount,
            Map<UUID, MachineUsageResponse> usageOnEachAccount) {
        List<AccountListResponse> rows = new ArrayList<>();
        // One row per account, with the users, counts and usage read for the list
        for (Account account : accounts) {
            MachineAccountSummaryResponse machineSummary = machinesOnEachAccount.get(account.getId());
            long machines = 0L;
            long activeMachines = 0L;
            // An account no machine uses has no summary and counts zero machines
            if (machineSummary != null) {
                machines = machineSummary.machines();
                activeMachines = machineSummary.activeMachines();
            }
            rows.add(AccountListResponse.builder()
                    .id(account.getId())
                    .provider(account.getProvider())
                    .accountEmail(account.getAccountEmail())
                    .accountOrganizationUuid(account.getAccountOrganizationUuid())
                    .accountOrganizationName(account.getAccountOrganizationName())
                    .billingType(account.getBillingType())
                    .organizationType(account.getOrganizationType())
                    .seatTier(account.getSeatTier())
                    .lastSeenAt(account.getLastSeenAt())
                    .users(usersShownOnEachAccount.get(account.getId()))
                    .machines(machines)
                    .activeMachines(activeMachines)
                    .usage(usageOnEachAccount.get(account.getId()))
                    .build());
        }
        return rows;
    }

    private List<AccountUserEmbeddedResponse> buildUsersShown(List<AccountUser> users) {
        List<AccountUserEmbeddedResponse> usersShown = new ArrayList<>();
        // One entry per linked user, in the order the caller read them
        for (AccountUser link : users) {
            usersShown.add(toUserEmbeddedResponse(link));
        }
        return usersShown;
    }

    private long countMachines(MachineAccountSummaryResponse machineSummary) {
        // An account no machine uses has no summary
        if (machineSummary == null) {
            return 0L;
        }
        return machineSummary.machines();
    }

    private long countActiveMachines(MachineAccountSummaryResponse machineSummary) {
        // An account no machine uses has no summary
        if (machineSummary == null) {
            return 0L;
        }
        return machineSummary.activeMachines();
    }
}
