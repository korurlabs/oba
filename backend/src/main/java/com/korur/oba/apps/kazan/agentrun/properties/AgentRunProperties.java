package com.korur.oba.apps.kazan.agentrun.properties;

// 1. Framework-level
import org.springframework.boot.context.properties.ConfigurationProperties;

// 2. Third-party
import lombok.Getter;
import lombok.Setter;

// 3. Java SDK
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

// 4. Internal
import com.korur.oba.apps.kazan.agentrun.constant.AgentRunConstant;
import com.korur.oba.apps.kazan.agentrun.enums.AgentRunKind;

/**
 * Limits of agent runs. Bound from application.properties with prefix "oba.kazan.agent-runs"; the
 * defaults are the limits an environment gets when it sets nothing.
 */
@Getter
@Setter
@ConfigurationProperties(prefix = AgentRunConstant.PROPERTIES_PREFIX)
public class AgentRunProperties {

    /**
     * Repositories, as "owner/name", a plan may target. A plan names one of them, and the build run's
     * pull request must be in that repository, so an agent never works in a repository nobody allowed.
     */
    private List<String> allowedRepositories = new ArrayList<>();

    /**
     * Runs one agent may have fired or running at once. Each is a hosted session on the owner's
     * account, so a third waits instead of competing for the same usage limit.
     */
    private int maxBusyRunsPerAgent = 2;

    /**
     * PLAN runs a ticket may have created in {@link #planRunWindow}, in any state, so a ticket that
     * keeps failing or is reassigned in a loop stops spending sessions.
     */
    private int maxPlanRunsPerTicket = 3;

    /**
     * The rolling window of {@link #maxPlanRunsPerTicket}.
     */
    private Duration planRunWindow = Duration.ofHours(24);

    /**
     * Fires one agent's routine may receive in {@link #fireBudgetWindow}, under the vendor's own
     * limit of 30, so a burst never makes the vendor refuse the routine.
     */
    private int fireBudget = 20;

    /**
     * The rolling window of {@link #fireBudget}.
     */
    private Duration fireBudgetWindow = Duration.ofHours(1);

    /**
     * How long a PLAN run may run before it counts as stalled.
     */
    private Duration planDeadline = Duration.ofHours(2);

    /**
     * How long a BUILD run may run before it counts as stalled.
     */
    private Duration buildDeadline = Duration.ofHours(8);

    /**
     * How long a FIX or CI_FIX run may run before it counts as stalled.
     */
    private Duration fixDeadline = Duration.ofHours(3);

    /**
     * The deadline of a run of the kind, counted from its start.
     *
     * @param kind the run kind
     * @return how long the run may run
     */
    public Duration deadlineOf(AgentRunKind kind) {
        return switch (kind) {
            case PLAN -> planDeadline;
            case BUILD -> buildDeadline;
            case FIX, CI_FIX -> fixDeadline;
        };
    }
}
