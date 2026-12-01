package com.korur.oba.apps.kazan.pullrequestapproval.listener;

// 1. Framework-level
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK

// 4. Internal
import com.korur.oba.apps.kazan.pullrequestapproval.service.PullRequestRunLinkService;
import com.korur.oba.shrine.agent.event.AgentPullRequestLinkedEvent;
import com.korur.oba.shrine.agent.event.AgentRunCreatedEvent;

/**
 * Keeps Kazan's copy of the agent runs of its tickets, and of the pull requests they opened, for the
 * four-eyes check of pull request approval, so the check never reads agent work.
 *
 * Each handler runs synchronously inside the transaction that stores the run or links the pull request,
 * unlike the listeners that act after the commit: a copy that failed rolls the run or the link back rather
 * than leaving a pull request whose agent's owner the approval check does not know, which would let that
 * owner approve it alone.
 */
@Component
@RequiredArgsConstructor
public class AgentRunLinkListener {

    private final PullRequestRunLinkService pullRequestRunLinkService;

    /**
     * Records a new agent run with its agent's owner at the run.
     *
     * @param event the stored run, before its commit
     */
    @EventListener
    public void onAgentRunCreated(AgentRunCreatedEvent event) {
        pullRequestRunLinkService.recordRun(event.organizationId(), event.ticketId(), event.runId(),
                event.agentUserId(), event.agentOwnerUserId());
    }

    /**
     * Records the pull request an agent run opened.
     *
     * @param event the link, before its commit
     */
    @EventListener
    public void onAgentPullRequestLinked(AgentPullRequestLinkedEvent event) {
        pullRequestRunLinkService.recordPullRequest(event.organizationId(), event.repositoryFullName(),
                event.number(), event.ticketId(), event.runId(), event.agentUserId(), event.agentOwnerUserId());
    }
}
