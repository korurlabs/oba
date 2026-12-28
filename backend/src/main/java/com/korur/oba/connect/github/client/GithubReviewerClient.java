package com.korur.oba.connect.github.client;

// 1. Framework-level
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;
import org.springframework.web.util.UriBuilder;

// 2. Third-party

// 3. Java SDK
import java.util.ArrayList;
import java.util.List;

// 4. Internal
import com.korur.oba.connect.github.constant.GithubConstant;
import com.korur.oba.connect.github.dto.GithubBranchRuleListPayload;
import com.korur.oba.connect.github.dto.GithubBranchRulePayload;
import com.korur.oba.connect.github.dto.GithubCheckRunListPayload;
import com.korur.oba.connect.github.dto.GithubCheckRunPayload;
import com.korur.oba.connect.github.dto.GithubMergeStatePayload;
import com.korur.oba.connect.github.dto.GithubReviewPayload;
import com.korur.oba.connect.github.dto.api.GithubApiAutoMergeRequest;
import com.korur.oba.connect.github.dto.api.GithubApiAutoMergeVariables;
import com.korur.oba.connect.github.dto.api.GithubApiBranchRule;
import com.korur.oba.connect.github.dto.api.GithubApiCheckRun;
import com.korur.oba.connect.github.dto.api.GithubApiCheckRunList;
import com.korur.oba.connect.github.dto.api.GithubApiGraphqlAnswer;
import com.korur.oba.connect.github.dto.api.GithubApiMergeStateAnswer;
import com.korur.oba.connect.github.dto.api.GithubApiPullRequestAutoMerge;
import com.korur.oba.connect.github.dto.api.GithubApiPullRequestDescription;
import com.korur.oba.connect.github.dto.api.GithubApiReview;
import com.korur.oba.connect.github.dto.api.GithubApiReviewRequest;
import com.korur.oba.connect.github.exception.ExceptionDomainGithubError;
import com.korur.oba.connect.github.exception.GithubOutcomeUnknownException;
import com.korur.oba.connect.github.helper.GithubErrorTranslator;
import com.korur.oba.connect.github.mapper.GithubPayloadMapper;
import com.korur.oba.connect.github.properties.GithubReviewerProperties;
import com.korur.oba.connect.github.validator.GithubReviewerValidator;
import com.korur.oba.dojo.exception.enums.ExceptionInternalError;
import com.korur.oba.dojo.exception.internal.infrastructure.ApplicationException;
import com.korur.oba.dojo.exception.internal.infrastructure.InternalServerErrorException;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;

import static com.korur.oba.connect.github.constant.client.GithubReviewerClientLogConstant.*;

/**
 * Posts pull request reviews as the reviewer account, a GitHub user with write access to the repositories it
 * reviews, because GitHub counts an approval toward the merge rule only from such a user. It signs in with that
 * user's token from {@link GithubReviewerProperties}, which only this backend holds, never with an App
 * installation token like {@link GithubClient} and {@link GithubApprovalsClient}. The token is never logged and
 * never part of an exception or an answer.
 *
 * It decides no access: the caller has checked the agent, the repository and the pull request. Its own checks,
 * the token, the repository name and GitHub's answer, live in {@link GithubReviewerValidator}. A failure is
 * logged and thrown as a GHB error (see {@link GithubErrorTranslator}). Posting a review is not idempotent, so a
 * post is never repeated, and one without a definite answer throws {@link GithubOutcomeUnknownException}.
 *
 * After an approval it can also turn on GitHub's auto-merge for the pull request (see {@link #enableAutoMerge}).
 * It can also read whether auto-merge is on and turn it off (see {@link #isAutoMergeOn} and
 * {@link #disableAutoMerge}), so an approval does not merge a pull request through an auto-merge turned on earlier.
 * It can also read and replace a pull request's description (see {@link #findPullRequestDescription} and
 * {@link #updatePullRequestDescription}), because only a user with write access may edit one. And it can read the
 * check runs of one name on a commit (see {@link #listCheckRuns}), so the pull request it approved is judged with
 * the access that approved it. It can also read the active rules of a branch (see {@link #listBranchRules}), which
 * tell what GitHub requires before a pull request merges into it.
 * It also reads a pull request's head, whether a code quality warning is open on it and whether it can merge (see
 * {@link #readMergeState}).
 */
public class GithubReviewerClient {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(GithubReviewerClient.class);

    private static final ParameterizedTypeReference<List<GithubApiBranchRule>> BRANCH_RULE_LIST =
            new ParameterizedTypeReference<>() {
            };

    private final RestClient restClient;
    private final GithubReviewerProperties properties;
    private final GithubPayloadMapper payloadMapper;
    private final GithubReviewerValidator githubReviewerValidator;
    private final LoggingService loggingService;

    /**
     * Creates the client.
     *
     * @param restClient              a client with the GitHub API base URL, its headers and timeouts
     * @param properties              the reviewer account's configuration
     * @param payloadMapper           maps GitHub's payloads
     * @param githubReviewerValidator checks the token, the repository name and GitHub's answer
     * @param loggingService          the logging service
     */
    public GithubReviewerClient(RestClient restClient, GithubReviewerProperties properties,
                                GithubPayloadMapper payloadMapper, GithubReviewerValidator githubReviewerValidator,
                                LoggingService loggingService) {
        this.restClient = restClient;
        this.properties = properties;
        this.payloadMapper = payloadMapper;
        this.githubReviewerValidator = githubReviewerValidator;
        this.loggingService = loggingService;
    }

    /**
     * Tells whether the reviewer account's token is set (see {@link GithubReviewerProperties#isTokenSet}).
     * {@link #createReview} may be called only when this is true.
     *
     * @return true when reviews can be posted
     */
    public boolean isTokenSet() {
        return properties.isTokenSet();
    }

    /**
     * Submits a review of a pull request on one commit, with its event and its text.
     *
     * GitHub stores the review only once it accepted the request, so an answer in the 4xx range or an unusable
     * repository name means no review was posted. Any other failure may come after GitHub stored it and throws
     * {@link GithubOutcomeUnknownException}.
     *
     * @param fullName the repository's "owner/name"
     * @param number   the pull request number
     * @param headSha  the commit the review was written on
     * @param event    "APPROVE" or "REQUEST_CHANGES"
     * @param body     the review text, Markdown
     * @return the posted review
     * @throws InternalServerErrorException  {@link ExceptionDomainGithubError#INT_GITHUB_NOT_CONFIGURED} when the
     *                                       token is blank, {@link ExceptionInternalError#UNEXPECTED} when the
     *                                       repository name is not "owner/name"; both before anything is sent
     * @throws GithubOutcomeUnknownException when GitHub timed out, the connection broke, it answered with a server
     *                                       error or its answer held no review ID
     */
    public GithubReviewPayload createReview(String fullName, int number, String headSha, String event, String body) {
        // Without the token nothing can be posted, so nothing is sent.
        githubReviewerValidator.ensureTokenSet(fullName, number);
        // The review's address needs both the owner and the name.
        githubReviewerValidator.ensureOwnerAndName(fullName);
        // The owner and the name are two path variables, because one variable would encode the "/" between them.
        String[] repositoryName = fullName.split(GithubConstant.FULL_NAME_SEPARATOR, 2);
        // Post the review once, on the commit the reviewer read: a repeated post can leave two reviews.
        GithubApiReview review = postReview(repositoryName, number, new GithubApiReviewRequest(headSha, event, body));
        // An answer without the review's ID leaves open whether GitHub stored it.
        githubReviewerValidator.ensureReviewAnswered(review, fullName, number, headSha);
        loggingService.info(LOG_PREFIX, LogLayer.CLIENT, REVIEW_CREATED, review.id(), event, headSha, number,
                fullName);
        return payloadMapper.toReviewPayload(review);
    }

    /**
     * Turns on GitHub's auto-merge for a pull request the reviewer account has just approved, so GitHub merges it,
     * or puts it in the merge queue where the base branch requires one, once the branch rules pass.
     *
     * It signs in with the reviewer account's token, because GitHub lets only people with write access to the
     * repository turn on auto-merge; the App installation tokens of {@link GithubClient} only read. The mutation
     * names the approved commit as expectedHeadOid, the head GitHub expects the pull request to have, so the merge
     * is asked for that commit and not for one pushed after the approval. It names no merge method: a merge queue
     * ignores one and merges by its own, and without a queue GitHub's default applies.
     *
     * GitHub answers a refused mutation with status 200 and an errors list, so such an answer fails as a non-2xx
     * answer does. Turning auto-merge on twice changes nothing, so no failure here is an unknown outcome.
     *
     * @param fullName          the repository's "owner/name", for the log
     * @param number            the pull request number, for the log
     * @param pullRequestNodeId GitHub's global node ID of the pull request
     * @param expectedHeadSha   the approved commit
     * @throws InternalServerErrorException {@link ExceptionDomainGithubError#INT_GITHUB_NOT_CONFIGURED} when the
     *                                      token is blank, before anything is sent
     * @throws ApplicationException         a GHB error when GitHub refused the call, answered with an error, or
     *                                      gave no answer
     */
    public void enableAutoMerge(String fullName, int number, String pullRequestNodeId, String expectedHeadSha) {
        // Without the token nothing can be sent, so nothing is sent.
        githubReviewerValidator.ensureTokenSet(fullName, number);
        // Ask GitHub to merge the pull request at the approved head once its rules pass.
        GithubApiGraphqlAnswer answer = postAutoMerge(fullName, number, new GithubApiAutoMergeRequest(
                GithubConstant.ENABLE_AUTO_MERGE_MUTATION,
                new GithubApiAutoMergeVariables(pullRequestNodeId, expectedHeadSha)), GithubApiGraphqlAnswer.class);
        // A refused mutation still answers 200, so the answer's errors decide.
        githubReviewerValidator.ensureAutoMergeEnabled(answer, fullName, number, expectedHeadSha);
        loggingService.info(LOG_PREFIX, LogLayer.CLIENT, AUTO_MERGE_ENABLED, number, fullName, expectedHeadSha);
    }

    /**
     * Purpose:
     * Tells whether GitHub's auto-merge is on for an open pull request.
     *
     * Bigger picture:
     * Auto-merge stays on when a newer commit is pushed, so an approval can merge a commit it was never turned on
     * for. This answer tells whether it has to be turned off with {@link #disableAutoMerge}. An answer that is not
     * the open pull request asked for fails instead of reading as off.
     *
     * @docType STANDARD
     * @author Kadir Kara
     * @since 2026-12-23
     * @updated 2026-12-23
     * @param fullName the repository's "owner/name"
     * @param number   the pull request number
     * @return true when auto-merge is on
     * @throws InternalServerErrorException {@link ExceptionDomainGithubError#INT_GITHUB_NOT_CONFIGURED} when the
     *                                      token is blank, {@link ExceptionInternalError#UNEXPECTED} when the
     *                                      repository name is not "owner/name"; both before anything is sent
     * @throws ApplicationException         a GHB error when GitHub refused the call, answered with an error or
     *                                      with anything but the open pull request, or gave no answer
     */
    public boolean isAutoMergeOn(String fullName, int number) {
        loggingService.observe(LOG_PREFIX, LogLayer.CLIENT, AUTO_MERGE_READING, number, fullName);
        // Without the token nothing can be read, so nothing is sent.
        githubReviewerValidator.ensureTokenSet(fullName, number);
        // The pull request's address needs both the owner and the name.
        githubReviewerValidator.ensureOwnerAndName(fullName);
        // The owner and the name are two path variables, because one variable would encode the "/" between them.
        String[] repositoryName = fullName.split(GithubConstant.FULL_NAME_SEPARATOR, 2);
        // Read the pull request and keep only what tells whether auto-merge is on.
        GithubApiPullRequestAutoMerge pullRequest = getAutoMerge(fullName, repositoryName, number);
        // Only the open pull request that was asked for can say that auto-merge is off.
        githubReviewerValidator.ensureAutoMergeRead(pullRequest, fullName, number);
        // GitHub names the auto-merge only while it is on.
        boolean autoMergeOn = pullRequest.autoMerge() != null;
        loggingService.observe(LOG_PREFIX, LogLayer.CLIENT, AUTO_MERGE_READ, number, fullName, autoMergeOn);
        return autoMergeOn;
    }

    /**
     * Purpose:
     * Turns off GitHub's auto-merge for a pull request, so a person decides whether it merges.
     *
     * Bigger picture:
     * It signs in with the reviewer account's token, as {@link #enableAutoMerge} does. The mutation names only the
     * pull request, so it turns auto-merge off whichever commit it was turned on for. GitHub answers a refused
     * mutation with status 200 and an errors list, so such an answer fails as a non-2xx answer does. It does not
     * take a pull request out of the merge queue.
     *
     * @docType STANDARD
     * @author Kadir Kara
     * @since 2026-12-23
     * @updated 2026-12-23
     * @param fullName          the repository's "owner/name", for the log
     * @param number            the pull request number, for the log
     * @param pullRequestNodeId GitHub's global node ID of the pull request
     * @throws InternalServerErrorException {@link ExceptionDomainGithubError#INT_GITHUB_NOT_CONFIGURED} when the
     *                                      token is blank, before anything is sent
     * @throws ApplicationException         a GHB error when GitHub refused the call, answered with an error, or
     *                                      gave no answer
     */
    public void disableAutoMerge(String fullName, int number, String pullRequestNodeId) {
        loggingService.observe(LOG_PREFIX, LogLayer.CLIENT, AUTO_MERGE_DISABLING, number, fullName);
        // Without the token nothing can be sent, so nothing is sent.
        githubReviewerValidator.ensureTokenSet(fullName, number);
        // Ask GitHub to stop merging the pull request by itself; turning auto-merge off names no head.
        GithubApiGraphqlAnswer answer = postAutoMerge(fullName, number, new GithubApiAutoMergeRequest(
                GithubConstant.DISABLE_AUTO_MERGE_MUTATION,
                new GithubApiAutoMergeVariables(pullRequestNodeId, null)), GithubApiGraphqlAnswer.class);
        // A refused mutation still answers 200, so the answer's errors decide.
        githubReviewerValidator.ensureAutoMergeDisabled(answer, fullName, number);
        loggingService.info(LOG_PREFIX, LogLayer.CLIENT, AUTO_MERGE_DISABLED, number, fullName);
    }

    /**
     * Purpose:
     * Reads the head of a pull request, whether a warning of GitHub's code quality analysis is open on it, and what
     * GitHub says about merging it.
     *
     * Bigger picture:
     * Such a warning is an unresolved review thread the analysis started, which can block a merge without a failing
     * check. Only the first 100 threads are read, so "not open" proves nothing when GitHub has more; that is logged.
     *
     * @docType STANDARD
     * @author oba-agent-1
     * @since 2026-12-28
     * @updated 2026-12-28
     * @param fullName          the repository's "owner/name", for the log
     * @param number            the pull request number, for the log
     * @param pullRequestNodeId GitHub's global node ID of the pull request
     * @return the head, whether a code quality warning is open, and the approval, merge state, auto-merge and queue
     * @throws InternalServerErrorException {@link ExceptionDomainGithubError#INT_GITHUB_NOT_CONFIGURED} when the
     *                                      token is blank, before anything is sent
     * @throws ApplicationException         a GHB error when the node ID is missing, before anything is sent, or when
     *                                      GitHub refused the call, gave no answer or an incomplete one
     */
    public GithubMergeStatePayload readMergeState(String fullName, int number, String pullRequestNodeId) {
        loggingService.observe(LOG_PREFIX, LogLayer.CLIENT, MERGE_STATE_READING, number, fullName);
        // Without the token nothing can be read, so nothing is sent.
        githubReviewerValidator.ensureTokenSet(fullName, number);
        // Without its node ID GitHub cannot find the pull request.
        githubReviewerValidator.ensurePullRequestNodeIdSet(pullRequestNodeId, fullName, number);
        // Read the head, the merge state and the review threads; a read names no expected head.
        GithubApiMergeStateAnswer answer = postAutoMerge(fullName, number, new GithubApiAutoMergeRequest(
                GithubConstant.MERGE_STATE_QUERY,
                new GithubApiAutoMergeVariables(pullRequestNodeId, null)), GithubApiMergeStateAnswer.class);
        // A partial answer could hide a warning, so only a complete one is judged.
        githubReviewerValidator.ensureMergeStateRead(answer, fullName, number);
        GithubApiMergeStateAnswer.PullRequest pullRequest = answer.data().node();
        GithubApiMergeStateAnswer.ReviewThreads threads = pullRequest.reviewThreads();
        // A resolved thread needs nothing more, so only the unresolved ones count.
        List<GithubApiMergeStateAnswer.ReviewThread> unresolvedThreads = selectUnresolvedThreads(threads.nodes());
        // The analysis writes as a bot, so a person's thread is never a warning.
        List<String> botLogins = findBotsThatOpened(unresolvedThreads);
        // Only a thread of the analysis itself is a warning, not one of another bot.
        boolean warningOpen = isCodeQualityWarningOpen(botLogins);
        // Threads left unread may still hold a warning.
        reportUnreadThreads(threads, warningOpen, fullName, number);
        // GitHub gives no decision when no review is required, which is no approval.
        boolean approved = GithubConstant.REVIEW_DECISION_APPROVED.equals(pullRequest.reviewDecision());
        // GitHub names an auto-merge only while it is on.
        boolean autoMergeOn = pullRequest.autoMergeRequest() != null;
        // The counts show a bot login that is not recognised, which would otherwise look like no warning; the
        // merge state shows why a pull request does not merge.
        loggingService.info(LOG_PREFIX, LogLayer.CLIENT, MERGE_STATE_READ, number, fullName, unresolvedThreads.size(),
                botLogins.size(), warningOpen, pullRequest.mergeStateStatus(), autoMergeOn,
                pullRequest.isInMergeQueue());
        return new GithubMergeStatePayload(pullRequest.headRefOid(), warningOpen, approved,
                pullRequest.mergeStateStatus(), autoMergeOn, pullRequest.isInMergeQueue());
    }

    /**
     * Reads the description of a pull request with the reviewer account's token, so a description that this client
     * is about to replace is read with the same access that replaces it.
     *
     * @param fullName the repository's "owner/name"
     * @param number   the pull request number
     * @return the description, Markdown; null when the pull request has none
     * @throws InternalServerErrorException {@link ExceptionDomainGithubError#INT_GITHUB_NOT_CONFIGURED} when the
     *                                      token is blank, {@link ExceptionInternalError#UNEXPECTED} when the
     *                                      repository name is not "owner/name"; both before anything is sent
     * @throws ApplicationException         a GHB error when GitHub refused the call, answered with an error, or
     *                                      gave no answer
     */
    public String findPullRequestDescription(String fullName, int number) {
        // Without the token nothing can be read, so nothing is sent.
        githubReviewerValidator.ensureTokenSet(fullName, number);
        // The pull request's address needs both the owner and the name.
        githubReviewerValidator.ensureOwnerAndName(fullName);
        // The owner and the name are two path variables, because one variable would encode the "/" between them.
        String[] repositoryName = fullName.split(GithubConstant.FULL_NAME_SEPARATOR, 2);
        // Read the pull request and keep only its description.
        return getDescription(fullName, repositoryName, number);
    }

    /**
     * Replaces the description of a pull request with the reviewer account's token, because GitHub lets only people
     * with write access to the repository edit a pull request; the App installation tokens of {@link GithubClient}
     * only read. Only the description is sent, so the title, the state and the base branch stay as they are.
     * Sending the same description twice changes nothing, so no failure here is an unknown outcome.
     *
     * @param fullName    the repository's "owner/name"
     * @param number      the pull request number
     * @param description the new description, Markdown
     * @throws InternalServerErrorException {@link ExceptionDomainGithubError#INT_GITHUB_NOT_CONFIGURED} when the
     *                                      token is blank, {@link ExceptionInternalError#UNEXPECTED} when the
     *                                      repository name is not "owner/name"; both before anything is sent
     * @throws ApplicationException         a GHB error when GitHub refused the call, answered with an error, or
     *                                      gave no answer
     */
    public void updatePullRequestDescription(String fullName, int number, String description) {
        // Without the token nothing can be sent, so nothing is sent.
        githubReviewerValidator.ensureTokenSet(fullName, number);
        // The pull request's address needs both the owner and the name.
        githubReviewerValidator.ensureOwnerAndName(fullName);
        // The owner and the name are two path variables, because one variable would encode the "/" between them.
        String[] repositoryName = fullName.split(GithubConstant.FULL_NAME_SEPARATOR, 2);
        // Send only the description, so nothing else of the pull request changes.
        patchDescription(fullName, repositoryName, number, new GithubApiPullRequestDescription(description));
        loggingService.info(LOG_PREFIX, LogLayer.CLIENT, DESCRIPTION_UPDATED, number, fullName);
    }

    /**
     * Reads the check runs of one name that one GitHub App posted on a commit, with the reviewer account's token,
     * such as the runs of a workflow job that judges every pull request. GitHub lets a classic token read them on a
     * public repository without an added scope; only a private repository needs the repo scope
     * (https://docs.github.com/en/rest/checks/runs#list-check-runs-for-a-git-reference).
     *
     * GitHub answers with its default filter, the latest runs, and GitHub Actions gives every workflow run a check
     * suite of its own, so a commit that several workflow runs judged carries one run of the job for each of them,
     * a cancelled one included. GitHub is asked for the app's runs only, and a run another app posted is left out
     * all the same, because any app with checks access can post a run of the same name. One page of
     * {@link GithubConstant#ACTIVITY_PER_PAGE} runs is read; a commit with more runs of that name is answered as
     * incomplete, because the runs left out may not have passed.
     *
     * @param fullName  the repository's "owner/name"
     * @param number    the pull request number, for the log
     * @param headSha   the commit
     * @param checkName the check run's name, for a workflow job the job's name
     * @param appId     the ID of the GitHub App whose runs count, for a workflow job
     *                  {@link GithubConstant#GITHUB_ACTIONS_APP_ID}
     * @return the check runs of that app with what each concluded, without any when the commit has none of that
     *         name
     * @throws InternalServerErrorException {@link ExceptionDomainGithubError#INT_GITHUB_NOT_CONFIGURED} when the
     *                                      token is blank, {@link ExceptionInternalError#UNEXPECTED} when the
     *                                      repository name is not "owner/name"; both before anything is sent
     * @throws ApplicationException         a GHB error when GitHub refused the call, answered with an error, or
     *                                      gave no answer
     */
    public GithubCheckRunListPayload listCheckRuns(String fullName, int number, String headSha, String checkName,
                                                   long appId) {
        // Without the token nothing can be read, so nothing is sent.
        githubReviewerValidator.ensureTokenSet(fullName, number);
        // The commit's address needs both the owner and the name.
        githubReviewerValidator.ensureOwnerAndName(fullName);
        // The owner and the name are two path variables, because one variable would encode the "/" between them.
        String[] repositoryName = fullName.split(GithubConstant.FULL_NAME_SEPARATOR, 2);
        // Read the commit's runs of that name by that app and keep what each concluded.
        return getCheckRuns(fullName, repositoryName, number, headSha, checkName, appId);
    }

    /**
     * Purpose:
     * Reads the active rules of a branch, from the repository's and the organization's rulesets, with the reviewer
     * account's token.
     *
     * Bigger picture:
     * It only reads; what the rules mean for a pull request is the caller's decision. One page of
     * {@link GithubConstant#ACTIVITY_PER_PAGE} rules is read. GitHub gives no total, so a full page is answered as
     * incomplete. A rule GitHub sent without a type is kept with a null type, so the caller sees that a rule is
     * unknown.
     *
     * @docType STANDARD
     * @author oba-agent-1
     * @since 2026-12-28
     * @updated 2026-12-28
     * @param fullName the repository's "owner/name"
     * @param number   the pull request number, for the log
     * @param branch   the branch's name, without "refs/heads/"
     * @return the rules in GitHub's order, without any when the branch has none
     * @throws InternalServerErrorException {@link ExceptionDomainGithubError#INT_GITHUB_NOT_CONFIGURED} when the
     *                                      token is blank, {@link ExceptionInternalError#UNEXPECTED} when the
     *                                      repository name is not "owner/name"; both before anything is sent
     * @throws ApplicationException         a GHB error when GitHub refused the call, answered with an error, or
     *                                      gave no answer
     */
    public GithubBranchRuleListPayload listBranchRules(String fullName, int number, String branch) {
        loggingService.observe(LOG_PREFIX, LogLayer.CLIENT, BRANCH_RULES_READING, branch, number, fullName);
        // Without the token nothing can be read, so nothing is sent.
        githubReviewerValidator.ensureTokenSet(fullName, number);
        // The branch's address needs both the owner and the name.
        githubReviewerValidator.ensureOwnerAndName(fullName);
        // The owner and the name are two path variables, because one variable would encode the "/" between them.
        String[] repositoryName = fullName.split(GithubConstant.FULL_NAME_SEPARATOR, 2);
        // Read one page of the rules that are active on the branch.
        List<GithubApiBranchRule> activeRules = getBranchRules(fullName, repositoryName, number, branch);
        // Keep what each rule requires, and whether rules may be missing.
        GithubBranchRuleListPayload branchRules = buildBranchRuleList(activeRules);
        loggingService.observe(LOG_PREFIX, LogLayer.CLIENT, BRANCH_RULES_READ, branch, number, fullName,
                branchRules.rules().size(), branchRules.complete());
        return branchRules;
    }

    /**
     * Sends the review with the reviewer account's token. Only an answer in the 4xx range proves GitHub stored
     * no review; a server error or a call without an answer may have stored one.
     */
    private GithubApiReview postReview(String[] repositoryName, int number, GithubApiReviewRequest request) {
        String fullName = repositoryName[0] + GithubConstant.FULL_NAME_SEPARATOR + repositoryName[1];
        try {
            return restClient.post()
                    .uri(GithubConstant.PATH_PULL_REQUEST_REVIEWS, repositoryName[0], repositoryName[1], number)
                    .headers((HttpHeaders headers) -> headers.setBearerAuth(properties.getToken().trim()))
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(request)
                    .retrieve()
                    .body(GithubApiReview.class);
        } catch (RestClientResponseException exception) {
            loggingService.error(LOG_PREFIX, LogLayer.CLIENT, CALL_FAILED_STATUS, exception, fullName, number,
                    exception.getStatusCode().value());
            // A refusal proves no review was stored; anything else may have stored one.
            if (exception.getStatusCode().is4xxClientError()) {
                throw GithubErrorTranslator.fromResponse(exception);
            }
            throw new GithubOutcomeUnknownException();
        } catch (RestClientException exception) {
            loggingService.error(LOG_PREFIX, LogLayer.CLIENT, CALL_FAILED_IO, exception, fullName, number);
            throw new GithubOutcomeUnknownException();
        }
    }

    /**
     * Sends a GraphQL request with the reviewer account's token. A non-2xx answer is translated as GitHub's
     * other answers are, and a call without an answer is unreachable.
     */
    private <T> T postAutoMerge(String fullName, int number, GithubApiAutoMergeRequest request, Class<T> answerType) {
        try {
            return restClient.post()
                    .uri(GithubConstant.PATH_GRAPHQL)
                    .headers((HttpHeaders headers) -> headers.setBearerAuth(properties.getToken().trim()))
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(request)
                    .retrieve()
                    .body(answerType);
        } catch (RestClientResponseException exception) {
            loggingService.error(LOG_PREFIX, LogLayer.CLIENT, CALL_FAILED_STATUS, exception, fullName, number,
                    exception.getStatusCode().value());
            throw GithubErrorTranslator.fromResponse(exception);
        } catch (RestClientException exception) {
            loggingService.error(LOG_PREFIX, LogLayer.CLIENT, CALL_FAILED_IO, exception, fullName, number);
            throw GithubErrorTranslator.unreachable();
        }
    }

    private List<GithubApiMergeStateAnswer.ReviewThread> selectUnresolvedThreads(
            List<GithubApiMergeStateAnswer.ReviewThread> threads) {
        List<GithubApiMergeStateAnswer.ReviewThread> unresolvedThreads = new ArrayList<>();
        // Keep every thread that still waits for an answer.
        for (GithubApiMergeStateAnswer.ReviewThread thread : threads) {
            if (!thread.isResolved()) {
                unresolvedThreads.add(thread);
            }
        }
        return unresolvedThreads;
    }

    /** Finds the login of the bot behind each thread a bot opened. The type decides, because a login alone does not. */
    private List<String> findBotsThatOpened(List<GithubApiMergeStateAnswer.ReviewThread> threads) {
        List<String> botLogins = new ArrayList<>();
        // The query reads only the comment that opened each thread; a thread can have none, and a comment no author.
        for (GithubApiMergeStateAnswer.ReviewThread thread : threads) {
            for (GithubApiMergeStateAnswer.Comment comment : thread.comments().nodes()) {
                if (comment != null && comment.author() != null
                        && GithubConstant.AUTHOR_TYPE_BOT.equals(comment.author().type())) {
                    botLogins.add(comment.author().login());
                }
            }
        }
        return botLogins;
    }

    private boolean isCodeQualityWarningOpen(List<String> botLogins) {
        return botLogins.contains(GithubConstant.CODE_QUALITY_LOGIN)
                || botLogins.contains(GithubConstant.CODE_QUALITY_LOGIN + GithubConstant.BOT_LOGIN_SUFFIX);
    }

    private void reportUnreadThreads(GithubApiMergeStateAnswer.ReviewThreads threads, boolean warningOpen,
                                     String fullName, int number) {
        // A warning that was found stands, whatever the unread threads hold.
        if (!warningOpen && threads.pageInfo().hasNextPage()) {
            loggingService.warn(LOG_PREFIX, LogLayer.CLIENT, MERGE_STATE_THREADS_UNREAD, number, fullName,
                    threads.nodes().size());
        }
    }

    /**
     * Purpose:
     * Reads the pull request with the reviewer account's token and keeps its number, state and auto-merge.
     *
     * Bigger picture:
     * A non-2xx answer is translated as GitHub's other answers are, and a call without an answer is unreachable.
     *
     * @docType STANDARD
     * @author Kadir Kara
     * @since 2026-12-23
     * @updated 2026-12-23
     * @param fullName       the repository's "owner/name", for the log
     * @param repositoryName the owner and the name
     * @param number         the pull request number
     * @return GitHub's answer, null when it had no body
     * @throws ApplicationException a GHB error when GitHub refused the call, answered with an error, or gave no
     *                              answer
     */
    private GithubApiPullRequestAutoMerge getAutoMerge(String fullName, String[] repositoryName, int number) {
        try {
            return restClient.get()
                    .uri(GithubConstant.PATH_PULL_REQUEST, repositoryName[0], repositoryName[1], number)
                    .headers((HttpHeaders headers) -> headers.setBearerAuth(properties.getToken().trim()))
                    .retrieve()
                    .body(GithubApiPullRequestAutoMerge.class);
        } catch (RestClientResponseException exception) {
            loggingService.error(LOG_PREFIX, LogLayer.CLIENT, CALL_FAILED_STATUS, exception, fullName, number,
                    exception.getStatusCode().value());
            throw GithubErrorTranslator.fromResponse(exception);
        } catch (RestClientException exception) {
            loggingService.error(LOG_PREFIX, LogLayer.CLIENT, CALL_FAILED_IO, exception, fullName, number);
            throw GithubErrorTranslator.unreachable();
        }
    }

    /**
     * Reads the pull request with the reviewer account's token and answers its description. A non-2xx answer is
     * translated as GitHub's other answers are, and a call without an answer is unreachable.
     */
    private String getDescription(String fullName, String[] repositoryName, int number) {
        try {
            GithubApiPullRequestDescription pullRequest = restClient.get()
                    .uri(GithubConstant.PATH_PULL_REQUEST, repositoryName[0], repositoryName[1], number)
                    .headers((HttpHeaders headers) -> headers.setBearerAuth(properties.getToken().trim()))
                    .retrieve()
                    .body(GithubApiPullRequestDescription.class);
            // An answer without a body holds no description.
            if (pullRequest == null) {
                return null;
            }
            return pullRequest.body();
        } catch (RestClientResponseException exception) {
            loggingService.error(LOG_PREFIX, LogLayer.CLIENT, CALL_FAILED_STATUS, exception, fullName, number,
                    exception.getStatusCode().value());
            throw GithubErrorTranslator.fromResponse(exception);
        } catch (RestClientException exception) {
            loggingService.error(LOG_PREFIX, LogLayer.CLIENT, CALL_FAILED_IO, exception, fullName, number);
            throw GithubErrorTranslator.unreachable();
        }
    }

    /**
     * Reads one page of the commit's check runs of that name by that app with the reviewer account's token and
     * answers what each concluded, marked incomplete when GitHub counts more runs than the page holds. A non-2xx
     * answer is translated as GitHub's other answers are, and a call without an answer is unreachable.
     */
    private GithubCheckRunListPayload getCheckRuns(String fullName, String[] repositoryName, int number,
                                                   String headSha, String checkName, long appId) {
        try {
            GithubApiCheckRunList list = restClient.get()
                    .uri((UriBuilder builder) -> builder.path(GithubConstant.PATH_COMMIT_CHECK_RUNS)
                            .queryParam(GithubConstant.PARAM_CHECK_NAME, checkName)
                            .queryParam(GithubConstant.PARAM_APP_ID, appId)
                            .queryParam(GithubConstant.PARAM_PER_PAGE, GithubConstant.ACTIVITY_PER_PAGE)
                            .build(repositoryName[0], repositoryName[1], headSha))
                    .headers((HttpHeaders headers) -> headers.setBearerAuth(properties.getToken().trim()))
                    .retrieve()
                    .body(GithubApiCheckRunList.class);
            // An answer without a body or without a list holds no run.
            if (list == null || list.checkRuns() == null) {
                return new GithubCheckRunListPayload(List.of(), true);
            }
            List<GithubCheckRunPayload> checkRuns = new ArrayList<>();
            // Keep what every run of that app on the page concluded, in GitHub's order.
            for (GithubApiCheckRun checkRun : list.checkRuns()) {
                // A run another app posted, or one that names no app, is not the app's verdict.
                if (checkRun.app() == null || checkRun.app().id() == null || checkRun.app().id() != appId) {
                    continue;
                }
                checkRuns.add(new GithubCheckRunPayload(checkRun.conclusion()));
            }
            // GitHub counts the runs its own filter kept, so the page as GitHub sent it tells whether runs are missing.
            return new GithubCheckRunListPayload(checkRuns, list.totalCount() <= list.checkRuns().size());
        } catch (RestClientResponseException exception) {
            loggingService.error(LOG_PREFIX, LogLayer.CLIENT, CALL_FAILED_STATUS, exception, fullName, number,
                    exception.getStatusCode().value());
            throw GithubErrorTranslator.fromResponse(exception);
        } catch (RestClientException exception) {
            loggingService.error(LOG_PREFIX, LogLayer.CLIENT, CALL_FAILED_IO, exception, fullName, number);
            throw GithubErrorTranslator.unreachable();
        }
    }

    /**
     * Purpose:
     * Reads one page of the branch's active rules with the reviewer account's token.
     *
     * Bigger picture:
     * The branch is a path variable, so a "/" or any other character in its name is encoded and cannot change the
     * address. A non-2xx answer is translated as GitHub's other answers are, and a call without an answer is
     * unreachable.
     *
     * @docType STANDARD
     * @author oba-agent-1
     * @since 2026-12-28
     * @updated 2026-12-28
     * @param fullName       the repository's "owner/name", for the log
     * @param repositoryName the owner and the name
     * @param number         the pull request number, for the log
     * @param branch         the branch's name
     * @return GitHub's answer, null when it had no body
     * @throws ApplicationException a GHB error when GitHub refused the call, answered with an error, or gave no
     *                              answer
     */
    private List<GithubApiBranchRule> getBranchRules(String fullName, String[] repositoryName, int number,
                                                     String branch) {
        try {
            return restClient.get()
                    .uri((UriBuilder builder) -> builder.path(GithubConstant.PATH_BRANCH_RULES)
                            .queryParam(GithubConstant.PARAM_PER_PAGE, GithubConstant.ACTIVITY_PER_PAGE)
                            .build(repositoryName[0], repositoryName[1], branch))
                    .headers((HttpHeaders headers) -> headers.setBearerAuth(properties.getToken().trim()))
                    .retrieve()
                    .body(BRANCH_RULE_LIST);
        } catch (RestClientResponseException exception) {
            loggingService.error(LOG_PREFIX, LogLayer.CLIENT, CALL_FAILED_STATUS, exception, fullName, number,
                    exception.getStatusCode().value());
            throw GithubErrorTranslator.fromResponse(exception);
        } catch (RestClientException exception) {
            loggingService.error(LOG_PREFIX, LogLayer.CLIENT, CALL_FAILED_IO, exception, fullName, number);
            throw GithubErrorTranslator.unreachable();
        }
    }

    /**
     * Purpose:
     * Puts together the rules the caller gets: one for each entry GitHub sent, in its order.
     *
     * Bigger picture:
     * No entry is dropped, because a rule that cannot be read still applies to the branch. A setting GitHub did not
     * give reads as not set.
     *
     * @docType STANDARD
     * @author oba-agent-1
     * @since 2026-12-28
     * @updated 2026-12-28
     * @param activeRules the page as GitHub sent it; null when the answer had no body
     * @return the rules, marked incomplete when the page is full
     */
    private static GithubBranchRuleListPayload buildBranchRuleList(List<GithubApiBranchRule> activeRules) {
        // An answer without a body holds no rule.
        if (activeRules == null) {
            return new GithubBranchRuleListPayload(List.of(), true);
        }
        List<GithubBranchRulePayload> rules = new ArrayList<>();
        // Keep every entry of the page, in GitHub's order.
        for (GithubApiBranchRule activeRule : activeRules) {
            // An empty entry is a rule of which nothing is known.
            if (activeRule == null) {
                rules.add(new GithubBranchRulePayload(null, false, 0, 0, false, false));
                continue;
            }
            GithubApiBranchRule.Parameters settings = activeRule.parameters();
            // A rule without settings is known by its type alone.
            if (settings == null) {
                rules.add(new GithubBranchRulePayload(activeRule.type(), false, 0, 0, false, false));
                continue;
            }
            int requiredStatusCheckCount = 0;
            // Only a rule on status checks lists the checks that must pass.
            if (settings.requiredStatusChecks() != null) {
                requiredStatusCheckCount = settings.requiredStatusChecks().size();
            }
            int requiredApprovingReviewCount = 0;
            // Only a pull request rule says how many approvals are needed.
            if (settings.requiredApprovingReviewCount() != null) {
                requiredApprovingReviewCount = settings.requiredApprovingReviewCount();
            }
            rules.add(new GithubBranchRulePayload(activeRule.type(),
                    Boolean.TRUE.equals(settings.strictRequiredStatusChecksPolicy()), requiredStatusCheckCount,
                    requiredApprovingReviewCount, Boolean.TRUE.equals(settings.dismissStaleReviewsOnPush()),
                    Boolean.TRUE.equals(settings.requireLastPushApproval())));
        }
        // A full page may be cut off, because GitHub does not say how many rules there are.
        return new GithubBranchRuleListPayload(rules, activeRules.size() < GithubConstant.ACTIVITY_PER_PAGE);
    }

    /**
     * Sends the new description with the reviewer account's token. A non-2xx answer is translated as GitHub's other
     * answers are, and a call without an answer is unreachable.
     */
    private void patchDescription(String fullName, String[] repositoryName, int number,
                                  GithubApiPullRequestDescription request) {
        try {
            restClient.patch()
                    .uri(GithubConstant.PATH_PULL_REQUEST, repositoryName[0], repositoryName[1], number)
                    .headers((HttpHeaders headers) -> headers.setBearerAuth(properties.getToken().trim()))
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(request)
                    .retrieve()
                    .toBodilessEntity();
        } catch (RestClientResponseException exception) {
            loggingService.error(LOG_PREFIX, LogLayer.CLIENT, CALL_FAILED_STATUS, exception, fullName, number,
                    exception.getStatusCode().value());
            throw GithubErrorTranslator.fromResponse(exception);
        } catch (RestClientException exception) {
            loggingService.error(LOG_PREFIX, LogLayer.CLIENT, CALL_FAILED_IO, exception, fullName, number);
            throw GithubErrorTranslator.unreachable();
        }
    }
}
