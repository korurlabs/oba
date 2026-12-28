package com.korur.oba.connect.github.validator;

// 1. Framework-level
import org.springframework.stereotype.Component;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.ArrayList;
import java.util.List;

// 4. Internal
import com.korur.oba.connect.github.client.GithubReviewerClient;
import com.korur.oba.connect.github.constant.GithubConstant;
import com.korur.oba.connect.github.dto.api.GithubApiGraphqlAnswer;
import com.korur.oba.connect.github.dto.api.GithubApiGraphqlError;
import com.korur.oba.connect.github.dto.api.GithubApiMergeStateAnswer;
import com.korur.oba.connect.github.dto.api.GithubApiPullRequestAutoMerge;
import com.korur.oba.connect.github.dto.api.GithubApiReview;
import com.korur.oba.connect.github.exception.ExceptionDomainGithubError;
import com.korur.oba.connect.github.exception.GithubOutcomeUnknownException;
import com.korur.oba.connect.github.properties.GithubReviewerProperties;
import com.korur.oba.dojo.exception.enums.ExceptionInternalError;
import com.korur.oba.dojo.exception.internal.infrastructure.BadGatewayException;
import com.korur.oba.dojo.exception.internal.infrastructure.InternalServerErrorException;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;

import static com.korur.oba.connect.github.constant.validator.GithubReviewerValidatorLogConstant.*;

/**
 * Checks around a review that {@link GithubReviewerClient} posts as the reviewer account: before the post, that
 * the account's token is set and that the repository name holds an owner and a name; after it, that GitHub's
 * answer names the stored review. After auto-merge is turned on or off, that GitHub's answer holds no error. After
 * auto-merge is read, that GitHub's answer is the open pull request that was asked for.
 * Before the merge state is read, that the node ID is known; after it, that GitHub's answer is complete.
 *
 * Each failure is a server fault, not a refused request: the caller has already checked the agent, the
 * repository and the pull request. So every failure is logged at error. The token is never logged.
 */
@Component
@RequiredArgsConstructor
public class GithubReviewerValidator {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(GithubReviewerValidator.class);

    private final GithubReviewerProperties properties;
    private final LoggingService loggingService;

    /**
     * Ensures the reviewer account's token is set, so nothing is sent to GitHub without it.
     *
     * @param fullName the repository's "owner/name", for the log
     * @param number   the pull request number, for the log
     * @throws InternalServerErrorException {@link ExceptionDomainGithubError#INT_GITHUB_NOT_CONFIGURED} when the
     *                                      token is blank
     */
    public void ensureTokenSet(String fullName, int number) {
        // A blank token is a server fault: the reviewer account was never set up for this environment.
        if (!properties.isTokenSet()) {
            loggingService.error(LOG_PREFIX, LogLayer.VALIDATOR, CALL_REFUSED_NOT_CONFIGURED, fullName, number);
            throw new InternalServerErrorException(ExceptionDomainGithubError.INT_GITHUB_NOT_CONFIGURED);
        }
    }

    /**
     * Ensures the repository name is "owner/name" with both parts filled, because the review's address is built
     * from the two parts.
     *
     * @param fullName the repository's "owner/name"
     * @throws InternalServerErrorException {@link ExceptionInternalError#UNEXPECTED} for a missing name, a name
     *                                      without "/", or a blank owner or name
     */
    public void ensureOwnerAndName(String fullName) {
        // A name with both parts can become the review's address.
        if (isOwnerAndName(fullName)) {
            return;
        }
        loggingService.error(LOG_PREFIX, LogLayer.VALIDATOR, REPOSITORY_NAME_INCOMPLETE, fullName);
        throw new InternalServerErrorException(ExceptionInternalError.UNEXPECTED);
    }

    /**
     * Ensures GitHub's success answer names the review it stored. An answer without the review's ID leaves open
     * whether GitHub stored one, so it is refused as an unknown outcome and never posted again.
     *
     * @param review   GitHub's answer, null when it had no body
     * @param fullName the repository's "owner/name", for the log
     * @param number   the pull request number, for the log
     * @param headSha  the commit the review was written on, for the log
     * @throws GithubOutcomeUnknownException when the answer holds no review ID
     */
    public void ensureReviewAnswered(GithubApiReview review, String fullName, int number, String headSha) {
        // The ID is a number that cannot be null, so an answer without one reads as 0.
        if (review == null || review.id() == 0) {
            loggingService.error(LOG_PREFIX, LogLayer.VALIDATOR, REVIEW_RESPONSE_INCOMPLETE, fullName, number,
                    headSha);
            throw new GithubOutcomeUnknownException();
        }
    }

    /**
     * Ensures GitHub turned auto-merge on. GitHub answers a refused GraphQL mutation with status 200 and an
     * errors list, so the list decides; an answer without a body proves nothing and counts as refused.
     *
     * @param answer   GitHub's answer, null when it had no body
     * @param fullName the repository's "owner/name", for the log
     * @param number   the pull request number, for the log
     * @param headSha  the approved head, for the log
     * @throws BadGatewayException {@link ExceptionDomainGithubError#UPS_GITHUB_UNREACHABLE} when the answer is
     *                             missing or holds an error
     */
    public void ensureAutoMergeEnabled(GithubApiGraphqlAnswer answer, String fullName, int number, String headSha) {
        // The answer is logged whole, because its errors name what GitHub refused, such as auto-merge being off for
        // the repository.
        if (answer == null || (answer.errors() != null && !answer.errors().isEmpty())) {
            loggingService.error(LOG_PREFIX, LogLayer.VALIDATOR, AUTO_MERGE_REFUSED, fullName, number, headSha,
                    answer);
            throw new BadGatewayException(ExceptionDomainGithubError.UPS_GITHUB_UNREACHABLE);
        }
    }

    /**
     * Purpose:
     * Ensures GitHub's answer to the auto-merge read is the open pull request that was asked for.
     *
     * Bigger picture:
     * Only on that pull request does a missing auto-merge mean that it is off. An empty answer shows none either,
     * and neither does a merged pull request, which must not pass as one whose auto-merge was turned off in time.
     *
     * @docType STANDARD
     * @author Kadir Kara
     * @since 2026-12-23
     * @updated 2026-12-23
     * @param answer   GitHub's answer, null when it had no body
     * @param fullName the repository's "owner/name", for the log
     * @param number   the number of the pull request that was asked for
     * @throws BadGatewayException {@link ExceptionDomainGithubError#UPS_GITHUB_UNREACHABLE} when the answer is
     *                             missing, has no number or another one, or is not an open pull request
     */
    public void ensureAutoMergeRead(GithubApiPullRequestAutoMerge answer, String fullName, int number) {
        // Any answer but the open pull request that was asked for says nothing about its auto-merge.
        if (answer == null || answer.number() == null || answer.number() != number
                || !GithubConstant.STATE_OPEN.equals(answer.state())) {
            loggingService.error(LOG_PREFIX, LogLayer.VALIDATOR, AUTO_MERGE_READ_INCOMPLETE, fullName, number,
                    answer);
            throw new BadGatewayException(ExceptionDomainGithubError.UPS_GITHUB_UNREACHABLE);
        }
    }

    /**
     * Purpose:
     * Ensures GitHub turned auto-merge off.
     *
     * Bigger picture:
     * GitHub answers a refused GraphQL mutation with status 200 and an errors list, so the list decides. An answer
     * without a body proves nothing and counts as refused, because the pull request may then still merge by itself.
     *
     * @docType STANDARD
     * @author Kadir Kara
     * @since 2026-12-23
     * @updated 2026-12-23
     * @param answer   GitHub's answer, null when it had no body
     * @param fullName the repository's "owner/name", for the log
     * @param number   the pull request number, for the log
     * @throws BadGatewayException {@link ExceptionDomainGithubError#UPS_GITHUB_UNREACHABLE} when the answer is
     *                             missing or holds an error
     */
    public void ensureAutoMergeDisabled(GithubApiGraphqlAnswer answer, String fullName, int number) {
        // The answer is logged whole, because its errors name why GitHub left auto-merge on.
        if (answer == null || (answer.errors() != null && !answer.errors().isEmpty())) {
            loggingService.error(LOG_PREFIX, LogLayer.VALIDATOR, AUTO_MERGE_TURN_OFF_REFUSED, fullName, number,
                    answer);
            throw new BadGatewayException(ExceptionDomainGithubError.UPS_GITHUB_UNREACHABLE);
        }
    }

    /**
     * Purpose:
     * Ensures the pull request's node ID is known before its merge state is read.
     *
     * Bigger picture:
     * GitHub gives every pull request one, so a missing one fails; skipping it would hide one that is never followed.
     *
     * @docType STANDARD
     * @author oba-agent-1
     * @since 2026-12-28
     * @updated 2026-12-28
     * @param pullRequestNodeId GitHub's global node ID of the pull request
     * @param fullName          the repository's "owner/name", for the log
     * @param number            the pull request number, for the log
     * @throws BadGatewayException {@link ExceptionDomainGithubError#UPS_GITHUB_UNREACHABLE} when the ID is blank
     */
    public void ensurePullRequestNodeIdSet(String pullRequestNodeId, String fullName, int number) {
        // A blank ID names no pull request.
        if (pullRequestNodeId == null || pullRequestNodeId.isBlank()) {
            loggingService.error(LOG_PREFIX, LogLayer.VALIDATOR, MERGE_STATE_NODE_ID_MISSING, fullName, number);
            throw new BadGatewayException(ExceptionDomainGithubError.UPS_GITHUB_UNREACHABLE);
        }
    }

    /**
     * Purpose:
     * Ensures GitHub's answer to the merge state read holds no error and every part that decides about a warning.
     * The parts that decide about the merge are checked too.
     *
     * Bigger picture:
     * A missing part would read as no warning. The answer is never logged, because people outside may have written
     * parts of it: only the messages of its errors, or the name of the missing part.
     * No review decision and no auto-merge are no missing parts: GitHub answers null when there is none.
     *
     * @docType STANDARD
     * @author oba-agent-1
     * @since 2026-12-28
     * @updated 2026-12-28
     * @param answer   GitHub's answer, null when it had no body
     * @param fullName the repository's "owner/name", for the log
     * @param number   the pull request number, for the log
     * @throws BadGatewayException {@link ExceptionDomainGithubError#UPS_GITHUB_UNREACHABLE} when the answer holds an
     *                             error or lacks a part
     */
    public void ensureMergeStateRead(GithubApiMergeStateAnswer answer, String fullName, int number) {
        // Errors come first, because they explain the parts that are missing.
        if (answer != null && answer.errors() != null && !answer.errors().isEmpty()) {
            loggingService.error(LOG_PREFIX, LogLayer.VALIDATOR, MERGE_STATE_REFUSED, fullName, number,
                    findErrorMessages(answer.errors()));
            throw new BadGatewayException(ExceptionDomainGithubError.UPS_GITHUB_UNREACHABLE);
        }
        // A complete answer lacks nothing.
        String missingPart = findMissingPart(answer);
        if (missingPart != null) {
            loggingService.error(LOG_PREFIX, LogLayer.VALIDATOR, MERGE_STATE_INCOMPLETE, fullName, number, missingPart);
            throw new BadGatewayException(ExceptionDomainGithubError.UPS_GITHUB_UNREACHABLE);
        }
    }

    private static List<String> findErrorMessages(List<GithubApiGraphqlError> errors) {
        List<String> errorMessages = new ArrayList<>();
        // An empty entry in the list says nothing.
        for (GithubApiGraphqlError error : errors) {
            if (error != null) {
                errorMessages.add(error.message());
            }
        }
        return errorMessages;
    }

    /** Finds the name of the first part missing from the answer, null when the answer is complete. */
    private static String findMissingPart(GithubApiMergeStateAnswer answer) {
        // GitHub answers a null node for an ID it does not know, and one without a head for no pull request.
        if (answer == null || answer.data() == null || answer.data().node() == null) {
            return PART_NODE;
        }
        String headSha = answer.data().node().headRefOid();
        if (headSha == null || headSha.isBlank()) {
            return PART_HEAD;
        }
        String mergeStateStatus = answer.data().node().mergeStateStatus();
        if (mergeStateStatus == null || mergeStateStatus.isBlank()) {
            return PART_MERGE_STATE;
        }
        if (answer.data().node().isInMergeQueue() == null) {
            return PART_IN_MERGE_QUEUE;
        }
        GithubApiMergeStateAnswer.ReviewThreads threads = answer.data().node().reviewThreads();
        if (threads == null || threads.nodes() == null) {
            return PART_THREADS;
        }
        // Without it, unread threads would go unnoticed.
        if (threads.pageInfo() == null || threads.pageInfo().hasNextPage() == null) {
            return PART_NEXT_PAGE;
        }
        // One incomplete thread is enough, because it may be the warning; who opened a resolved one does not matter.
        for (GithubApiMergeStateAnswer.ReviewThread thread : threads.nodes()) {
            if (thread == null || thread.isResolved() == null) {
                return PART_RESOLVED;
            }
            if (!thread.isResolved() && (thread.comments() == null || thread.comments().nodes() == null)) {
                return PART_COMMENTS;
            }
        }
        return null;
    }

    /**
     * Tells whether the name has an owner and a name on both sides of the first "/".
     */
    private static boolean isOwnerAndName(String fullName) {
        // A missing name has no owner and no name.
        if (fullName == null) {
            return false;
        }
        String[] parts = fullName.split(GithubConstant.FULL_NAME_SEPARATOR, 2);
        // Both an owner and a name are needed to build the address.
        return parts.length == 2 && !parts[0].isBlank() && !parts[1].isBlank();
    }
}
