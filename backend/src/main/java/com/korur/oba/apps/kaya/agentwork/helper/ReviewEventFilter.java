package com.korur.oba.apps.kaya.agentwork.helper;

// 1. Framework-level
import org.springframework.stereotype.Component;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.HashSet;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kaya.agentwork.constant.AgentPullRequestConstant;
import com.korur.oba.apps.kaya.agentwork.dto.projection.AgentRunOfPullRequestProjection;
import com.korur.oba.apps.kaya.agentwork.service.AgentRunQueryService;
import com.korur.oba.connect.github.dto.GithubIssueCommentPayload;
import com.korur.oba.connect.github.dto.GithubReviewCommentPayload;
import com.korur.oba.connect.github.dto.GithubReviewPayload;
import com.korur.oba.shrine.organization.entity.OrganizationMember;
import com.korur.oba.shrine.organization.service.OrganizationMemberQueryService;

/**
 * Separates the review on a pull request an agent run opened that counts for the agent from what
 * the agent may have written itself.
 *
 * A review, a diff comment or a conversation comment counts when its body does not carry the
 * agent marker and its author is no bot; a review counts only with a body or when it asks for
 * changes. The agent posts as its person, so the author alone cannot tell the agent from that
 * person: the person's own comments count, and the marker alone, never the visible first line,
 * drops the agent's. A comment that omits the marker therefore counts, and is marked as possibly
 * written by an agent when its author is the GitHub login of a person who owns an agent with a run
 * on the pull request, so whoever sends it to the agent sees which text may be the agent's.
 */
@Component
@RequiredArgsConstructor
public class ReviewEventFilter {

    private final AgentRunQueryService agentRunQueryService;
    private final OrganizationMemberQueryService organizationMemberQueryService;

    /**
     * Tells whether a text carries the marker of an agent's comment.
     *
     * @param body the text, nullable
     * @return true when the marker appears anywhere in it
     */
    public static boolean isMarked(String body) {
        return body != null && body.contains(AgentPullRequestConstant.AGENT_MARKER);
    }

    /**
     * Tells whether a review counts: it has a body or asks for changes, carries no marker and was
     * not written by a bot. An approval without a body asks the agent for nothing.
     *
     * @param review the submitted review
     * @return true when it counts
     */
    public boolean countsReview(GithubReviewPayload review) {
        boolean hasBody = review.body() != null && !review.body().isBlank();
        boolean requestsChanges = AgentPullRequestConstant.REVIEW_STATE_CHANGES_REQUESTED.equalsIgnoreCase(review.state());
        return (hasBody || requestsChanges) && countsText(review.body(), review.authorType());
    }

    /**
     * Tells whether a comment on the diff counts.
     *
     * @param comment the comment
     * @return true when it carries no marker and was not written by a bot
     */
    public boolean countsReviewComment(GithubReviewCommentPayload comment) {
        return countsText(comment.body(), comment.authorType());
    }

    /**
     * Tells whether a comment on the conversation counts.
     *
     * @param comment the comment
     * @return true when it carries no marker and was not written by a bot
     */
    public boolean countsIssueComment(GithubIssueCommentPayload comment) {
        return countsText(comment.body(), comment.authorType());
    }

    /**
     * Collects the people who own an agent with a run on the pull request: the owner of each run's
     * agent when the run was created and the agent's owner now.
     *
     * @param organizationId     organization that owns the GitHub integration
     * @param repositoryFullName repository as "owner/name"
     * @param number             pull request number
     * @return the owners' user IDs; empty when no agent run opened the pull request
     */
    public Set<UUID> agentOwnersOf(UUID organizationId, String repositoryFullName, int number) {
        Set<UUID> owners = new HashSet<>();
        for (AgentRunOfPullRequestProjection run :
                agentRunQueryService.findRunsOfPullRequest(organizationId, repositoryFullName, number)) {
            if (run.getRunAgentOwnerUserId() != null) {
                owners.add(run.getRunAgentOwnerUserId());
            }
            if (run.getCurrentAgentOwnerUserId() != null) {
                owners.add(run.getCurrentAgentOwnerUserId());
            }
        }
        return owners;
    }

    /**
     * Tells whether a counting comment may have been written by an agent: its author is the GitHub
     * login a member of the organization stated, and that member owns an agent with a run on the
     * pull request.
     *
     * @param organizationId    organization that owns the GitHub integration
     * @param authorLogin       the comment author's login, nullable for a deleted account
     * @param agentOwnerUserIds the owners from {@link #agentOwnersOf}
     * @return true when the author's text may be an agent's
     */
    public boolean isAgentPossible(UUID organizationId, String authorLogin, Set<UUID> agentOwnerUserIds) {
        if (authorLogin == null || agentOwnerUserIds.isEmpty()) {
            return false;
        }
        Optional<OrganizationMember> member =
                organizationMemberQueryService.findMemberByGithubLogin(organizationId, authorLogin);
        return member.isPresent()
                && member.get().getUser() != null
                && agentOwnerUserIds.contains(member.get().getUser().getId());
    }

    private static boolean countsText(String body, String authorType) {
        return !isMarked(body) && !AgentPullRequestConstant.AUTHOR_TYPE_BOT.equalsIgnoreCase(authorType);
    }
}
