package com.korur.oba.connect.github.mapper;

// 1. Framework-level

// 2. Third-party
import org.mapstruct.Context;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.mapstruct.Named;

// 3. Java SDK
import java.time.Instant;
import java.util.List;
import java.util.regex.Matcher;

// 4. Internal
import com.korur.oba.connect.github.constant.GithubConstant;
import com.korur.oba.connect.github.dto.GithubCommitPayload;
import com.korur.oba.connect.github.dto.GithubContributorPayload;
import com.korur.oba.connect.github.dto.GithubIssueCommentPayload;
import com.korur.oba.connect.github.dto.GithubPullRequestFilePayload;
import com.korur.oba.connect.github.dto.GithubPullRequestPagePayload;
import com.korur.oba.connect.github.dto.GithubPullRequestPayload;
import com.korur.oba.connect.github.dto.GithubPullRequestSummaryPayload;
import com.korur.oba.connect.github.dto.GithubRepositoryPayload;
import com.korur.oba.connect.github.dto.GithubReviewCommentPayload;
import com.korur.oba.connect.github.dto.GithubReviewPayload;
import com.korur.oba.connect.github.dto.GithubWorkflowJobPayload;
import com.korur.oba.connect.github.dto.GithubWorkflowRunPayload;
import com.korur.oba.connect.github.dto.api.GithubApiCommit;
import com.korur.oba.connect.github.dto.api.GithubApiIssue;
import com.korur.oba.connect.github.dto.api.GithubApiIssueComment;
import com.korur.oba.connect.github.dto.api.GithubApiIssuePullRequest;
import com.korur.oba.connect.github.dto.api.GithubApiPullRequest;
import com.korur.oba.connect.github.dto.api.GithubApiPullRequestFile;
import com.korur.oba.connect.github.dto.api.GithubApiRepository;
import com.korur.oba.connect.github.dto.api.GithubApiReview;
import com.korur.oba.connect.github.dto.api.GithubApiReviewComment;
import com.korur.oba.connect.github.dto.api.GithubApiUser;
import com.korur.oba.connect.github.dto.api.GithubApiWorkflowJob;
import com.korur.oba.connect.github.dto.api.GithubApiWorkflowRun;
import com.korur.oba.connect.github.dto.api.GithubApiWorkflowRunPullRequest;
import com.korur.oba.connect.github.enums.GithubPullRequestState;

/**
 * Maps GitHub's REST payloads to the payloads the rest of the application reads.
 *
 * The link of a pull request is built from the repository name of the installation's list and the
 * number, never taken from GitHub's html_url, so a card can only ever point at github.com. The
 * state tells draft and merged apart, which GitHub's own "open" and "closed" do not.
 */
@Mapper(componentModel = "spring")
public interface GithubPayloadMapper {

    /**
     * Maps one repository of the installation's list.
     */
    @Mapping(target = "githubRepositoryId", source = "id")
    @Mapping(target = "fullName", source = "fullName")
    @Mapping(target = "privateRepository", source = "privateRepository")
    GithubRepositoryPayload toRepositoryPayload(GithubApiRepository repository);

    /**
     * Maps the repositories of one list page.
     */
    List<GithubRepositoryPayload> toRepositoryPayloads(List<GithubApiRepository> repositories);

    /**
     * Maps one contributor of a repository. GitHub's other account fields stay out on purpose:
     * only the login is shown or searched for.
     */
    @Mapping(target = "login", source = "login")
    GithubContributorPayload toContributorPayload(GithubApiUser user);

    /**
     * Maps one pull request of the list endpoint to a picker row.
     *
     * @param pullRequest the pull request
     * @param fullName    the repository's "owner/name", for the link
     */
    @Mapping(target = "number", source = "pullRequest.number")
    @Mapping(target = "title", source = "pullRequest.title")
    @Mapping(target = "state", source = "pullRequest", qualifiedByName = "pullRequestState")
    @Mapping(target = "authorLogin", source = "pullRequest.user.login")
    @Mapping(target = "updatedAt", source = "pullRequest.updatedAt")
    @Mapping(target = "url", source = "pullRequest.number", qualifiedByName = "pullRequestUrl")
    GithubPullRequestSummaryPayload toSummaryPayload(GithubApiPullRequest pullRequest, @Context String fullName);

    /**
     * Maps one search hit to a picker row.
     *
     * @param issue    the hit, always a pull request because the query carries "is:pr"
     * @param fullName the repository's "owner/name", for the link
     */
    @Mapping(target = "number", source = "issue.number")
    @Mapping(target = "title", source = "issue.title")
    @Mapping(target = "state", source = "issue", qualifiedByName = "issueState")
    @Mapping(target = "authorLogin", source = "issue.user.login")
    @Mapping(target = "updatedAt", source = "issue.updatedAt")
    @Mapping(target = "url", source = "issue.number", qualifiedByName = "pullRequestUrl")
    GithubPullRequestSummaryPayload toSummaryPayload(GithubApiIssue issue, @Context String fullName);

    /**
     * Maps one pull request of the detail endpoint, with its branches.
     *
     * @param pullRequest the pull request
     * @param fullName    the repository's "owner/name", for the link
     */
    @Mapping(target = "number", source = "pullRequest.number")
    @Mapping(target = "title", source = "pullRequest.title")
    @Mapping(target = "state", source = "pullRequest", qualifiedByName = "pullRequestState")
    @Mapping(target = "authorLogin", source = "pullRequest.user.login")
    @Mapping(target = "updatedAt", source = "pullRequest.updatedAt")
    @Mapping(target = "url", source = "pullRequest.number", qualifiedByName = "pullRequestUrl")
    @Mapping(target = "headRef", source = "pullRequest.head.ref")
    @Mapping(target = "baseRef", source = "pullRequest.base.ref")
    @Mapping(target = "headSha", source = "pullRequest.head.sha")
    @Mapping(target = "headRepository", source = "pullRequest.head.repo.fullName")
    @Mapping(target = "changedFiles", source = "pullRequest.changedFiles")
    GithubPullRequestPayload toPullRequestPayload(GithubApiPullRequest pullRequest, @Context String fullName);

    /**
     * Turns a full pull request into its picker row, for a search by number.
     */
    @Mapping(target = "number", source = "number")
    @Mapping(target = "title", source = "title")
    @Mapping(target = "state", source = "state")
    @Mapping(target = "authorLogin", source = "authorLogin")
    @Mapping(target = "updatedAt", source = "updatedAt")
    @Mapping(target = "url", source = "url")
    GithubPullRequestSummaryPayload toSummaryPayload(GithubPullRequestPayload pullRequest);

    /**
     * Builds one picker page.
     *
     * @param items          the rows of the page
     * @param page           the page number, from 1
     * @param hasMore        whether a next page may hold more rows
     * @param resultsLimited whether GitHub's search found more rows than it serves
     */
    @Mapping(target = "items", source = "items")
    @Mapping(target = "page", source = "page")
    @Mapping(target = "hasMore", source = "hasMore")
    @Mapping(target = "resultsLimited", source = "resultsLimited")
    GithubPullRequestPagePayload toPagePayload(List<GithubPullRequestSummaryPayload> items, int page, boolean hasMore,
                                               boolean resultsLimited);

    /**
     * Maps one review of a pull request.
     */
    @Mapping(target = "id", source = "id")
    @Mapping(target = "authorLogin", source = "user.login")
    @Mapping(target = "authorType", source = "user.type")
    @Mapping(target = "state", source = "state")
    @Mapping(target = "body", source = "body")
    @Mapping(target = "commitId", source = "commitId")
    @Mapping(target = "htmlUrl", source = "htmlUrl")
    @Mapping(target = "submittedAt", source = "submittedAt")
    GithubReviewPayload toReviewPayload(GithubApiReview review);

    /**
     * Maps the reviews of one list page.
     */
    List<GithubReviewPayload> toReviewPayloads(List<GithubApiReview> reviews);

    /**
     * Maps one comment on the diff of a pull request.
     */
    @Mapping(target = "id", source = "id")
    @Mapping(target = "reviewId", source = "pullRequestReviewId")
    @Mapping(target = "inReplyToId", source = "inReplyToId")
    @Mapping(target = "authorLogin", source = "user.login")
    @Mapping(target = "authorType", source = "user.type")
    @Mapping(target = "body", source = "body")
    @Mapping(target = "path", source = "path")
    @Mapping(target = "commitId", source = "commitId")
    @Mapping(target = "htmlUrl", source = "htmlUrl")
    @Mapping(target = "createdAt", source = "createdAt")
    GithubReviewCommentPayload toReviewCommentPayload(GithubApiReviewComment comment);

    /**
     * Maps the diff comments of one list page.
     */
    List<GithubReviewCommentPayload> toReviewCommentPayloads(List<GithubApiReviewComment> comments);

    /**
     * Maps one comment on the conversation of a pull request.
     */
    @Mapping(target = "id", source = "id")
    @Mapping(target = "authorLogin", source = "user.login")
    @Mapping(target = "authorType", source = "user.type")
    @Mapping(target = "body", source = "body")
    @Mapping(target = "htmlUrl", source = "htmlUrl")
    @Mapping(target = "createdAt", source = "createdAt")
    GithubIssueCommentPayload toIssueCommentPayload(GithubApiIssueComment comment);

    /**
     * Maps the conversation comments of one list page.
     */
    List<GithubIssueCommentPayload> toIssueCommentPayloads(List<GithubApiIssueComment> comments);

    /**
     * Maps one workflow run, keeping only the numbers of its pull requests.
     */
    @Mapping(target = "id", source = "id")
    @Mapping(target = "name", source = "name")
    @Mapping(target = "path", source = "path")
    @Mapping(target = "event", source = "event")
    @Mapping(target = "status", source = "status")
    @Mapping(target = "conclusion", source = "conclusion")
    @Mapping(target = "headSha", source = "headSha")
    @Mapping(target = "headBranch", source = "headBranch")
    @Mapping(target = "headRepositoryFullName", source = "headRepository.fullName")
    @Mapping(target = "runAttempt", source = "runAttempt")
    @Mapping(target = "pullRequestNumbers", source = "pullRequests", qualifiedByName = "pullRequestNumbers")
    @Mapping(target = "htmlUrl", source = "htmlUrl")
    @Mapping(target = "createdAt", source = "createdAt")
    @Mapping(target = "updatedAt", source = "updatedAt")
    GithubWorkflowRunPayload toWorkflowRunPayload(GithubApiWorkflowRun workflowRun);

    /**
     * Maps the workflow runs of one list page.
     */
    List<GithubWorkflowRunPayload> toWorkflowRunPayloads(List<GithubApiWorkflowRun> workflowRuns);

    /**
     * Maps one job of a workflow run.
     */
    @Mapping(target = "id", source = "id")
    @Mapping(target = "runId", source = "runId")
    @Mapping(target = "name", source = "name")
    @Mapping(target = "status", source = "status")
    @Mapping(target = "conclusion", source = "conclusion")
    @Mapping(target = "startedAt", source = "startedAt")
    @Mapping(target = "completedAt", source = "completedAt")
    @Mapping(target = "htmlUrl", source = "htmlUrl")
    GithubWorkflowJobPayload toWorkflowJobPayload(GithubApiWorkflowJob job);

    /**
     * Maps the jobs of one list page.
     */
    List<GithubWorkflowJobPayload> toWorkflowJobPayloads(List<GithubApiWorkflowJob> jobs);

    /**
     * Maps one commit of a pull request.
     */
    @Mapping(target = "sha", source = "sha")
    @Mapping(target = "authorLogin", source = "author.login")
    @Mapping(target = "message", source = "commit.message")
    GithubCommitPayload toCommitPayload(GithubApiCommit commit);

    /**
     * Maps the commits of one list page.
     */
    List<GithubCommitPayload> toCommitPayloads(List<GithubApiCommit> commits);

    /**
     * Maps one changed file of a pull request.
     */
    @Mapping(target = "filename", source = "filename")
    @Mapping(target = "previousFilename", source = "previousFilename")
    @Mapping(target = "status", source = "status")
    @Mapping(target = "commitSha", source = "contentsUrl", qualifiedByName = "contentsCommit")
    GithubPullRequestFilePayload toFilePayload(GithubApiPullRequestFile file);

    /**
     * Maps the changed files of one list page.
     */
    List<GithubPullRequestFilePayload> toFilePayloads(List<GithubApiPullRequestFile> files);

    /**
     * Reads the commit a changed file's entry was read from out of its contents link, for example
     * 6dcb09b5b57875f334f61aebed695e2e4193db5e in
     * https://api.github.com/repos/octocat/Hello-World/contents/file1.txt?ref=6dcb09b5b57875f334f61aebed695e2e4193db5e.
     *
     * @param contentsUrl the entry's contents link, null when GitHub left it out
     * @return the commit SHA, or null when the link does not end with a full commit SHA as its ref
     */
    @Named("contentsCommit")
    default String toContentsCommit(String contentsUrl) {
        if (contentsUrl == null) {
            return null;
        }
        Matcher matcher = GithubConstant.CONTENTS_URL_COMMIT_PATTERN.matcher(contentsUrl);
        return matcher.find() ? matcher.group(1) : null;
    }

    /**
     * Keeps the numbers of a workflow run's pull requests.
     *
     * @param pullRequests GitHub's pull request list of the run, null when absent
     * @return the numbers, empty when there are none
     */
    @Named("pullRequestNumbers")
    default List<Integer> toPullRequestNumbers(List<GithubApiWorkflowRunPullRequest> pullRequests) {
        if (pullRequests == null) {
            return List.of();
        }
        return pullRequests.stream().map(GithubApiWorkflowRunPullRequest::number).toList();
    }

    /**
     * Derives the picker state of a pull request of the list or detail endpoint.
     *
     * @param pullRequest the pull request
     * @return the state
     */
    @Named("pullRequestState")
    default GithubPullRequestState toState(GithubApiPullRequest pullRequest) {
        return toState(pullRequest.state(), Boolean.TRUE.equals(pullRequest.draft()), pullRequest.mergedAt());
    }

    /**
     * Derives the picker state of a search hit, whose merge time sits in its pull request part.
     *
     * @param issue the search hit
     * @return the state
     */
    @Named("issueState")
    default GithubPullRequestState toState(GithubApiIssue issue) {
        GithubApiIssuePullRequest pullRequest = issue.pullRequest();
        return toState(issue.state(), Boolean.TRUE.equals(issue.draft()),
                pullRequest == null ? null : pullRequest.mergedAt());
    }

    /**
     * Derives the picker state: merged wins over closed, and an open draft is a draft.
     *
     * @param state    GitHub's "open" or "closed"
     * @param draft    GitHub's draft flag
     * @param mergedAt the merge time, null when not merged
     * @return the state
     */
    default GithubPullRequestState toState(String state, boolean draft, Instant mergedAt) {
        if (mergedAt != null) {
            return GithubPullRequestState.MERGED;
        }
        if (GithubConstant.STATE_OPEN.equals(state)) {
            return draft ? GithubPullRequestState.DRAFT : GithubPullRequestState.OPEN;
        }
        return GithubPullRequestState.CLOSED;
    }

    /**
     * Builds the github.com link of a pull request.
     *
     * @param number   the pull request number
     * @param fullName the repository's "owner/name"
     * @return "https://github.com/{fullName}/pull/{number}"
     */
    @Named("pullRequestUrl")
    default String toPullRequestUrl(int number, @Context String fullName) {
        return GithubConstant.WEB_BASE_URL + fullName + GithubConstant.PULL_REQUEST_URL_SEGMENT + number;
    }
}
