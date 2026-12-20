package com.korur.oba.apps.kaya.machine.mapper;

// 1. Framework-level
import org.springframework.stereotype.Component;

// 2. Third-party

// 3. Java SDK
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kaya.account.entity.Account;
import com.korur.oba.apps.kaya.identity.helper.UserDisplayNameHelper;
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
import com.korur.oba.shrine.organization.enums.OrganizationMemberStatus;

/**
 * Maps machines to responses, field by field. The live token, the usage, the session count and the
 * membership status of the machine's user are passed in by the caller, which loads them for a whole
 * list at once and leaves the count null where the reader may not see it.
 *
 * @docType STANDARD
 * @author Kadir Kara
 * @since 2026-12-20
 * @updated 2026-12-20
 */
@Component
public class MachineMapper {

    /**
     * Maps a machine to its row in the machine list and its detail.
     *
     * @param machine      the machine
     * @param token        its live token; null once it was revoked or expired
     * @param usage        the usage of its subscription
     * @param sessionCount its session count; null where the reader may not see it
     * @param memberStatus its user's membership status in this organization; null when the user left
     * @return the machine response
     */
    public MachineResponse toResponse(Machine machine, ApiToken token, MachineUsageResponse usage, Long sessionCount,
            OrganizationMemberStatus memberStatus) {
        // The name shown for the machine's user: the profile name, or the email while the profile has none
        String userDisplayName = UserDisplayNameHelper.displayNameOf(machine.getUser());

        // The subscription the machine signs in with; none before it reported one
        MachineAccountEmbeddedResponse account = buildAccount(machine.getAccount());

        // The token the machine authenticates with, without its secret; none once it was revoked or expired
        MachineTokenEmbeddedResponse liveToken = buildToken(token);

        return MachineResponse.builder()
                .id(machine.getId())
                .userId(machine.getUser().getId())
                .userDisplayName(userDisplayName)
                .userKind(machine.getUser().getKind())
                .memberStatus(memberStatus)
                .machineName(machine.getMachineName())
                .claudeCodeVersion(machine.getClaudeCodeVersion())
                .account(account)
                .status(machine.getStatus())
                .lastSeenAt(machine.getLastSeenAt())
                .token(liveToken)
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

    private MachineAccountEmbeddedResponse buildAccount(Account account) {
        if (account == null) {
            return null;
        }
        return MachineAccountEmbeddedResponse.builder()
                .id(account.getId())
                .provider(account.getProvider())
                .accountEmail(account.getAccountEmail())
                .accountOrganizationUuid(account.getAccountOrganizationUuid())
                .accountOrganizationName(account.getAccountOrganizationName())
                .billingType(account.getBillingType())
                .organizationType(account.getOrganizationType())
                .seatTier(account.getSeatTier())
                .build();
    }

    private MachineTokenEmbeddedResponse buildToken(ApiToken token) {
        if (token == null) {
            return null;
        }
        return MachineTokenEmbeddedResponse.builder()
                .id(token.getId())
                .tokenPrefix(token.getTokenPrefix())
                .createdAt(token.getCreatedAt())
                .lastUsedAt(token.getLastUsedAt())
                .expiresAt(token.getExpiresAt())
                .build();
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
