package com.korur.oba.apps.kaya.agentwork.properties;

// 1. Framework-level
import org.springframework.boot.context.properties.ConfigurationProperties;

// 2. Third-party
import lombok.Getter;
import lombok.Setter;

// 3. Java SDK
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kaya.agentwork.constant.AgentReviewConstant;

/**
 * Who may post pull request reviews through the reviewer account, and where. Bound from application.properties
 * with prefix "oba.kaya.agent-reviews" and read by
 * {@link com.korur.oba.apps.kaya.agentwork.validator.AgentReviewValidator}. The agent and the repositories are
 * empty by default, and then every agent review is refused.
 */
@Getter
@Setter
@ConfigurationProperties(prefix = AgentReviewConstant.PROPERTIES_PREFIX)
public class AgentReviewProperties {

    /**
     * The user id of the one agent whose machine token may post reviews. An approval of the reviewer account
     * counts toward the merge rule, so no other agent may speak for it.
     */
    private UUID agentUserId;

    /**
     * The repositories, as "owner/name", the reviewer agent may review. GitHub names are compared ignoring case.
     */
    private List<String> repositories = new ArrayList<>();

    /**
     * How long the sweep waits after an ask for the reviewer agent's review of a head before it asks again,
     * long enough for a routine session to read the pull request and post its verdict.
     */
    private Duration refireWait = Duration.ofMinutes(30);

    /**
     * How often one head is asked for at most, the GitHub delivery's ask included. A head that got no
     * verdict after that many asks is left to a person, so a reviewer that keeps failing does not use up the
     * routine's fires.
     */
    private int maxFiresPerHead = 3;
}
