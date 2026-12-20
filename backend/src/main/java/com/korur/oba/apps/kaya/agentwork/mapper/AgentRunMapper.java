package com.korur.oba.apps.kaya.agentwork.mapper;

// 1. Framework-level

// 2. Third-party
import org.mapstruct.InheritConfiguration;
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
import com.korur.oba.apps.kaya.agentwork.dto.response.AgentChatInputRef;
import com.korur.oba.apps.kaya.agentwork.dto.response.AgentPlanResponse;
import com.korur.oba.apps.kaya.agentwork.dto.response.AgentPlanVersionRef;
import com.korur.oba.apps.kaya.agentwork.dto.response.AgentPlanVersionResponse;
import com.korur.oba.apps.kaya.agentwork.dto.response.AgentPullRequestResponse;
import com.korur.oba.apps.kaya.agentwork.dto.response.AgentRef;
import com.korur.oba.apps.kaya.agentwork.dto.response.AgentReviewResponse;
import com.korur.oba.apps.kaya.agentwork.dto.response.AgentRunListResponse;
import com.korur.oba.apps.kaya.agentwork.dto.response.AgentRunQueueResponse;
import com.korur.oba.apps.kaya.agentwork.dto.response.AgentRunResponse;
import com.korur.oba.apps.kaya.agentwork.dto.response.AgentTicketRef;
import com.korur.oba.apps.kaya.agentwork.entity.AgentChatInput;
import com.korur.oba.apps.kaya.agentwork.entity.AgentPullRequest;
import com.korur.oba.apps.kaya.agentwork.entity.AgentRun;
import com.korur.oba.apps.kaya.agentwork.enums.AgentReviewAutoMerge;
import com.korur.oba.connect.github.dto.GithubReviewPayload;
import com.korur.oba.shrine.agent.dto.AgentTicketView;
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
    @Mapping(target = "failureDetail", source = "run.failureDetail")
    AgentRunResponse toResponse(AgentRun run, String agentName, AgentRunSession session);

    /**
     * Maps a run for an agent session, without its session link: the run it may start next, and the run it just
     * finished or failed. The link holds the id of the session the run's fire started, the one session
     * {@link com.korur.oba.apps.kaya.agentwork.validator.AgentRunValidator} lets start the run and push as it, and
     * every session of the agent may ask for the next run or end a running one with the same machine token.
     *
     * The ticket's runs in Kaya use it too, for a run of an agent whose sessions the reader may not read. The
     * failure detail is left out for the same reason as the link: it is free text the agent's session wrote, see
     * {@link AgentRun#getFailureDetail()}, and the session that failed the run already knows it.
     *
     * @param run       the run
     * @param agentName the display name of the run's agent
     * @param session   the Kaya session that recorded the run's session on the web; null when none did
     */
    @InheritConfiguration(name = "toResponse")
    @Mapping(target = "sessionUrl", ignore = true)
    @Mapping(target = "failureDetail", ignore = true)
    AgentRunResponse toNextResponse(AgentRun run, String agentName, AgentRunSession session);

    /**
     * Maps a run to its row in the runs list, with why it failed, its ticket's key and title, and the URL,
     * number, state and check verdict of the pull request it opened.
     *
     * @param run         the run
     * @param agentName   the display name of the run's agent; null when the agent was deleted
     * @param ticket      the run's ticket row, also a deleted one; null when the row was removed
     * @param session     the Kaya session that recorded the run's session on the web, and whether the run
     *                    waits there; null when none did
     * @param pullRequest the pull request the run opened; null when none
     * @param queue       why the run has not started yet, from {@link #toQueueResponse}; null unless the run is
     *                    QUEUED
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
    @Mapping(target = "pullRequestUrl", source = "pullRequest.url")
    @Mapping(target = "queue", source = "queue")
    @Mapping(target = "failureReason", source = "run.failureReason")
    @Mapping(target = "ticketTitle", source = "ticket.title")
    @Mapping(target = "pullRequestNumber", source = "pullRequest.number")
    @Mapping(target = "pullRequestState", source = "pullRequest.state")
    @Mapping(target = "pullRequestCiState", source = "pullRequest.ciState")
    AgentRunListResponse toListResponse(AgentRun run, String agentName, AgentTicketView ticket, AgentRunSession session,
            AgentPullRequest pullRequest, AgentRunQueueResponse queue);

    /**
     * Maps why a QUEUED run has not started yet: the answer to its latest fire, the fires that count against
     * its limit, and the ticket a build is held for because both change the same files.
     *
     * @param run              the QUEUED run
     * @param waitingForTicket the ticket row the run is held for, also a deleted one; null when it is held for
     *                         none or the row was removed
     */
    @Mapping(target = "fireStatus", source = "run.fireStatus")
    @Mapping(target = "fireCount", source = "run.fireCount")
    @Mapping(target = "waitingForTicketId", source = "run.waitingForTicketId")
    @Mapping(target = "waitingForTicketKey", source = "waitingForTicket.key")
    AgentRunQueueResponse toQueueResponse(AgentRun run, AgentTicketView waitingForTicket);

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

    /**
     * Maps the review GitHub stored for the reviewer agent to the answer of its post.
     *
     * @param review    the review as {@link com.korur.oba.connect.github.client.GithubReviewerClient} returned it
     * @param autoMerge what became of GitHub's auto-merge after the review
     */
    @Mapping(target = "reviewId", source = "review.id")
    @Mapping(target = "state", source = "review.state")
    @Mapping(target = "url", source = "review.htmlUrl")
    @Mapping(target = "autoMerge", source = "autoMerge")
    AgentReviewResponse toReviewResponse(GithubReviewPayload review, AgentReviewAutoMerge autoMerge);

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
     * Maps a pull request of the ticket's agent runs as the ticket's runs in Kaya show it. The review comments of a
     * pending send and the head that changed agent configuration are left out: the page shows neither.
     *
     * @param pullRequest the pull request
     * @param maxFixRuns  the pushes a pull request may get before a person takes over, as configured in
     *                    {@link com.korur.oba.apps.kaya.agentwork.properties.AgentPullRequestProperties}
     */
    @Mapping(target = "repositoryFullName", source = "pullRequest.repositoryFullName")
    @Mapping(target = "number", source = "pullRequest.number")
    @Mapping(target = "url", source = "pullRequest.url")
    @Mapping(target = "headBranch", source = "pullRequest.headBranch")
    @Mapping(target = "headSha", source = "pullRequest.headSha")
    @Mapping(target = "authorLogin", source = "pullRequest.authorLogin")
    @Mapping(target = "state", source = "pullRequest.state")
    @Mapping(target = "ciState", source = "pullRequest.ciState")
    @Mapping(target = "fixRunsUsed", source = "pullRequest.fixRunsUsed")
    @Mapping(target = "maxFixRuns", source = "maxFixRuns")
    @Mapping(target = "conflictHeadSha", source = "pullRequest.conflictHeadSha")
    AgentPullRequestResponse toPullRequestResponse(AgentPullRequest pullRequest, int maxFixRuns);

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
     * Maps what a person asked of the agent about a ticket, as a plan run's brief and the ticket's plan serve it.
     *
     * @param input the kept chat input
     */
    @Mapping(target = "givenAt", source = "createdAt")
    AgentChatInputRef toChatInputRef(AgentChatInput input);

    /**
     * Maps chat inputs as a brief serves them, in the given order.
     *
     * @param inputs the kept chat inputs
     */
    List<AgentChatInputRef> toChatInputRefs(List<AgentChatInput> inputs);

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
    AgentTicketRef toTicketRef(AgentTicketView ticket, AgentRun run);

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
