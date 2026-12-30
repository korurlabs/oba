package com.korur.oba.apps.skills.agentwork.properties;

// 1. Framework-level
import org.springframework.boot.context.properties.ConfigurationProperties;

// 2. Third-party
import lombok.Getter;
import lombok.Setter;

// 3. Java SDK
import java.time.Duration;

// 4. Internal
import com.korur.oba.apps.skills.agentwork.constant.AgentRunConstant;
import com.korur.oba.apps.skills.agentwork.enums.AgentRunKind;

/**
 * Limits and switches of agent runs. Bound from application.properties with prefix "oba.skills.agent-runs";
 * the defaults are the limits and switches an environment gets when it sets nothing.
 */
@Getter
@Setter
@ConfigurationProperties(prefix = AgentRunConstant.PROPERTIES_PREFIX)
public class AgentRunProperties {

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
     * How long a DUTY run may run before it counts as stalled.
     */
    private Duration dutyDeadline = Duration.ofHours(2);

    /**
     * Whether the two session checks of a run refuse, or only log a warning. All sessions of an agent send
     * the same machine token, so only the session id tells the session of a run apart from another session
     * of the same agent, such as a plan run's.
     *
     * A push allowance request without a session id comes from an oba older than the one that sends it, and
     * a start from another session than the one the run's fire started rests on matching the id the session
     * reports ({@code cse_<id>}) with the one the fire answered ({@code session_<id>}). A start of a routine
     * agent's run that no fire named a session for counts as such a start. While this is false, both are
     * allowed and logged as a warning, so a wrong match never stops every run; true refuses both.
     * A push that names another session than the run's is refused either way.
     */
    private boolean requireRunSession = false;

    /**
     * Purpose:
     * Whether the server queues the daily run of every active duty at its start time in UTC.
     *
     * Bigger picture:
     * Each run uses a session of the agent's owner, so it stays off until a person turns it on. Turning it off
     * starts no new run and does not stop one that is open.
     *
     * @docType STANDARD
     * @author oba-agent-1
     * @since 2026-12-30
     * @updated 2026-12-30
     */
    private boolean dailyDutyRunsEnabled = false;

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
            case DUTY -> dutyDeadline;
        };
    }
}
