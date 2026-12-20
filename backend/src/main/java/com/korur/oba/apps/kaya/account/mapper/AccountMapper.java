package com.korur.oba.apps.kaya.account.mapper;

// 1. Framework-level
import org.springframework.stereotype.Component;

// 2. Third-party

// 3. Java SDK
import java.util.ArrayList;
import java.util.List;

// 4. Internal
import com.korur.oba.apps.kaya.account.dto.response.AccountDetailResponse;
import com.korur.oba.apps.kaya.account.dto.response.AccountListResponse;
import com.korur.oba.apps.kaya.account.dto.response.embedded.AccountUserEmbeddedResponse;
import com.korur.oba.apps.kaya.account.entity.Account;
import com.korur.oba.apps.kaya.account.entity.AccountUser;
import com.korur.oba.apps.kaya.identity.helper.UserDisplayNameHelper;
import com.korur.oba.apps.kaya.machine.dto.response.MachineAccountSummaryResponse;
import com.korur.oba.apps.kaya.machine.dto.response.embedded.MachineUsageResponse;

/**
 * Maps accounts to responses, field by field. The user links, the machine summary and the usage are passed
 * in by the caller, which loads them for a whole list at once. An account without machines has no summary
 * and counts zero machines.
 *
 * @docType STANDARD
 * @author Kadir Kara
 * @since 2026-12-20
 * @updated 2026-12-20
 */
@Component
public class AccountMapper {

    /**
     * Maps an account to its row in the account list.
     *
     * @docType STANDARD
     * @author Kadir Kara
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param account        the account
     * @param users          the users linked to it, in the order to show
     * @param machineSummary the machine counts of the account; null when no machine uses it
     * @param usage          the usage of its subscription
     * @return the row
     */
    public AccountListResponse toListResponse(Account account, List<AccountUser> users,
            MachineAccountSummaryResponse machineSummary, MachineUsageResponse usage) {
        // The people and agents who use the account, each with the name every response shows
        List<AccountUserEmbeddedResponse> userResponses = buildUserResponses(users);

        // An account no machine uses has no summary and counts zero machines
        long machines = countMachines(machineSummary);
        long activeMachines = countActiveMachines(machineSummary);

        return AccountListResponse.builder()
                .id(account.getId())
                .provider(account.getProvider())
                .accountEmail(account.getAccountEmail())
                .accountOrganizationUuid(account.getAccountOrganizationUuid())
                .accountOrganizationName(account.getAccountOrganizationName())
                .billingType(account.getBillingType())
                .organizationType(account.getOrganizationType())
                .seatTier(account.getSeatTier())
                .lastSeenAt(account.getLastSeenAt())
                .users(userResponses)
                .machines(machines)
                .activeMachines(activeMachines)
                .usage(usage)
                .build();
    }

    /**
     * Maps an account to its page.
     *
     * @docType STANDARD
     * @author Kadir Kara
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param account        the account
     * @param users          the users linked to it, in the order to show
     * @param machineSummary the machine counts of the account; null when no machine uses it
     * @param usage          the usage of its subscription
     * @return the detail
     */
    public AccountDetailResponse toDetailResponse(Account account, List<AccountUser> users,
            MachineAccountSummaryResponse machineSummary, MachineUsageResponse usage) {
        // The people and agents who use the account, each with the name every response shows
        List<AccountUserEmbeddedResponse> userResponses = buildUserResponses(users);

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
                .users(userResponses)
                .machines(machines)
                .activeMachines(activeMachines)
                .usage(usage)
                .createdAt(account.getCreatedAt())
                .updatedAt(account.getUpdatedAt())
                .build();
    }

    /**
     * Maps one user's link to an account, with the user's name and whether the user is a person or an agent.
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

    private List<AccountUserEmbeddedResponse> buildUserResponses(List<AccountUser> users) {
        List<AccountUserEmbeddedResponse> userResponses = new ArrayList<>();
        // One entry per linked user, in the order the caller read them
        for (AccountUser link : users) {
            userResponses.add(toUserEmbeddedResponse(link));
        }
        return userResponses;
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
