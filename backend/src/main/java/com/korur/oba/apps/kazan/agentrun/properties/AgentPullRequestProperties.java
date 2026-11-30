package com.korur.oba.apps.kazan.agentrun.properties;

// 1. Framework-level
import org.springframework.boot.context.properties.ConfigurationProperties;

// 2. Third-party
import lombok.Getter;
import lombok.Setter;

// 3. Java SDK
import java.time.Duration;

// 4. Internal
import com.korur.oba.apps.kazan.agentrun.constant.AgentPullRequestConstant;

/**
 * Limits of the loop on a pull request an agent run opened and of the sweeper that keeps runs from
 * hanging. Bound from application.properties with prefix "oba.kazan.agent-pull-requests"; the
 * defaults are the limits an environment gets when it sets nothing.
 */
@Getter
@Setter
@ConfigurationProperties(prefix = AgentPullRequestConstant.PROPERTIES_PREFIX)
public class AgentPullRequestProperties {

    /**
     * CI_FIX runs Kazan queues by itself for one pull request. Kazan, not the session, counts them,
     * so a fix that keeps failing stops and a person takes over.
     */
    private int maxCiRounds = 2;

    /**
     * Whether the scheduled sweep runs. Tests that drive the sweep step by step turn it off, so a
     * scheduled sweep never changes their runs between two steps.
     */
    private boolean sweepEnabled = true;

    /**
     * FIX runs one pull request may have. A run that omits the marker can answer its own comment,
     * and the cap bounds such a loop.
     */
    private int maxFixRuns = 10;

    /**
     * How long after a push Kazan waits for a workflow run on the head before it treats CI as not
     * run and moves the ticket to review.
     */
    private Duration ciMissingAfter = Duration.ofMinutes(30);

    /**
     * How long a fired run may wait for its session to start it before the fire counts as lost.
     */
    private Duration fireLostAfter = Duration.ofMinutes(15);

    /**
     * Fires one run gets before a run that never started ends as lost: the first fire and one
     * refire.
     */
    private int maxFiresPerRun = 2;

    /**
     * How long Kazan waits after the vendor failed or refused a fire for its limit before it fires
     * the run again.
     */
    private Duration refireWait = Duration.ofMinutes(5);
}
