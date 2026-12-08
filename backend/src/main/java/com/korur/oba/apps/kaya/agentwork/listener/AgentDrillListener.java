package com.korur.oba.apps.kaya.agentwork.listener;

// 1. Framework-level
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK

// 4. Internal
import com.korur.oba.apps.kaya.agentwork.constant.AgentRunConstant;
import com.korur.oba.apps.kaya.agentwork.service.AgentRunService;
import com.korur.oba.shrine.agent.event.AgentDrillRunCancelledEvent;
import com.korur.oba.shrine.agent.event.AgentDrillRunRequestedEvent;

/**
 * Starts and stops the agent run that executes a compliance drill run: a Start queues one DRILL run for the
 * drill run's agent, and a cancel of the drill run cancels that run.
 *
 * Each handler runs synchronously inside the transaction of the compliance app's change, so the drill run and
 * its agent run commit or roll back together: an agent that can no longer be fired is refused with a 422,
 * which refuses the Start, and a rolled-back Start queues nothing. The routine is fired only after the commit,
 * by {@link AgentRunFireListener}.
 */
@Component
@RequiredArgsConstructor
public class AgentDrillListener {

    private final AgentRunService agentRunService;

    /**
     * Queues the DRILL run of a started drill run.
     *
     * @param event the Start, before its commit
     */
    @EventListener
    public void onAgentDrillRunRequested(AgentDrillRunRequestedEvent event) {
        agentRunService.enqueueDrill(event.organizationId(), event.drillRunId(), event.agentUserId());
    }

    /**
     * Cancels the open DRILL run of a cancelled drill run.
     *
     * @param event the cancel, before its commit
     */
    @EventListener
    public void onAgentDrillRunCancelled(AgentDrillRunCancelledEvent event) {
        agentRunService.cancelDrillRuns(event.organizationId(), event.drillRunId(),
                AgentRunConstant.REASON_DRILL_RUN_CANCELLED);
    }
}
