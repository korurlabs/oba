package com.korur.oba.apps.kazan.pullrequestapproval.listener;

// 1. Framework-level
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Async;
import org.springframework.transaction.event.TransactionalEventListener;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;

// 3. Java SDK
import java.lang.reflect.Method;
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.pullrequestapproval.mock_data.PullRequestApprovalMocks;
import com.korur.oba.apps.kazan.pullrequestapproval.service.PullRequestRunLinkService;
import com.korur.oba.shrine.agent.event.AgentPullRequestLinkedEvent;
import com.korur.oba.shrine.agent.event.AgentRunCreatedEvent;

@ExtendWith(MockitoExtension.class)
class AgentRunLinkListenerUnitTest {

    private static final String REPOSITORY = PullRequestApprovalMocks.REPOSITORY_FULL_NAME;
    private static final int NUMBER = PullRequestApprovalMocks.NUMBER;

    @Mock
    private PullRequestRunLinkService pullRequestRunLinkService;

    @InjectMocks
    private AgentRunLinkListener listener;

    private final UUID organizationId = UUID.randomUUID();
    private final UUID ticketId = UUID.randomUUID();
    private final UUID runId = UUID.randomUUID();
    private final UUID agentId = UUID.randomUUID();
    private final UUID ownerId = UUID.randomUUID();

    /**
     * A created agent run is recorded in Kazan's copy with its organization, ticket, agent and the agent's owner at the
     * time of the run, so the four-eyes check of pull request approval knows that owner without reading agent work.
     */
    @Test
    void onAgentRunCreated_recordsTheRunWithItsOwnerAtTheRun() {
        listener.onAgentRunCreated(new AgentRunCreatedEvent(organizationId, ticketId, runId, agentId, ownerId));

        verify(pullRequestRunLinkService).recordRun(organizationId, ticketId, runId, agentId, ownerId);
    }

    /**
     * A pull request linked to an agent run is recorded in Kazan's copy with its repository, number, ticket, run, agent
     * and the agent's owner.
     */
    @Test
    void onAgentPullRequestLinked_recordsThePullRequestOnTheRun() {
        listener.onAgentPullRequestLinked(new AgentPullRequestLinkedEvent(organizationId, REPOSITORY, NUMBER,
                ticketId, runId, agentId, ownerId));

        verify(pullRequestRunLinkService).recordPullRequest(organizationId, REPOSITORY, NUMBER, ticketId, runId,
                agentId, ownerId);
    }

    // A copy that failed must roll the run back, so the failure reaches the publisher unchanged.
    /**
     * When recording the run in Kazan's copy fails, the listener throws that same failure, so the run is rolled back
     * rather than leaving a pull request whose agent's owner the approval check does not know.
     */
    @Test
    void onAgentRunCreated_recordFailed_throwsTheFailure() {
        IllegalStateException failure = new IllegalStateException("failed");
        doThrow(failure).when(pullRequestRunLinkService).recordRun(organizationId, ticketId, runId, agentId, ownerId);

        assertThatThrownBy(() -> listener.onAgentRunCreated(new AgentRunCreatedEvent(organizationId, ticketId, runId,
                agentId, ownerId))).isSameAs(failure);
    }

    // The copy and the run commit or roll back together, which only a listener that runs synchronously
    // inside the run's transaction gives.
    /**
     * Both handlers are plain event listeners, neither transactional event listeners nor asynchronous, so they run
     * synchronously inside the transaction that stores the run or links the pull request.
     */
    @Test
    void handlers_runSynchronouslyInsideTheRunTransaction() throws NoSuchMethodException {
        for (Method method : List.of(
                AgentRunLinkListener.class.getMethod("onAgentRunCreated", AgentRunCreatedEvent.class),
                AgentRunLinkListener.class.getMethod("onAgentPullRequestLinked", AgentPullRequestLinkedEvent.class))) {
            assertThat(method.getAnnotation(EventListener.class)).as(method.getName()).isNotNull();
            assertThat(method.getAnnotation(TransactionalEventListener.class)).as(method.getName()).isNull();
            assertThat(method.getAnnotation(Async.class)).as(method.getName()).isNull();
        }
    }
}
