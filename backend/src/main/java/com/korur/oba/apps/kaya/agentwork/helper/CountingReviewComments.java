package com.korur.oba.apps.kaya.agentwork.helper;

// 1. Framework-level
import org.springframework.stereotype.Component;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

// 4. Internal
import com.korur.oba.apps.kaya.agentwork.dto.embedded.AgentReviewComment;
import com.korur.oba.apps.kaya.agentwork.entity.AgentPullRequest;
import com.korur.oba.apps.kaya.agentwork.enums.AgentReviewCommentKind;
import com.korur.oba.apps.kaya.agentwork.enums.AgentRunKind;
import com.korur.oba.apps.kaya.agentwork.enums.AgentRunState;
import com.korur.oba.apps.kaya.agentwork.repository.AgentRunRepository;
import com.korur.oba.connect.github.client.GithubClient;
import com.korur.oba.connect.github.dto.GithubIssueCommentPayload;
import com.korur.oba.connect.github.dto.GithubReviewCommentPayload;
import com.korur.oba.connect.github.dto.GithubReviewPayload;

/**
 * Reads the review on a pull request of an agent run that a person may still send to the agent:
 * the reviews, diff comments and conversation comments that {@link ReviewEventFilter} counts and
 * that were written after the ticket's newest FIX run took its comments. The ticket's runs in Kaya list
 * exactly these and a send accepts only these, so a person can never send a comment the runs page does
 * not show, nor one a FIX run already served.
 *
 * The boundary is the creation of that FIX run, not its start: a FIX run takes its comments when it
 * is queued, so a comment written while it waits to start was not sent and stays on the list. A
 * FIX run cancelled before it started served nothing and sets no boundary.
 *
 * Each comment carries the kind of the list it was read from, since each list has IDs of its own: the
 * runs page and a send name a comment by its kind and ID together.
 */
@Component
@RequiredArgsConstructor
public class CountingReviewComments {

    private final GithubClient githubClient;
    private final ReviewEventFilter reviewEventFilter;
    private final AgentRunRepository agentRunRepository;

    /**
     * Reads the counting comments on GitHub. Must run outside a transaction: it calls GitHub.
     *
     * @param pullRequest the pull request of an agent run
     * @return the comments with their kind, oldest first; GitHub gives no line for a diff comment, so line is
     *         null
     * @throws RuntimeException when GitHub cannot be read, so a caller never takes a partial list for the whole
     */
    public List<AgentReviewComment> read(AgentPullRequest pullRequest) {
        Instant boundary = agentRunRepository
                .findLatestServedCreatedAt(pullRequest.getTicketId(), AgentRunKind.FIX, AgentRunState.QUEUED)
                .orElse(null);
        String repository = pullRequest.getRepositoryFullName();
        int number = pullRequest.getNumber();
        List<Dated> found = new ArrayList<>();
        for (GithubReviewPayload review : githubClient.listReviews(repository, number)) {
            if (reviewEventFilter.countsReview(review) && isAfter(review.submittedAt(), boundary)) {
                found.add(new Dated(review.submittedAt(), new AgentReviewComment(AgentReviewCommentKind.REVIEW,
                        review.id(), review.htmlUrl(), review.authorLogin(), null, null, review.body())));
            }
        }
        for (GithubReviewCommentPayload comment : githubClient.listReviewComments(repository, number)) {
            if (reviewEventFilter.countsReviewComment(comment) && isAfter(comment.createdAt(), boundary)) {
                found.add(new Dated(comment.createdAt(), new AgentReviewComment(AgentReviewCommentKind.REVIEW_COMMENT,
                        comment.id(), comment.htmlUrl(), comment.authorLogin(), comment.path(), null,
                        comment.body())));
            }
        }
        for (GithubIssueCommentPayload comment : githubClient.listIssueComments(repository, number)) {
            if (reviewEventFilter.countsIssueComment(comment) && isAfter(comment.createdAt(), boundary)) {
                found.add(new Dated(comment.createdAt(), new AgentReviewComment(AgentReviewCommentKind.ISSUE_COMMENT,
                        comment.id(), comment.htmlUrl(), comment.authorLogin(), null, null, comment.body())));
            }
        }
        found.sort(Comparator.comparing(Dated::at, Comparator.nullsFirst(Comparator.naturalOrder())));
        return found.stream().map(Dated::comment).toList();
    }

    // A comment without a time can only be placed when no FIX run served comments yet.
    private static boolean isAfter(Instant at, Instant boundary) {
        return boundary == null || (at != null && at.isAfter(boundary));
    }

    private record Dated(Instant at, AgentReviewComment comment) {
    }
}
