package com.korur.oba.apps.skills.machine.mapper;

// 1. Framework-level
import org.springframework.stereotype.Component;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.skills.account.entity.Account;
import com.korur.oba.apps.skills.identity.helper.UserDisplayNameHelper;
import com.korur.oba.apps.skills.identity.service.SkillsUserQueryService;
import com.korur.oba.apps.skills.machine.dto.MachinePrincipal;
import com.korur.oba.apps.skills.machine.dto.projection.MachineAccountSummaryProjection;
import com.korur.oba.apps.skills.machine.dto.projection.MachineUserSummaryProjection;
import com.korur.oba.apps.skills.machine.dto.response.MachineAccountSummaryResponse;
import com.korur.oba.apps.skills.machine.dto.response.MachineCreatedResponse;
import com.korur.oba.apps.skills.machine.dto.response.MachineResponse;
import com.korur.oba.apps.skills.machine.dto.response.MachineTokenCreatedResponse;
import com.korur.oba.apps.skills.machine.dto.response.MachineUserSummaryResponse;
import com.korur.oba.apps.skills.machine.dto.response.embedded.MachineAccountEmbeddedResponse;
import com.korur.oba.apps.skills.machine.dto.response.embedded.MachineTokenEmbeddedResponse;
import com.korur.oba.apps.skills.machine.dto.response.embedded.MachineUsageResponse;
import com.korur.oba.apps.skills.machine.dto.response.embedded.MachineUsageSharedResponse;
import com.korur.oba.apps.skills.machine.dto.response.embedded.MachineUsageWindowResponse;
import com.korur.oba.apps.skills.machine.entity.Machine;
import com.korur.oba.apps.skills.machine.entity.MachineUsageSnapshot;
import com.korur.oba.apps.skills.machine.enums.MachineUsageState;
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
 * this mapper reads through {@link ApiTokenQueryService} and {@link SkillsUserQueryService}, once for a whole list. The
 * usage and the session count come from the caller, for the reasons given on {@link #toResponses}; the caller leaves
 * the count null where the reader may not see it. The usage itself is built here, from the snapshots and machines
 * the usage query service reads, as given on {@link #toUsageResponse}.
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
    private final SkillsUserQueryService skillsUserQueryService;

    /**
     * Purpose:
     * Maps the machines of one organization to the rows of the machine list, in the given order, each with
     * its live token, the usage of its subscription, its session count and whether its user is still a
     * member here.
     *
     * Bigger picture:
     * Called inside the read-only transaction of
     * {@link com.korur.oba.apps.skills.machine.service.impl.MachineQueryServiceImpl#getMachines}. The live
     * tokens and the membership statuses of the whole list are read in one lookup each, however many
     * machines it holds. The usage comes from the caller because
     * {@link com.korur.oba.apps.skills.machine.service.MachineUsageQueryService} builds it with this mapper, so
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
        Map<UUID, OrganizationMemberStatus> memberStatuses = skillsUserQueryService.getMemberStatuses(organizationId,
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
     * {@link com.korur.oba.apps.skills.machine.service.impl.MachineQueryServiceImpl#getMachine} and of the
     * registration in {@link com.korur.oba.apps.skills.machine.service.impl.MachineServiceImpl}. The token and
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
        Map<UUID, OrganizationMemberStatus> memberStatuses = skillsUserQueryService.getMemberStatuses(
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
     * Purpose:
     * Maps the usage of one machine's subscription as its newest snapshot reports it: whether the usage is known and
     * why not, when and by which machine it was reported, the other active machines on the same subscription, and
     * both usage windows judged against now.
     *
     * Bigger picture:
     * Called by {@link com.korur.oba.apps.skills.machine.service.impl.MachineUsageQueryServiceImpl} for every machine
     * of a list. The snapshot and the active machines of the subscription are rows of the machine domain's own
     * repositories, which that service already read for the whole list in one query each; this mapper reads no
     * repository, and the usage service cannot be injected here because it injects this mapper. The moment the
     * windows are judged against is the moment of the request, which the caller reads once from the clock so that
     * every machine of one list is judged against the same instant.
     *
     * @docType STANDARD
     * @author Kadir Kara
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param machine                   the machine the usage is shown for
     * @param snapshot                  the newest snapshot of its subscription, or its own snapshot while it reported
     *                                  no subscription; null while no machine reported one
     * @param machinesOnTheSubscription the active machines on the machine's subscription, the machine itself
     *                                  included; empty while it reported no subscription
     * @param now                       the moment of the request; a window whose reset time is at or before it is
     *                                  shown reset, without a percentage
     * @return the usage
     */
    public MachineUsageResponse toUsageResponse(Machine machine, MachineUsageSnapshot snapshot,
            List<Machine> machinesOnTheSubscription, Instant now) {
        // Whether the usage is known, and why not: a machine without a subscription, or a subscription no machine
        // reported usage for yet
        MachineUsageState state = selectMachineUsageState(machine, snapshot);

        // The other active machines on the subscription, which share its limits
        List<MachineUsageSharedResponse> sharedWith = buildSharedWith(machine, machinesOnTheSubscription);

        // When and by which machine the usage was reported; nothing while no machine reported it
        Instant capturedAt = findCapturedAt(snapshot);
        UUID reportedByMachineId = findReportingMachineId(snapshot);
        String reportedByMachineName = findReportingMachineName(snapshot);

        // Each window as the snapshot reports it; a window past its reset time shows reset, without its old percentage
        MachineUsageWindowResponse fiveHour = buildFiveHourWindow(snapshot, now);
        MachineUsageWindowResponse sevenDay = buildSevenDayWindow(snapshot, now);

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
     * Purpose:
     * Maps the usage of one subscription as its newest snapshot across the organization's machines reports it, for
     * the account list and the account page.
     *
     * Bigger picture:
     * Called by {@link com.korur.oba.apps.skills.machine.service.impl.MachineUsageQueryServiceImpl} for every account
     * of a list. The snapshot is a row of the machine domain's own repository, which that service already read for
     * the whole list in one query; this mapper reads no repository, and the usage service cannot be injected here
     * because it injects this mapper. The usage belongs to the account rather than to one machine, so no machine
     * shares it. The moment the windows are judged against comes from the caller, as on {@link #toUsageResponse}.
     *
     * @docType STANDARD
     * @author Kadir Kara
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param snapshot the newest snapshot of the subscription; null while no machine reported one
     * @param now      the moment of the request; a window whose reset time is at or before it is shown reset,
     *                 without a percentage
     * @return the usage
     */
    public MachineUsageResponse toAccountUsageResponse(MachineUsageSnapshot snapshot, Instant now) {
        // Whether the usage is known: a subscription no machine reported usage for yet is not
        MachineUsageState state = selectAccountUsageState(snapshot);

        // When and by which machine the usage was reported; nothing while no machine reported it
        Instant capturedAt = findCapturedAt(snapshot);
        UUID reportedByMachineId = findReportingMachineId(snapshot);
        String reportedByMachineName = findReportingMachineName(snapshot);

        // Each window as the snapshot reports it; a window past its reset time shows reset, without its old percentage
        MachineUsageWindowResponse fiveHour = buildFiveHourWindow(snapshot, now);
        MachineUsageWindowResponse sevenDay = buildSevenDayWindow(snapshot, now);

        return MachineUsageResponse.builder()
                .state(state)
                .capturedAt(capturedAt)
                .reportedByMachineId(reportedByMachineId)
                .reportedByMachineName(reportedByMachineName)
                .sharedWith(List.of())
                .fiveHour(fiveHour)
                .sevenDay(sevenDay)
                .build();
    }

    /**
     * Purpose:
     * Maps another machine that shares a subscription, by its id and name.
     *
     * Bigger picture:
     * The usage of a machine lists the other active machines on its subscription this way, because they share its
     * limits; {@link #toUsageResponse} builds that list with it.
     *
     * @docType STANDARD
     * @author Kadir Kara
     * @since 2026-12-20
     * @updated 2026-12-20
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
     * Purpose:
     * Maps a machine and the token a request authenticated with to the principal of that request.
     *
     * Bigger picture:
     * Called by {@link com.korur.oba.apps.skills.machine.service.impl.MachineQueryServiceImpl#findActivePrincipal}
     * once the token handler has verified a machine token. The token id names the credential this request
     * presented, so it belongs to the request rather than to the stored machine; a fresh lookup of the machine's live
     * token could name another token once the machine's token was rotated.
     *
     * @docType STANDARD
     * @author Kadir Kara
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param machine the machine the token belongs to
     * @param tokenId the id of the token the request presented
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
     * Purpose:
     * Answers the registration of a machine with the machine as its page shows it and the token secret, which is
     * shown this once.
     *
     * Bigger picture:
     * Called inside the registration transaction of
     * {@link com.korur.oba.apps.skills.machine.service.impl.MachineServiceImpl#createMachine}. The machine is mapped
     * by {@link #toResponse}, which reads its live token, the one just issued, and its user's membership status.
     * The usage comes from the caller for the reason given on {@link #toResponses}. The secret exists only at issue
     * time: the token module stores its hash alone, so nothing could look the secret up later.
     *
     * @docType STANDARD
     * @author Kadir Kara
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param machine   the machine just registered or reactivated
     * @param usage     the usage of its subscription
     * @param plaintext the token secret, as issued
     * @return the created machine
     */
    public MachineCreatedResponse toCreatedResponse(Machine machine, MachineUsageResponse usage, String plaintext) {
        // The machine as its page shows it, with a session count of zero: a new machine has recorded no session yet,
        // and the caller registers it for themselves or, as an admin, for another user, so the count is theirs to read
        MachineResponse machineResponse = toResponse(machine, usage, 0L);

        return MachineCreatedResponse.builder()
                .machine(machineResponse)
                .token(plaintext)
                .build();
    }

    /**
     * Purpose:
     * Answers a new token of a machine with its secret, which is shown this once, and the token's id, prefix and
     * expiry.
     *
     * Bigger picture:
     * Called inside the rotation transaction of
     * {@link com.korur.oba.apps.skills.machine.service.impl.MachineServiceImpl#rotateToken}. The secret exists only at
     * issue time: the token module stores its hash alone, so nothing could look the secret up later.
     *
     * @docType STANDARD
     * @author Kadir Kara
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param token     the new token
     * @param plaintext the token secret, as issued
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
     * Purpose:
     * Maps the machine counts of one user: how many machines the user has, how many of them are active, and when one
     * was last seen.
     *
     * Bigger picture:
     * Called by {@link com.korur.oba.apps.skills.machine.service.impl.MachineQueryServiceImpl#getUserSummaries}, which
     * counts the machines of a whole list of users in one query, for the domains that show people with their
     * machines.
     *
     * @docType STANDARD
     * @author Kadir Kara
     * @since 2026-12-20
     * @updated 2026-12-20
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
     * Purpose:
     * Maps the machine counts of one subscription: how many machines sign in with it and how many of them are
     * active.
     *
     * Bigger picture:
     * Called by {@link com.korur.oba.apps.skills.machine.service.impl.MachineQueryServiceImpl#getAccountSummaries},
     * which counts the machines of a whole list of accounts in one query, for the account list and the account page.
     *
     * @docType STANDARD
     * @author Kadir Kara
     * @since 2026-12-20
     * @updated 2026-12-20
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
        for (ApiToken token : apiTokenQueryService.findLive(ApiTokenKind.SKILLS_MACHINE, machineIds)) {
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

    private MachineUsageState selectMachineUsageState(Machine machine, MachineUsageSnapshot snapshot) {
        // A reported snapshot makes the usage known
        if (snapshot != null) {
            return MachineUsageState.KNOWN;
        }
        // Without one, a machine that never reported its subscription has no subscription to show usage for
        if (machine.getAccount() == null) {
            return MachineUsageState.NO_ACCOUNT;
        }
        return MachineUsageState.NO_SNAPSHOT;
    }

    private MachineUsageState selectAccountUsageState(MachineUsageSnapshot snapshot) {
        // A subscription no machine reported usage for yet has no known usage
        if (snapshot == null) {
            return MachineUsageState.NO_SNAPSHOT;
        }
        return MachineUsageState.KNOWN;
    }

    private List<MachineUsageSharedResponse> buildSharedWith(Machine machine, List<Machine> machinesOnTheSubscription) {
        List<MachineUsageSharedResponse> sharedWith = new ArrayList<>();
        // Every active machine on the subscription shares its limits
        for (Machine other : machinesOnTheSubscription) {
            // The machine itself is not listed as sharing its own subscription
            if (!other.getId().equals(machine.getId())) {
                sharedWith.add(toUsageSharedResponse(other));
            }
        }
        return sharedWith;
    }

    private MachineUsageWindowResponse buildFiveHourWindow(MachineUsageSnapshot snapshot, Instant now) {
        // Nothing is known about the window while no machine reported a snapshot or the snapshot gave no reset time
        if (snapshot == null || snapshot.getFiveHourResetsAt() == null) {
            return null;
        }
        // A window whose reset time has passed no longer holds its stored percentage, so it shows reset without one
        if (!snapshot.getFiveHourResetsAt().isAfter(now)) {
            return MachineUsageWindowResponse.builder()
                    .usedPercentage(null)
                    .resetsAt(snapshot.getFiveHourResetsAt())
                    .reset(true)
                    .build();
        }
        return MachineUsageWindowResponse.builder()
                .usedPercentage(snapshot.getFiveHourUsedPercentage())
                .resetsAt(snapshot.getFiveHourResetsAt())
                .reset(false)
                .build();
    }

    private MachineUsageWindowResponse buildSevenDayWindow(MachineUsageSnapshot snapshot, Instant now) {
        // Nothing is known about the window while no machine reported a snapshot or the snapshot gave no reset time
        if (snapshot == null || snapshot.getSevenDayResetsAt() == null) {
            return null;
        }
        // A window whose reset time has passed no longer holds its stored percentage, so it shows reset without one
        if (!snapshot.getSevenDayResetsAt().isAfter(now)) {
            return MachineUsageWindowResponse.builder()
                    .usedPercentage(null)
                    .resetsAt(snapshot.getSevenDayResetsAt())
                    .reset(true)
                    .build();
        }
        return MachineUsageWindowResponse.builder()
                .usedPercentage(snapshot.getSevenDayUsedPercentage())
                .resetsAt(snapshot.getSevenDayResetsAt())
                .reset(false)
                .build();
    }
}
