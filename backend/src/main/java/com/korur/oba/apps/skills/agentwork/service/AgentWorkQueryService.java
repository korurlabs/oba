package com.korur.oba.apps.skills.agentwork.service;

// 1. Framework-level
import org.springframework.data.domain.Page;

// 2. Third-party

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.skills.agentwork.dto.request.AgentRunQueryRequest;
import com.korur.oba.apps.skills.agentwork.dto.response.AgentRunListResponse;
import com.korur.oba.apps.skills.agentwork.dto.response.AgentWorkResponse;
import com.korur.oba.shrine.identity.entity.User;

/**
 * Read operations behind the ticket's runs and the runs list in Skills.
 */
public interface AgentWorkQueryService {

    /**
     * Reads everything the ticket's runs in Skills show: the runs, the plan versions with their decisions,
     * the pull request of the ticket's agent runs, the review on it a person may still send to the agent,
     * and the agents assigned to the ticket that the caller may start: all of them for a person who is an
     * ADMIN or OWNER, else those the caller owns now, so an owner who may not list the organization's agents
     * can still start their own. It names the ticket by its key, current title and status and, while a run of
     * the ticket is QUEUED, says why it has not started yet
     * ({@link com.korur.oba.apps.skills.agentwork.dto.response.AgentRunQueueResponse}); the pull request also
     * shows how many of the pushes it may get were used. A run of an agent whose sessions the caller may not
     * read comes without its session link, Skills session, waiting state and failure detail.
     * An ADMIN or OWNER reads it, and so does the owner of an agent assigned to the ticket or with a run on
     * it, since that owner answers for the agent's work. Ticket text in Skills reaches no one else, so the text
     * of a private board does not reach members who are not on it.
     *
     * The review is read on GitHub only while the pull request is open. When the organization has no GitHub
     * connection or GitHub cannot be read, the list stays empty and the response says the review is
     * unavailable, so a reader never takes part of the review for all of it.
     *
     * @param user           the caller
     * @param organizationId the organization
     * @param boardId        the ticket's board
     * @param ticketId       the ticket
     * @return the ticket's agent work
     * @throws com.korur.oba.dojo.exception.internal.business.NotFoundException AGW_TICKET_NOT_FOUND when the
     *         ticket is not on that board of the organization
     * @throws com.korur.oba.dojo.exception.internal.auth.ForbiddenException GEN_SEC_003 when the caller is
     *         neither an ADMIN or OWNER nor the owner of one of the ticket's agents
     */
    AgentWorkResponse getAgentWork(User user, UUID organizationId, UUID boardId, UUID ticketId);

    /**
     * Lists the agent runs of the organization, newest first. An ADMIN or OWNER reads every run; anyone else
     * reads the runs of the agents they own now, the rule that opens one ticket's runs to an agent's owner.
     * A filter on an agent the caller does not own yields an empty page.
     *
     * @param user           the caller
     * @param organizationId the organization
     * @param request        the page and the filters on agent, state and kind
     * @return one page of runs, each with its agent, ticket key and title, Skills session, waiting flag, failure
     *         reason and the URL, number, state and check verdict of the pull request it opened, and a QUEUED run
     *         with why it has not started yet
     *         ({@link com.korur.oba.apps.skills.agentwork.dto.response.AgentRunQueueResponse})
     * @throws com.korur.oba.dojo.exception.internal.auth.ForbiddenException GEN_SEC_003 when the caller is
     *         neither an ADMIN or OWNER nor the owner of an agent of the organization
     */
    Page<AgentRunListResponse> listRuns(User user, UUID organizationId, AgentRunQueryRequest request);
}
