package com.korur.oba.apps.kaya.agentwork.mapper;

// 1. Framework-level

// 2. Third-party
import org.mapstruct.InjectionStrategy;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

// 3. Java SDK
import java.util.Arrays;
import java.util.List;

// 4. Internal
import com.korur.oba.apps.kaya.agentwork.constant.AgentRunConstant;
import com.korur.oba.apps.kaya.agentwork.constant.AgentWorkflowConstant;
import com.korur.oba.apps.kaya.agentwork.dto.AgentPlanVersionView;
import com.korur.oba.apps.kaya.agentwork.dto.AgentRunSession;
import com.korur.oba.apps.kaya.agentwork.dto.embedded.AgentCiFailure;
import com.korur.oba.apps.kaya.agentwork.dto.embedded.AgentReviewComment;
import com.korur.oba.apps.kaya.agentwork.dto.response.AgentCiFailureRef;
import com.korur.oba.apps.kaya.agentwork.dto.response.AgentPlanResponse;
import com.korur.oba.apps.kaya.agentwork.dto.response.AgentPlanVersionRef;
import com.korur.oba.apps.kaya.agentwork.dto.response.AgentPlanVersionResponse;
import com.korur.oba.apps.kaya.agentwork.dto.response.AgentPullRequestRef;
import com.korur.oba.apps.kaya.agentwork.dto.response.AgentRef;
import com.korur.oba.apps.kaya.agentwork.dto.response.AgentRunListResponse;
import com.korur.oba.apps.kaya.agentwork.dto.response.AgentPullRequestResponse;
import com.korur.oba.apps.kaya.agentwork.dto.response.AgentReviewCommentResponse;
import com.korur.oba.apps.kaya.agentwork.dto.response.AgentRunResponse;
import com.korur.oba.apps.kaya.agentwork.dto.response.AgentTicketRef;
import com.korur.oba.apps.kaya.agentwork.entity.AgentPullRequest;
import com.korur.oba.apps.kaya.agentwork.entity.AgentRun;
import com.korur.oba.apps.kaya.agentwork.entity.AgentTicket;
import com.korur.oba.shrine.identity.constant.UserConstant;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.identity.entity.embedded.UserProfile;

/**
 * Maps agent runs, plan versions and linked pull requests to the responses of the
 * agent run API, to the ticket's runs in Kaya and to the parts of a run's brief.
 */
@Mapper(componentModel = "spring", injectionStrategy = InjectionStrategy.CONSTRUCTOR,
        imports = AgentWorkflowConstant.class)
public interface AgentRunMapper {

    // -------------Responses-----------//

    /**
     * Maps a run without its served ticket text and fire bookkeeping.
     *
     * @param run           the run
     * @param agentName     the display name of the run's agent; null when the agent was deleted
     * @param session       the Kaya session that recorded the run's session on the web, and whether the run
     *                      waits there; null when none did
     */
    @Mapping(target = "id", source = "run.id")
    @Mapping(target = "ticketId", source = "run.ticketId")
    @Mapping(target = "agentUserId", source = "run.agentUserId")
    @Mapping(target = "agentName", source = "agentName")
    @Mapping(target = "kind", source = "run.kind")
    @Mapping(target = "state", source = "run.state")
    @Mapping(target = "planId", source = "run.planId")
    @Mapping(target = "sessionUrl", source = "run.sessionUrl")
    @Mapping(target = "kayaSessionId", source = "session.kayaSessionId")
    @Mapping(target = "waiting", source = "session.waiting")
    @Mapping(target = "failureReason", source = "run.failureReason")
    @Mapping(target = "createdAt", source = "run.createdAt")
    @Mapping(target = "startedAt", source = "run.startedAt")
    @Mapping(target = "deadlineAt", source = "run.deadlineAt")
    @Mapping(target = "finishedAt", source = "run.finishedAt")
    @Mapping(target = "workflowPath",
            expression = "java(AgentWorkflowConstant.WORKFLOW_PATH_OF_KIND.get(run.getKind()))")
    @Mapping(target = "releaseNumber", source = "run.releaseNumber")
    AgentRunResponse toResponse(AgentRun run, String agentName, AgentRunSession session);

    /**
     * Maps a run to its row in the runs list.
     *
     * @param run            the run
     * @param agentName      the display name of the run's agent; null when the agent was deleted
     * @param ticket         the run's ticket row, also a deleted one; null when the row was removed
     * @param session        the Kaya session that recorded the run's session on the web, and whether the run
     *                       waits there; null when none did
     * @param pullRequestUrl the pull request the run opened or fixes; null when none
     */
    @Mapping(target = "id", source = "run.id")
    @Mapping(target = "kind", source = "run.kind")
    @Mapping(target = "state", source = "run.state")
    @Mapping(target = "agentUserId", source = "run.agentUserId")
    @Mapping(target = "agentName", source = "agentName")
    @Mapping(target = "ticketId", source = "run.ticketId")
    @Mapping(target = "ticketKey", source = "ticket.key")
    @Mapping(target = "boardId", source = "ticket.boardId")
    @Mapping(target = "createdAt", source = "run.createdAt")
    @Mapping(target = "startedAt", source = "run.startedAt")
    @Mapping(target = "finishedAt", source = "run.finishedAt")
    @Mapping(target = "kayaSessionId", source = "session.kayaSessionId")
    @Mapping(target = "waiting", source = "session.waiting")
    @Mapping(target = "pullRequestUrl", source = "pullRequestUrl")
    AgentRunListResponse toListResponse(AgentRun run, String agentName, AgentTicket ticket, AgentRunSession session,
            String pullRequestUrl);

    /**
     * Maps a stored plan version to the answer of its submit.
     *
     * @param plan the plan version
     */
    @Mapping(target = "id", source = "row.id")
    @Mapping(target = "planId", source = "row.planId")
    @Mapping(target = "versionNumber", source = "row.versionNumber")
    @Mapping(target = "sha256", source = "contentSha256")
    @Mapping(target = "reviewState", source = "reviewState")
    AgentPlanVersionResponse toPlanVersionResponse(AgentPlanVersionView plan);

    // -------------Ticket runs-----------//

    /**
     * Maps a plan version as the ticket's runs in Kaya show it.
     *
     * @param plan          the plan version
     * @param decider       the person who decided it; null while undecided
     * @param planRun       the plan run that stored it, which holds the ticket text it read; null when gone
     * @param ticketChanged whether the ticket's title or description changed after that run read them
     */
    @Mapping(target = "id", source = "plan.row.id")
    @Mapping(target = "planId", source = "plan.row.planId")
    @Mapping(target = "versionNumber", source = "plan.row.versionNumber")
    @Mapping(target = "repositoryFullName", source = "plan.row.repositoryFullName")
    @Mapping(target = "content", source = "plan.content")
    @Mapping(target = "sha256", source = "plan.contentSha256")
    @Mapping(target = "fileScope", source = "plan.row.fileScope")
    @Mapping(target = "reviewState", source = "plan.reviewState")
    @Mapping(target = "decidedByFirstName", source = "decider.profile.firstName")
    @Mapping(target = "decidedByLastName", source = "decider.profile.lastName")
    @Mapping(target = "decidedAt", source = "plan.decision.createdAt")
    @Mapping(target = "decisionComment", source = "plan.decision.comment")
    @Mapping(target = "createdAt", source = "plan.row.createdAt")
    @Mapping(target = "ticketChanged", source = "ticketChanged")
    @Mapping(target = "servedTitle", source = "planRun.servedTitle")
    @Mapping(target = "servedDescription", source = "planRun.servedDescription")
    AgentPlanResponse toPlanResponse(AgentPlanVersionView plan, User decider, AgentRun planRun, boolean ticketChanged);

    /**
     * Maps a pull request of the ticket's agent runs as the ticket's runs in Kaya show it.
     *
     * @param pullRequest the pull request
     */
    @Mapping(target = "repositoryFullName", source = "repositoryFullName")
    @Mapping(target = "number", source = "number")
    @Mapping(target = "url", source = "url")
    @Mapping(target = "headBranch", source = "headBranch")
    @Mapping(target = "headSha", source = "headSha")
    @Mapping(target = "authorLogin", source = "authorLogin")
    @Mapping(target = "state", source = "state")
    @Mapping(target = "ciState", source = "ciState")
    @Mapping(target = "ciRoundsUsed", source = "ciRoundsUsed")
    @Mapping(target = "fixRunsUsed", source = "fixRunsUsed")
    @Mapping(target = "fixPending", source = "fixPending")
    @Mapping(target = "heldRunKind", source = "heldRunKind")
    @Mapping(target = "heldPaths", source = "heldPaths")
    @Mapping(target = "heldHeadSha", source = "heldHeadSha")
    AgentPullRequestResponse toPullRequestResponse(AgentPullRequest pullRequest);

    /**
     * Maps a counting review comment as the ticket's runs in Kaya list it.
     *
     * @param comment       the comment as GitHub shows it now
     * @param agentPossible whether its author owns an agent with a run on the pull request
     */
    @Mapping(target = "kind", source = "comment.kind")
    @Mapping(target = "id", source = "comment.id")
    @Mapping(target = "url", source = "comment.url")
    @Mapping(target = "authorLogin", source = "comment.authorLogin")
    @Mapping(target = "path", source = "comment.path")
    @Mapping(target = "line", source = "comment.line")
    @Mapping(target = "body", source = "comment.body")
    @Mapping(target = "agentPossible", source = "agentPossible")
    AgentReviewCommentResponse toReviewCommentResponse(AgentReviewComment comment, boolean agentPossible);

    // -------------Brief parts-----------//

    /**
     * Maps a plan version as a brief serves it.
     *
     * @param plan the plan version
     */
    @Mapping(target = "versionNumber", source = "row.versionNumber")
    @Mapping(target = "repository", source = "row.repositoryFullName")
    @Mapping(target = "content", source = "content")
    @Mapping(target = "sha256", source = "contentSha256")
    @Mapping(target = "fileScope", source = "row.fileScope")
    @Mapping(target = "reviewState", source = "reviewState")
    @Mapping(target = "feedback", source = "feedback")
    AgentPlanVersionRef toPlanVersionRef(AgentPlanVersionView plan);

    /**
     * Maps plan versions as a brief serves them, in the given order.
     *
     * @param plans the plan versions
     */
    List<AgentPlanVersionRef> toPlanVersionRefs(List<AgentPlanVersionView> plans);

    /**
     * Maps a linked pull request as a fix run's brief serves it, with the head the run builds on.
     *
     * @param pullRequest the linked pull request
     * @param headSha     the head whose changed files were read for the run, not the head recorded last
     */
    @Mapping(target = "repository", source = "pullRequest.repositoryFullName")
    @Mapping(target = "number", source = "pullRequest.number")
    @Mapping(target = "url", source = "pullRequest.url")
    @Mapping(target = "headBranch", source = "pullRequest.headBranch")
    @Mapping(target = "headSha", source = "headSha")
    AgentPullRequestRef toPullRequestRef(AgentPullRequest pullRequest, String headSha);

    /**
     * Maps a failed workflow run of the pull request's head as a CI fix run's brief serves it. Kaya stores
     * the workflow and its run, not its jobs or their logs, so the job and the log tail stay empty.
     *
     * @param failure the stored failed run
     */
    @Mapping(target = "workflowName", source = "workflowName")
    @Mapping(target = "jobName", ignore = true)
    @Mapping(target = "url", source = "url")
    @Mapping(target = "logTail", ignore = true)
    AgentCiFailureRef toCiFailureRef(AgentCiFailure failure);

    /**
     * Maps the failed workflow runs of the pull request's head as a CI fix run's brief serves them, in the
     * stored order.
     *
     * @param failures the stored failed runs
     */
    List<AgentCiFailureRef> toCiFailureRefs(List<AgentCiFailure> failures);

    /**
     * Maps the ticket with the title and description the run serves, never the ticket's current text.
     *
     * @param ticket the run's ticket
     * @param run    the started run, which holds the served text
     */
    @Mapping(target = "id", source = "ticket.id")
    @Mapping(target = "key", source = "ticket.key")
    @Mapping(target = "title", source = "run.servedTitle")
    @Mapping(target = "description", source = "run.servedDescription")
    @Mapping(target = "boardId", source = "ticket.boardId")
    AgentTicketRef toTicketRef(AgentTicket ticket, AgentRun run);

    /**
     * The name a run's comments show for a user: first and last name, or the one that is set. An agent
     * keeps its name as its first name. The name reaches comments on public GitHub repositories, so it is
     * never an email address: a user without a name, or with an email address as a name part, shows a
     * generic label, because a user has no public handle to show instead.
     *
     * @param user the agent or its owner
     * @return the display name, never an email address
     */
    default String toDisplayName(User user) {
        UserProfile profile = user.getProfile();
        String firstName = profile == null ? null : nameOrNull(profile.getFirstName());
        String lastName = profile == null ? null : nameOrNull(profile.getLastName());
        if (firstName != null && lastName != null) {
            return firstName + UserConstant.FULL_NAME_SEPARATOR + lastName;
        }
        if (firstName != null) {
            return firstName;
        }
        return lastName != null ? lastName : AgentRunConstant.UNNAMED_USER_DISPLAY_NAME;
    }

    /**
     * Maps an agent to the pick a person makes, with the name its runs show.
     *
     * @param agent the agent user
     * @return the agent's ID and display name
     */
    default AgentRef toAgentRef(User agent) {
        return new AgentRef(agent.getId(), toDisplayName(agent));
    }

    /**
     * Maps a plan's file scope, stored as a database array, to the list a brief serves.
     *
     * @param paths the stored paths, or null
     * @return the paths in their stored order, never null
     */
    default List<String> toPathList(String[] paths) {
        return paths == null ? List.of() : Arrays.asList(paths);
    }

    private static String nameOrNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() || trimmed.contains(AgentRunConstant.EMAIL_AT_SIGN) ? null : trimmed;
    }
}
