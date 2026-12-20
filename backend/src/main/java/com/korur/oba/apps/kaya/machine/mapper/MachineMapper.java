package com.korur.oba.apps.kaya.machine.mapper;

// 1. Framework-level
import org.springframework.stereotype.Component;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kaya.account.entity.Account;
import com.korur.oba.apps.kaya.identity.helper.UserDisplayNameHelper;
import com.korur.oba.apps.kaya.identity.service.KayaUserQueryService;
import com.korur.oba.apps.kaya.machine.dto.MachinePrincipal;
import com.korur.oba.apps.kaya.machine.dto.projection.MachineAccountSummaryProjection;
import com.korur.oba.apps.kaya.machine.dto.projection.MachineUserSummaryProjection;
import com.korur.oba.apps.kaya.machine.dto.response.MachineAccountSummaryResponse;
import com.korur.oba.apps.kaya.machine.dto.response.MachineCreatedResponse;
import com.korur.oba.apps.kaya.machine.dto.response.MachineResponse;
import com.korur.oba.apps.kaya.machine.dto.response.MachineTokenCreatedResponse;
import com.korur.oba.apps.kaya.machine.dto.response.MachineUserSummaryResponse;
import com.korur.oba.apps.kaya.machine.dto.response.embedded.MachineAccountEmbeddedResponse;
import com.korur.oba.apps.kaya.machine.dto.response.embedded.MachineTokenEmbeddedResponse;
import com.korur.oba.apps.kaya.machine.dto.response.embedded.MachineUsageResponse;
import com.korur.oba.apps.kaya.machine.dto.response.embedded.MachineUsageSharedResponse;
import com.korur.oba.apps.kaya.machine.dto.response.embedded.MachineUsageWindowResponse;
import com.korur.oba.apps.kaya.machine.entity.Machine;
import com.korur.oba.apps.kaya.machine.entity.MachineUsageSnapshot;
import com.korur.oba.apps.kaya.machine.enums.MachineUsageState;
import com.korur.oba.dojo.security.token.entity.ApiToken;
import com.korur.oba.dojo.security.token.enums.ApiTokenKind;
import com.korur.oba.dojo.security.token.service.ApiTokenQueryService;
import com.korur.oba.shrine.organization.enums.OrganizationMemberStatus;

/**
 * Purpose:
 * Maps machines, their usage, their tokens and the principal of a machine token to responses, field by field.
 *
 * Bigger picture:
 * A machine response shows the machine's live token and whether its user is still a member of the organization, which
 * this mapper reads through {@link ApiTokenQueryService} and {@link KayaUserQueryService}, once for a whole list. The
 * usage and the session count come from the caller, for the reasons given on {@link #toResponses}; the caller leaves
 * the count null where the reader may not see it.
 *
 * @docType STANDARD
 * @author Kadir Kara
 * @since 2026-12-20
 * @updated 2026-12-20
 */
@Component
@RequiredArgsConstructor
public class MachineMapper {

    // Reads the live token of each machine, which the platform's token module keeps.
    private final ApiTokenQueryService apiTokenQueryService;
    private final KayaUserQueryService kayaUserQueryService;

    /**
     * Purpose:
     * Maps the machines of one organization to the rows of the machine list, in the given order, each with
     * its live token, the usage of its subscription, its session count and whether its user is still a
     * member here.
     *
     * Bigger picture:
     * Called inside the read-only transaction of
     * {@link com.korur.oba.apps.kaya.machine.service.impl.MachineQueryServiceImpl#getMachines}. The live
     * tokens and the membership statuses of the whole list are read in one lookup each, however many
     * machines it holds. The usage comes from the caller because
     * {@link com.korur.oba.apps.kaya.machine.service.MachineUsageQueryService} builds it with this mapper, so
     * reading it from here would make a bean cycle. The session counts come from the caller because a count
     * shows only where the reader may read the sessions of the machine's user, which the caller decides with
     * the session reader rule.
     *
     * @docType STANDARD
     * @author Kadir Kara
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param machines       the machines of one organization, in the order to keep
     * @param usageByMachine the usage of each machine's subscription, by machine id
     * @param sessionCounts  the session count of each machine whose count the reader may see, by machine id;
     *                       a machine whose count is hidden has no entry
     * @return one response per machine, in the same order
     */
    public List<MachineResponse> toResponses(List<Machine> machines, Map<UUID, MachineUsageResponse> usageByMachine,
            Map<UUID, Long> sessionCounts) {
        // The organization of the list; every machine of one list belongs to it
        UUID organizationId = selectOrganizationId(machines);

        // The live token of each machine without its secret, read in one query for the list; a revoked or expired
        // token is not live
        Map<UUID, MachineTokenEmbeddedResponse> liveTokens = buildLiveTokens(machines);

        // The subscription each machine signs in with; a machine that reported none has no entry
        Map<UUID, MachineAccountEmbeddedResponse> accounts = buildAccounts(machines);

        // Whether each machine's user is still a member here, read in one query for the list
        Map<UUID, OrganizationMemberStatus> memberStatuses = kayaUserQueryService.getMemberStatuses(organizationId,
                selectMachineUsers(machines));

        // One response per machine, in the list's order
        return buildResponses(machines, liveTokens, accounts, usageByMachine, sessionCounts, memberStatuses);
    }

    /**
     * Purpose:
     * Maps one machine to its page, or to the response of its registration, with its live token, the usage of
     * its subscription, its session count and whether its user is still a member here.
     *
     * Bigger picture:
     * Called inside the transaction of
     * {@link com.korur.oba.apps.kaya.machine.service.impl.MachineQueryServiceImpl#getMachine} and of the
     * registration in {@link com.korur.oba.apps.kaya.machine.service.impl.MachineServiceImpl}. The token and
     * the membership status are read here, as {@link #toResponses} reads them; the usage and the session count
     * come from the caller for the reasons given there.
     *
     * @docType STANDARD
     * @author Kadir Kara
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param machine      the machine
     * @param usage        the usage of its subscription
     * @param sessionCount its session count; null where the reader may not see it
     * @return the machine response
     */
    public MachineResponse toResponse(Machine machine, MachineUsageResponse usage, Long sessionCount) {
        // The machine, asked about alone in each lookup
        List<Machine> machines = List.of(machine);

        // The token the machine authenticates with, without its secret; none once it was revoked or expired
        Map<UUID, MachineTokenEmbeddedResponse> liveTokens = buildLiveTokens(machines);

        // The subscription the machine signs in with; none before it reported one
        Map<UUID, MachineAccountEmbeddedResponse> accounts = buildAccounts(machines);

        // Whether the machine's user is still a member of the machine's organization; none once the user left
        Map<UUID, OrganizationMemberStatus> memberStatuses = kayaUserQueryService.getMemberStatuses(
                machine.getOrganizationId(), List.of(machine.getUser().getId()));

        // The name shown for the machine's user: the profile name, or the email while the profile has none
        String userDisplayName = UserDisplayNameHelper.displayNameOf(machine.getUser());

        return MachineResponse.builder()
                .id(machine.getId())
                .userId(machine.getUser().getId())
                .userDisplayName(userDisplayName)
                .userKind(machine.getUser().getKind())
                .memberStatus(memberStatuses.get(machine.getUser().getId()))
                .machineName(machine.getMachineName())
                .claudeCodeVersion(machine.getClaudeCodeVersion())
                .account(accounts.get(machine.getId()))
                .status(machine.getStatus())
                .lastSeenAt(machine.getLastSeenAt())
                .token(liveTokens.get(machine.getId()))
                .usage(usage)
                .sessionCount(sessionCount)
                .createdAt(machine.getCreatedAt())
                .updatedAt(machine.getUpdatedAt())
                .build();
    }

    /**
     * Maps one usage window of a subscription, the five-hour or the seven-day one.
     *
     * @param usedPercentage how much of the window is used; null once the window was reset
     * @param resetsAt       when the window resets
     * @param reset          whether the reset time has passed
     * @return the window
     */
    public MachineUsageWindowResponse toUsageWindowResponse(BigDecimal usedPercentage, Instant resetsAt,
            boolean reset) {
        return MachineUsageWindowResponse.builder()
                .usedPercentage(usedPercentage)
                .resetsAt(resetsAt)
                .reset(reset)
                .build();
    }

    /**
     * Maps another machine that shares the subscription.
     *
     * @param machine the other machine
     * @return the shared machine
     */
    public MachineUsageSharedResponse toUsageSharedResponse(Machine machine) {
        return MachineUsageSharedResponse.builder()
                .machineId(machine.getId())
                .machineName(machine.getMachineName())
                .build();
    }

    /**
     * Maps the usage of a machine's subscription as the newest snapshot reported it.
     *
     * @param state      whether the usage is known, and why not
     * @param snapshot   the newest snapshot; null while no machine reported one
     * @param sharedWith the other machines on the same subscription
     * @param fiveHour   the five-hour window; null while unknown
     * @param sevenDay   the seven-day window; null while unknown
     * @return the usage
     */
    public MachineUsageResponse toUsageResponse(MachineUsageState state, MachineUsageSnapshot snapshot,
            List<MachineUsageSharedResponse> sharedWith, MachineUsageWindowResponse fiveHour,
            MachineUsageWindowResponse sevenDay) {
        // When and by which machine the usage was reported; nothing while no machine reported it
        Instant capturedAt = findCapturedAt(snapshot);
        UUID reportedByMachineId = findReportingMachineId(snapshot);
        String reportedByMachineName = findReportingMachineName(snapshot);

        return MachineUsageResponse.builder()
                .state(state)
                .capturedAt(capturedAt)
                .reportedByMachineId(reportedByMachineId)
                .reportedByMachineName(reportedByMachineName)
                .sharedWith(sharedWith)
                .fiveHour(fiveHour)
                .sevenDay(sevenDay)
                .build();
    }

    /**
     * Maps a machine and the token it authenticated with to the principal of the request.
     *
     * @param machine the machine
     * @param tokenId the token
     * @return the principal
     */
    public MachinePrincipal toPrincipal(Machine machine, UUID tokenId) {
        return MachinePrincipal.builder()
                .organizationId(machine.getOrganizationId())
                .userId(machine.getUser().getId())
                .machineId(machine.getId())
                .tokenId(tokenId)
                .machineName(machine.getMachineName())
                .build();
    }

    /**
     * Puts a new machine together with the token secret, which is shown this once.
     *
     * @param machine   the new machine
     * @param plaintext the token secret
     * @return the created machine
     */
    public MachineCreatedResponse toCreatedResponse(MachineResponse machine, String plaintext) {
        return MachineCreatedResponse.builder()
                .machine(machine)
                .token(plaintext)
                .build();
    }

    /**
     * Maps a new token of a machine with its secret, which is shown this once.
     *
     * @param token     the new token
     * @param plaintext the token secret
     * @return the created token
     */
    public MachineTokenCreatedResponse toTokenCreatedResponse(ApiToken token, String plaintext) {
        return MachineTokenCreatedResponse.builder()
                .token(plaintext)
                .tokenId(token.getId())
                .tokenPrefix(token.getTokenPrefix())
                .expiresAt(token.getExpiresAt())
                .build();
    }

    /**
     * Maps the machine counts of one user.
     *
     * @param summary the counted row
     * @return the user's summary
     */
    public MachineUserSummaryResponse toUserSummaryResponse(MachineUserSummaryProjection summary) {
        return MachineUserSummaryResponse.builder()
                .userId(summary.getUserId())
                .machines(summary.getMachines())
                .activeMachines(summary.getActiveMachines())
                .lastSeenAt(summary.getLastSeenAt())
                .build();
    }

    /**
     * Maps the machine counts of one subscription.
     *
     * @param summary the counted row
     * @return the subscription's summary
     */
    public MachineAccountSummaryResponse toAccountSummaryResponse(MachineAccountSummaryProjection summary) {
        return MachineAccountSummaryResponse.builder()
                .accountId(summary.getAccountId())
                .machines(summary.getMachines())
                .activeMachines(summary.getActiveMachines())
                .build();
    }

    private UUID selectOrganizationId(List<Machine> machines) {
        // An empty list names no organization; its lookups then have no ids and ask nothing
        if (machines.isEmpty()) {
            return null;
        }
        return machines.getFirst().getOrganizationId();
    }

    private Set<UUID> selectMachineUsers(List<Machine> machines) {
        Set<UUID> machineUsers = new HashSet<>();
        // Every machine names its user; a user with several machines is asked about once
        for (Machine machine : machines) {
            machineUsers.add(machine.getUser().getId());
        }
        return machineUsers;
    }

    private Map<UUID, MachineTokenEmbeddedResponse> buildLiveTokens(List<Machine> machines) {
        Map<UUID, MachineTokenEmbeddedResponse> liveTokens = new HashMap<>();
        // Without machines there is no token to read, so the database is not asked
        if (machines.isEmpty()) {
            return liveTokens;
        }
        List<UUID> machineIds = new ArrayList<>();
        // Every machine is asked about in the one query
        for (Machine machine : machines) {
            machineIds.add(machine.getId());
        }
        // A machine token names its machine as its subject; its secret never leaves the token module
        for (ApiToken token : apiTokenQueryService.findLive(ApiTokenKind.KAYA_MACHINE, machineIds)) {
            liveTokens.put(token.getSubjectId(), MachineTokenEmbeddedResponse.builder()
                    .id(token.getId())
                    .tokenPrefix(token.getTokenPrefix())
                    .createdAt(token.getCreatedAt())
                    .lastUsedAt(token.getLastUsedAt())
                    .expiresAt(token.getExpiresAt())
                    .build());
        }
        return liveTokens;
    }

    private Map<UUID, MachineAccountEmbeddedResponse> buildAccounts(List<Machine> machines) {
        Map<UUID, MachineAccountEmbeddedResponse> accounts = new HashMap<>();
        // Every machine that reported its subscription shows it
        for (Machine machine : machines) {
            Account account = machine.getAccount();
            // A machine that never reported a subscription has no entry
            if (account != null) {
                accounts.put(machine.getId(), MachineAccountEmbeddedResponse.builder()
                        .id(account.getId())
                        .provider(account.getProvider())
                        .accountEmail(account.getAccountEmail())
                        .accountOrganizationUuid(account.getAccountOrganizationUuid())
                        .accountOrganizationName(account.getAccountOrganizationName())
                        .billingType(account.getBillingType())
                        .organizationType(account.getOrganizationType())
                        .seatTier(account.getSeatTier())
                        .build());
            }
        }
        return accounts;
    }

    private List<MachineResponse> buildResponses(List<Machine> machines,
            Map<UUID, MachineTokenEmbeddedResponse> liveTokens, Map<UUID, MachineAccountEmbeddedResponse> accounts,
            Map<UUID, MachineUsageResponse> usageByMachine, Map<UUID, Long> sessionCounts,
            Map<UUID, OrganizationMemberStatus> memberStatuses) {
        List<MachineResponse> responses = new ArrayList<>();
        // One response per machine, with the values read for the list
        for (Machine machine : machines) {
            // The name shown for the machine's user: the profile name, or the email while the profile has none
            String userDisplayName = UserDisplayNameHelper.displayNameOf(machine.getUser());
            responses.add(MachineResponse.builder()
                    .id(machine.getId())
                    .userId(machine.getUser().getId())
                    .userDisplayName(userDisplayName)
                    .userKind(machine.getUser().getKind())
                    .memberStatus(memberStatuses.get(machine.getUser().getId()))
                    .machineName(machine.getMachineName())
                    .claudeCodeVersion(machine.getClaudeCodeVersion())
                    .account(accounts.get(machine.getId()))
                    .status(machine.getStatus())
                    .lastSeenAt(machine.getLastSeenAt())
                    .token(liveTokens.get(machine.getId()))
                    .usage(usageByMachine.get(machine.getId()))
                    .sessionCount(sessionCounts.get(machine.getId()))
                    .createdAt(machine.getCreatedAt())
                    .updatedAt(machine.getUpdatedAt())
                    .build());
        }
        return responses;
    }

    private Instant findCapturedAt(MachineUsageSnapshot snapshot) {
        if (snapshot == null) {
            return null;
        }
        return snapshot.getCapturedAt();
    }

    private UUID findReportingMachineId(MachineUsageSnapshot snapshot) {
        if (snapshot == null) {
            return null;
        }
        return snapshot.getMachine().getId();
    }

    private String findReportingMachineName(MachineUsageSnapshot snapshot) {
        if (snapshot == null) {
            return null;
        }
        return snapshot.getMachine().getMachineName();
    }
}
