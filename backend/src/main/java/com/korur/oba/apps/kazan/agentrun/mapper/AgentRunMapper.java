package com.korur.oba.apps.kazan.agentrun.mapper;

// 1. Framework-level

// 2. Third-party
import org.mapstruct.InjectionStrategy;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

// 3. Java SDK
import java.util.Arrays;
import java.util.List;

// 4. Internal
import com.korur.oba.apps.kazan.agentrun.constant.AgentRunConstant;
import com.korur.oba.apps.kazan.agentrun.dto.embedded.AgentCiFailure;
import com.korur.oba.apps.kazan.agentrun.dto.response.AgentCiFailureRef;
import com.korur.oba.apps.kazan.agentrun.dto.response.AgentPlanVersionRef;
import com.korur.oba.apps.kazan.agentrun.dto.response.AgentPlanVersionResponse;
import com.korur.oba.apps.kazan.agentrun.dto.response.AgentPullRequestRef;
import com.korur.oba.apps.kazan.agentrun.dto.response.AgentRunResponse;
import com.korur.oba.apps.kazan.agentrun.dto.response.AgentTicketRef;
import com.korur.oba.apps.kazan.agentrun.dto.response.AgentWorkflowRef;
import com.korur.oba.apps.kazan.agentrun.entity.AgentPlan;
import com.korur.oba.apps.kazan.agentrun.entity.AgentPullRequest;
import com.korur.oba.apps.kazan.agentrun.entity.AgentRun;
import com.korur.oba.apps.kazan.agentrun.entity.AgentWorkflowVersion;
import com.korur.oba.apps.kazan.ticket.entity.Ticket;
import com.korur.oba.shrine.identity.constant.UserConstant;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.identity.entity.embedded.UserProfile;

/**
 * Maps agent runs, plan versions, workflow versions and linked pull requests to the responses of the
 * agent run API and to the parts of a run's brief.
 */
@Mapper(componentModel = "spring", injectionStrategy = InjectionStrategy.CONSTRUCTOR)
public interface AgentRunMapper {

    // -------------Responses-----------//

    /**
     * Maps a run without its served ticket text and fire bookkeeping.
     *
     * @param run the run
     */
    @Mapping(target = "id", source = "id")
    @Mapping(target = "ticketId", source = "ticketId")
    @Mapping(target = "agentUserId", source = "agentUserId")
    @Mapping(target = "kind", source = "kind")
    @Mapping(target = "state", source = "state")
    @Mapping(target = "planId", source = "planId")
    @Mapping(target = "sessionUrl", source = "sessionUrl")
    @Mapping(target = "failureReason", source = "failureReason")
    @Mapping(target = "createdAt", source = "createdAt")
    @Mapping(target = "startedAt", source = "startedAt")
    @Mapping(target = "deadlineAt", source = "deadlineAt")
    @Mapping(target = "finishedAt", source = "finishedAt")
    AgentRunResponse toResponse(AgentRun run);

    /**
     * Maps a stored plan version to the answer of its submit.
     *
     * @param plan the plan version
     */
    @Mapping(target = "id", source = "id")
    @Mapping(target = "versionNumber", source = "versionNumber")
    @Mapping(target = "sha256", source = "contentSha256")
    @Mapping(target = "state", source = "state")
    AgentPlanVersionResponse toPlanVersionResponse(AgentPlan plan);

    // -------------Brief parts-----------//

    /**
     * Maps a plan version as a brief serves it.
     *
     * @param plan the plan version
     */
    @Mapping(target = "versionNumber", source = "versionNumber")
    @Mapping(target = "repository", source = "repositoryFullName")
    @Mapping(target = "content", source = "content")
    @Mapping(target = "sha256", source = "contentSha256")
    @Mapping(target = "fileScope", source = "fileScope")
    @Mapping(target = "state", source = "state")
    @Mapping(target = "decisionComment", source = "decisionComment")
    AgentPlanVersionRef toPlanVersionRef(AgentPlan plan);

    /**
     * Maps plan versions as a brief serves them, in the given order.
     *
     * @param plans the plan versions
     */
    List<AgentPlanVersionRef> toPlanVersionRefs(List<AgentPlan> plans);

    /**
     * Maps a published workflow version as a brief serves it.
     *
     * @param version the workflow version
     */
    @Mapping(target = "name", source = "name")
    @Mapping(target = "versionNumber", source = "versionNumber")
    @Mapping(target = "content", source = "content")
    @Mapping(target = "sha256", source = "contentSha256")
    AgentWorkflowRef toWorkflowRef(AgentWorkflowVersion version);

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
     * Maps a failed workflow run of the pull request's head as a CI fix run's brief serves it. Kazan stores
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
    @Mapping(target = "boardId", source = "ticket.board.id")
    AgentTicketRef toTicketRef(Ticket ticket, AgentRun run);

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
