package com.korur.oba.shrine.agent.service;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.shrine.agent.dto.AgentPullRequestRunOwners;

/**
 * The read pull request approval makes of agent work: who owned the agents of the runs on a pull request.
 *
 * At the end of the agent loop an agent's build run opens a pull request, and later fix runs of the same ticket
 * may push to it. A person then approves the pull request in the ticket app (Kazan) before it can be merged. The
 * four-eyes rule says that the approver must be a second person: nobody may approve a pull request that an agent
 * they own opened or pushed to, because that person would then sign off their own work. An agent can be given to
 * another person between two of its runs, so the rule refuses both the person who owned the agent at each run and
 * the person who owns it now.
 *
 * The runs and the owner each run recorded live in agent work (Skills), and the two apps never import each other's
 * packages. This interface sits in shrine, which both may use, so Skills implements it as a Spring bean,
 * {@link com.korur.oba.apps.skills.agentwork.helper.SkillsAgentPullRequestRunReader}, and Kazan's approval calls it
 * through {@link com.korur.oba.apps.kazan.pullrequestapproval.service.impl.PullRequestRunLinkQueryServiceImpl}
 * without knowing Skills. Both apps share one database, so the answer holds every run stored so far and Kazan keeps
 * no copy of the runs that could fall behind.
 */
public interface AgentPullRequestRunReader {

    /**
     * Finds the owners of the agents of every run on one pull request of the organization: the run that opened it
     * and every other run of its ticket, such as a fix that pushed to it later. The repository is compared ignoring
     * case, as GitHub compares names, and a ticket or an agent deleted since still counts, so deleting either does
     * not let its owner approve.
     *
     * @param organizationId     the organization that owns the GitHub integration
     * @param repositoryFullName the repository as "owner/name", in any case
     * @param number             the pull request number
     * @return the pull request's ticket and every owner of the runs' agents, at each run and now; empty when no
     *         agent run of the organization opened the pull request
     */
    Optional<AgentPullRequestRunOwners> findRunOwners(UUID organizationId, String repositoryFullName, int number);
}
