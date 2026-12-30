package com.korur.oba.connect.github.client;

// 1. Framework-level
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;
import org.springframework.web.util.UriBuilder;

// 2. Third-party

// 3. Java SDK
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.Function;

// 4. Internal
import com.korur.oba.connect.github.constant.GithubConstant;
import com.korur.oba.connect.github.dto.GithubApprovalCheckRunListPayload;
import com.korur.oba.connect.github.dto.GithubApprovalCheckRunPayload;
import com.korur.oba.connect.github.dto.GithubComparisonPayload;
import com.korur.oba.connect.github.dto.GithubPullRequestFilePayload;
import com.korur.oba.connect.github.dto.api.GithubApiCheckRun;
import com.korur.oba.connect.github.dto.api.GithubApiCheckRunList;
import com.korur.oba.connect.github.dto.api.GithubApiCheckRunRequest;
import com.korur.oba.connect.github.dto.api.GithubApiComparison;
import com.korur.oba.connect.github.enums.GithubTokenScope;
import com.korur.oba.connect.github.exception.ExceptionDomainGithubError;
import com.korur.oba.connect.github.exception.GithubOutcomeUnknownException;
import com.korur.oba.connect.github.helper.GithubErrorTranslator;
import com.korur.oba.connect.github.mapper.GithubPayloadMapper;
import com.korur.oba.connect.github.properties.GithubApprovalsProperties;
import com.korur.oba.dojo.exception.enums.ExceptionInternalError;
import com.korur.oba.dojo.exception.internal.infrastructure.InternalServerErrorException;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;

import static com.korur.oba.connect.github.constant.client.GithubApprovalsClientLogConstant.*;

/**
 * Posts and lists the "Kazan human approval" check runs as the approvals GitHub App, the only App a
 * ruleset accepts that check from. It is kept apart from {@link GithubClient}, which reads pull requests
 * as another App, so the reading App's key cannot post the required check. A check run token holds
 * Checks write and Metadata read only ({@link GithubTokenScope#CHECKS}).
 *
 * The five other checks it posts fail on the head of an agent's pull request: "Skills merge conflict",
 * "Skills branch behind", "Skills agent configuration", "Skills push check" and "Skills code quality". Their names
 * differ, and every lookup of an approval compares the name, so none can pass for an approval.
 *
 * It also compares two commits of a repository, which needs Contents read
 * ({@link GithubTokenScope#CONTENTS}). That read runs as this App because it is installed only on the
 * repositories agents work in, so Contents read reaches the code of those repositories only; the reading
 * App is installed on every repository of the organization and is never granted it.
 *
 * It decides no access: the caller has checked the person, the organization and the repository.
 * A 401 is answered by fetching a new installation token and retrying once; any other failure is
 * logged and thrown as a GHB error (see {@link GithubErrorTranslator}). Posting a check is not
 * idempotent, so a post without a definite answer throws {@link GithubOutcomeUnknownException},
 * and the check can then be looked up by the external ID it was posted with.
 */
public class GithubApprovalsClient {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(GithubApprovalsClient.class);

    private final RestClient restClient;
    private final GithubAppTokenProvider tokenProvider;
    private final GithubApprovalsProperties properties;
    private final GithubPayloadMapper payloadMapper;
    private final LoggingService loggingService;

    /**
     * Creates the client.
     *
     * @param restClient     a client with the GitHub API base URL, its headers and timeouts
     * @param tokenProvider  the source of the approvals App's installation tokens, never the reading App's
     * @param properties     the approvals App's configuration
     * @param payloadMapper  maps GitHub's payloads
     * @param loggingService the logging service
     */
    public GithubApprovalsClient(RestClient restClient, GithubAppTokenProvider tokenProvider,
                                 GithubApprovalsProperties properties, GithubPayloadMapper payloadMapper,
                                 LoggingService loggingService) {
        this.restClient = restClient;
        this.tokenProvider = tokenProvider;
        this.properties = properties;
        this.payloadMapper = payloadMapper;
        this.loggingService = loggingService;
    }

    /**
     * Tells whether the approvals App can authenticate. Every other method may be called only when
     * this is true.
     *
     * @return true when every key of the approvals App is set
     */
    public boolean isConfigured() {
        return properties.isConfigured();
    }

    /**
     * Posts the "Kazan human approval" check run with conclusion success on one commit. The check
     * belongs to that commit only, so a later push leaves the new head without it.
     *
     * GitHub creates the check only once it accepted the request, so an answer in the 4xx range,
     * a blank key, an unusable repository name or a failed token request means no check was
     * created. Any other failure may come after GitHub created it and throws
     * {@link GithubOutcomeUnknownException}; {@link #findApprovalCheckRun} then tells which.
     *
     * @param fullName   the repository's "owner/name"
     * @param headSha    the approved commit
     * @param externalId the approval's own ID, so a check can be matched to the stored approval
     * @return GitHub's ID of the new check run
     * @throws GithubOutcomeUnknownException when GitHub timed out, the connection broke, it answered
     *                                       with a server error or its answer held no check run ID
     */
    public long createApprovalCheckRun(String fullName, String headSha, String externalId) {
        return createCheckRun(OPERATION_CREATE_APPROVAL_CHECK_RUN, fullName, new GithubApiCheckRunRequest(
                GithubConstant.APPROVAL_CHECK_RUN_NAME, headSha, GithubConstant.CHECK_RUN_STATUS_COMPLETED,
                GithubConstant.CHECK_RUN_CONCLUSION_SUCCESS, externalId, new GithubApiCheckRunRequest.Output(
                        GithubConstant.APPROVAL_CHECK_RUN_TITLE, GithubConstant.APPROVAL_CHECK_RUN_SUMMARY)));
    }

    /**
     * Posts the "Skills merge conflict" check run with conclusion failure on one commit, the head on which
     * GitHub reports that the pull request conflicts with its base branch. The check belongs to that
     * commit only, so the push that resolves the conflicts leaves the new head without it.
     *
     * The failures are those of {@link #createApprovalCheckRun}: an answer in the 4xx range means no
     * check was created, and any other failure throws {@link GithubOutcomeUnknownException}.
     *
     * @param fullName   the repository's "owner/name"
     * @param headSha    the commit with the conflicts
     * @param externalId the agent pull request's own ID, so the check can be matched to it
     * @return GitHub's ID of the new check run
     * @throws GithubOutcomeUnknownException when GitHub timed out, the connection broke, it answered
     *                                       with a server error or its answer held no check run ID
     */
    public long createConflictCheckRun(String fullName, String headSha, String externalId) {
        return createCheckRun(OPERATION_CREATE_CONFLICT_CHECK_RUN, fullName, new GithubApiCheckRunRequest(
                GithubConstant.CONFLICT_CHECK_RUN_NAME, headSha, GithubConstant.CHECK_RUN_STATUS_COMPLETED,
                GithubConstant.CHECK_RUN_CONCLUSION_FAILURE, externalId, new GithubApiCheckRunRequest.Output(
                        GithubConstant.CONFLICT_CHECK_RUN_TITLE, GithubConstant.CONFLICT_CHECK_RUN_SUMMARY)));
    }

    /**
     * Posts the "Skills branch behind" check run with conclusion failure on one commit, a head that lacks
     * commits of the default branch. The check belongs to that commit only, so the push that updates the
     * branch leaves the new head without it. The failures are those of {@link #createConflictCheckRun}.
     *
     * @param fullName   the repository's "owner/name"
     * @param headSha    the commit that is behind
     * @param externalId the agent pull request's own ID, so the check can be matched to it
     * @return GitHub's ID of the new check run
     * @throws GithubOutcomeUnknownException when the check may exist although GitHub gave no usable answer
     */
    public long createBehindCheckRun(String fullName, String headSha, String externalId) {
        return createCheckRun(OPERATION_CREATE_BEHIND_CHECK_RUN, fullName, new GithubApiCheckRunRequest(
                GithubConstant.BEHIND_CHECK_RUN_NAME, headSha, GithubConstant.CHECK_RUN_STATUS_COMPLETED,
                GithubConstant.CHECK_RUN_CONCLUSION_FAILURE, externalId, new GithubApiCheckRunRequest.Output(
                        GithubConstant.BEHIND_CHECK_RUN_TITLE, GithubConstant.BEHIND_CHECK_RUN_SUMMARY)));
    }

    /**
     * Posts the "Skills agent configuration" check run with conclusion failure on one commit: a head of a pull
     * request that changed agent configuration on this head or an earlier one. A check belongs to one commit
     * only, so the caller posts it on every later head as well.
     *
     * The failures are those of {@link #createApprovalCheckRun}: an answer in the 4xx range means no
     * check was created, and any other failure throws {@link GithubOutcomeUnknownException}.
     *
     * @param fullName   the repository's "owner/name"
     * @param headSha    the commit that changes agent configuration
     * @param externalId the agent pull request's own ID, so the check can be matched to it
     * @return GitHub's ID of the new check run
     * @throws GithubOutcomeUnknownException when GitHub timed out, the connection broke, it answered
     *                                       with a server error or its answer held no check run ID
     */
    public long createAgentConfigurationCheckRun(String fullName, String headSha, String externalId) {
        return createCheckRun(OPERATION_CREATE_AGENT_CONFIGURATION_CHECK_RUN, fullName, new GithubApiCheckRunRequest(
                GithubConstant.AGENT_CONFIGURATION_CHECK_RUN_NAME, headSha, GithubConstant.CHECK_RUN_STATUS_COMPLETED,
                GithubConstant.CHECK_RUN_CONCLUSION_FAILURE, externalId, new GithubApiCheckRunRequest.Output(
                        GithubConstant.AGENT_CONFIGURATION_CHECK_RUN_TITLE,
                        GithubConstant.AGENT_CONFIGURATION_CHECK_RUN_SUMMARY)));
    }

    /**
     * Posts the "Skills push check" check run with conclusion failure on one commit: a head of an agent's pull
     * request that this push or an earlier one brought without Skills allowing the push first. A check belongs
     * to one commit only, so the caller posts it on every later head as well.
     *
     * The failures are those of {@link #createApprovalCheckRun}: an answer in the 4xx range means no
     * check was created, and any other failure throws {@link GithubOutcomeUnknownException}.
     *
     * @param fullName   the repository's "owner/name"
     * @param headSha    the commit the check is posted on
     * @param externalId the agent pull request's own ID, so the check can be matched to it
     * @return GitHub's ID of the new check run
     * @throws GithubOutcomeUnknownException when GitHub timed out, the connection broke, it answered
     *                                       with a server error or its answer held no check run ID
     */
    public long createPushCheckRun(String fullName, String headSha, String externalId) {
        return createCheckRun(OPERATION_CREATE_PUSH_CHECK_RUN, fullName, new GithubApiCheckRunRequest(
                GithubConstant.PUSH_CHECK_RUN_NAME, headSha, GithubConstant.CHECK_RUN_STATUS_COMPLETED,
                GithubConstant.CHECK_RUN_CONCLUSION_FAILURE, externalId, new GithubApiCheckRunRequest.Output(
                        GithubConstant.PUSH_CHECK_RUN_TITLE, GithubConstant.PUSH_CHECK_RUN_SUMMARY)));
    }

    /**
     * Purpose:
     * Posts the "Skills code quality" check run with conclusion failure on one head with an open code quality warning.
     *
     * Bigger picture:
     * It shows the warning to the agent's session, which watches the checks. A later push leaves the new head without
     * it. The failures are those of {@link #createConflictCheckRun}.
     *
     * @docType STANDARD
     * @author oba-agent-1
     * @since 2026-12-28
     * @updated 2026-12-28
     * @param fullName   the repository's "owner/name"
     * @param headSha    the commit with the open warning
     * @param externalId the agent pull request's own ID, so the check can be matched to it
     * @return GitHub's ID of the new check run
     * @throws GithubOutcomeUnknownException when the check may exist although GitHub gave no usable answer
     */
    public long createCodeQualityCheckRun(String fullName, String headSha, String externalId) {
        return createCheckRun(OPERATION_CREATE_CODE_QUALITY_CHECK_RUN, fullName, new GithubApiCheckRunRequest(
                GithubConstant.CODE_QUALITY_CHECK_RUN_NAME, headSha, GithubConstant.CHECK_RUN_STATUS_COMPLETED,
                GithubConstant.CHECK_RUN_CONCLUSION_FAILURE, externalId, new GithubApiCheckRunRequest.Output(
                        GithubConstant.CODE_QUALITY_CHECK_RUN_TITLE, GithubConstant.CODE_QUALITY_CHECK_RUN_SUMMARY)));
    }

    /**
     * Compares two commits the way a pull request of the head into the base does: the files the head
     * changes since the merge base of the two, and how the head relates to the base. GitHub lists at most
     * 300 files of a comparison, so a list of that size is marked incomplete.
     *
     * @param fullName the repository's "owner/name"
     * @param base     a branch name or commit SHA of the repository
     * @param head     a branch name or commit SHA of the repository
     * @return the comparison, or empty when GitHub does not know one of the two in the repository
     */
    public Optional<GithubComparisonPayload> compareCommits(String fullName, String base, String head) {
        ensureConfigured(OPERATION_COMPARE_COMMITS);
        String[] repositoryName = splitFullName(fullName);
        return execute(OPERATION_COMPARE_COMMITS, GithubTokenScope.CONTENTS, false, (String token) -> {
            try {
                // One commit per page: the files come on the first page whatever its size, and the commits
                // they belong to are not read.
                GithubApiComparison comparison = restClient.get()
                        .uri((UriBuilder builder) -> builder.path(GithubConstant.PATH_COMPARE)
                                .queryParam(GithubConstant.PARAM_PER_PAGE, GithubConstant.COMPARE_COMMITS_PER_PAGE)
                                .build(repositoryName[0], repositoryName[1], base, head))
                        .headers((HttpHeaders headers) -> headers.setBearerAuth(token))
                        .retrieve()
                        .body(GithubApiComparison.class);
                if (comparison == null) {
                    return Optional.empty();
                }
                List<GithubPullRequestFilePayload> files = payloadMapper.toFilePayloads(
                        comparison.files() == null ? List.of() : comparison.files());
                return Optional.of(new GithubComparisonPayload(comparison.status(), files,
                        files.size() < GithubConstant.COMPARE_FILES_MAX));
            } catch (HttpClientErrorException.NotFound exception) {
                // An unknown commit or branch is an answer, not a failure: the caller decides what it means.
                loggingService.info(LOG_PREFIX, LogLayer.CLIENT, COMPARISON_ABSENT, base, head, fullName);
                return Optional.empty();
            }
        });
    }

    /**
     * Posts one finished check run and returns GitHub's ID of it.
     */
    private long createCheckRun(String operation, String fullName, GithubApiCheckRunRequest body) {
        ensureConfigured(operation);
        String[] repositoryName = splitFullName(fullName);
        GithubApiCheckRun checkRun = execute(operation, GithubTokenScope.CHECKS, true, (String token) ->
                restClient.post()
                        .uri(GithubConstant.PATH_CHECK_RUNS, repositoryName[0], repositoryName[1])
                        .headers((HttpHeaders headers) -> headers.setBearerAuth(token))
                        .contentType(MediaType.APPLICATION_JSON)
                        .body(body)
                        .retrieve()
                        .body(GithubApiCheckRun.class));
        if (checkRun == null || checkRun.id() == null) {
            loggingService.error(LOG_PREFIX, LogLayer.CLIENT, CHECK_RUN_RESPONSE_INCOMPLETE, fullName, body.headSha());
            throw new GithubOutcomeUnknownException();
        }
        loggingService.info(LOG_PREFIX, LogLayer.CLIENT, CHECK_RUN_CREATED, checkRun.id(), body.name(),
                body.headSha(), fullName);
        return checkRun.id();
    }

    /**
     * Finds the "Kazan human approval" check run this App posted on one commit with the given
     * external ID. GitHub is asked for every run of that name by this App, not only the newest,
     * and the name, the App and the external ID are compared again on each run, so a check of
     * another App can never be taken for the approval's own. At most
     * {@link GithubConstant#CHECK_RUNS_MAX_PAGES} pages are read; a run beyond them counts as not
     * found.
     *
     * @param fullName   the repository's "owner/name"
     * @param headSha    the approved commit
     * @param externalId the approval's own ID, as the check was posted with it
     * @return GitHub's ID of the check run; empty when this App posted none with that external ID
     */
    public Optional<Long> findApprovalCheckRun(String fullName, String headSha, String externalId) {
        ensureConfigured(OPERATION_FIND_APPROVAL_CHECK_RUN);
        String[] repositoryName = splitFullName(fullName);
        String appId = properties.getAppId().trim();
        for (int page = GithubConstant.FIRST_PAGE; page <= GithubConstant.CHECK_RUNS_MAX_PAGES; page++) {
            List<GithubApiCheckRun> checkRuns =
                    readCheckRunPage(OPERATION_FIND_APPROVAL_CHECK_RUN, repositoryName, appId, headSha, page);
            for (GithubApiCheckRun checkRun : checkRuns) {
                if (isApprovalCheckRunOfThisApp(checkRun, appId) && externalId.equals(checkRun.externalId())) {
                    loggingService.info(LOG_PREFIX, LogLayer.CLIENT, CHECK_RUN_FOUND, checkRun.id(), externalId,
                            headSha, fullName);
                    return Optional.of(checkRun.id());
                }
            }
            if (checkRuns.size() < GithubConstant.ACTIVITY_PER_PAGE) {
                loggingService.info(LOG_PREFIX, LogLayer.CLIENT, CHECK_RUN_NOT_FOUND, externalId, headSha, fullName);
                return Optional.empty();
            }
        }
        loggingService.warn(LOG_PREFIX, LogLayer.CLIENT, CHECK_RUN_LOOKUP_CAPPED, externalId,
                GithubConstant.CHECK_RUNS_MAX_PAGES, headSha, fullName);
        return Optional.empty();
    }

    /**
     * Lists every "Kazan human approval" check run this App holds on one commit, whoever posted it
     * with the App's key, so a check Kazan did not post can be told apart from the approvals Kazan
     * stored. GitHub is asked for every run of that name by this App, not only the newest, and the
     * name and the App are compared again on each run, so a check of another App is never listed.
     * At most {@link GithubConstant#CHECK_RUNS_MAX_PAGES} pages are read; reaching the limit is
     * logged and marks the list incomplete, because later runs are then not listed.
     *
     * @param fullName the repository's "owner/name"
     * @param headSha  the commit
     * @return the check runs, without any when this App holds none on the commit
     */
    public GithubApprovalCheckRunListPayload listApprovalCheckRuns(String fullName, String headSha) {
        ensureConfigured(OPERATION_LIST_APPROVAL_CHECK_RUNS);
        String[] repositoryName = splitFullName(fullName);
        String appId = properties.getAppId().trim();
        List<GithubApprovalCheckRunPayload> approvalCheckRuns = new ArrayList<>();
        for (int page = GithubConstant.FIRST_PAGE; page <= GithubConstant.CHECK_RUNS_MAX_PAGES; page++) {
            List<GithubApiCheckRun> checkRuns =
                    readCheckRunPage(OPERATION_LIST_APPROVAL_CHECK_RUNS, repositoryName, appId, headSha, page);
            for (GithubApiCheckRun checkRun : checkRuns) {
                if (isApprovalCheckRunOfThisApp(checkRun, appId)) {
                    approvalCheckRuns.add(new GithubApprovalCheckRunPayload(checkRun.id(), checkRun.externalId(),
                            isPassing(checkRun)));
                }
            }
            if (checkRuns.size() < GithubConstant.ACTIVITY_PER_PAGE) {
                return new GithubApprovalCheckRunListPayload(approvalCheckRuns, true);
            }
        }
        loggingService.warn(LOG_PREFIX, LogLayer.CLIENT, CHECK_RUN_LIST_CAPPED, approvalCheckRuns.size(),
                GithubConstant.CHECK_RUNS_MAX_PAGES, headSha, fullName);
        return new GithubApprovalCheckRunListPayload(approvalCheckRuns, false);
    }

    /**
     * Reads one page of the "Kazan human approval" check runs this App holds on a commit, every run
     * of that name and not only the newest.
     */
    private List<GithubApiCheckRun> readCheckRunPage(String operation, String[] repositoryName, String appId,
                                                     String headSha, int page) {
        GithubApiCheckRunList list = execute(operation, GithubTokenScope.CHECKS, false, (String token) ->
                restClient.get()
                        .uri((UriBuilder builder) -> builder.path(GithubConstant.PATH_COMMIT_CHECK_RUNS)
                                .queryParam(GithubConstant.PARAM_CHECK_NAME, GithubConstant.APPROVAL_CHECK_RUN_NAME)
                                .queryParam(GithubConstant.PARAM_APP_ID, appId)
                                .queryParam(GithubConstant.PARAM_FILTER, GithubConstant.FILTER_ALL)
                                .queryParam(GithubConstant.PARAM_PER_PAGE, GithubConstant.ACTIVITY_PER_PAGE)
                                .queryParam(GithubConstant.PARAM_PAGE, page)
                                .build(repositoryName[0], repositoryName[1], headSha))
                        .headers((HttpHeaders headers) -> headers.setBearerAuth(token))
                        .retrieve()
                        .body(GithubApiCheckRunList.class));
        return list == null || list.checkRuns() == null ? List.of() : list.checkRuns();
    }

    private static boolean isApprovalCheckRunOfThisApp(GithubApiCheckRun checkRun, String appId) {
        return checkRun.id() != null
                && GithubConstant.APPROVAL_CHECK_RUN_NAME.equals(checkRun.name())
                && checkRun.app() != null
                && checkRun.app().id() != null
                && appId.equals(String.valueOf(checkRun.app().id()));
    }

    private static boolean isPassing(GithubApiCheckRun checkRun) {
        return checkRun.conclusion() != null
                && GithubConstant.PASSING_CHECK_RUN_CONCLUSIONS.contains(checkRun.conclusion());
    }

    /**
     * Runs one authenticated call with a token of the approvals App narrowed to the given scope. A 401
     * means the cached token was revoked or expired early: the token is dropped and the call is made once
     * more with a new one. A second 401, and every other failure, is logged and thrown as a GHB error.
     *
     * For a call that creates something on GitHub, only an answer in the 4xx range proves GitHub
     * refused it; a failed token request comes before anything is sent. A server error or a call
     * without an answer then throws {@link GithubOutcomeUnknownException}, because GitHub may
     * have carried it out.
     */
    private <T> T execute(String operation, GithubTokenScope scope, boolean createsOnGithub,
                          Function<String, T> call) {
        String token = tokenProvider.installationToken(scope);
        try {
            try {
                return call.apply(token);
            } catch (HttpClientErrorException.Unauthorized exception) {
                loggingService.warn(LOG_PREFIX, LogLayer.CLIENT, TOKEN_REJECTED_RETRYING, operation);
                tokenProvider.invalidate(token);
                return call.apply(tokenProvider.installationToken(scope));
            }
        } catch (RestClientResponseException exception) {
            loggingService.error(LOG_PREFIX, LogLayer.CLIENT, CALL_FAILED_STATUS, exception, operation,
                    exception.getStatusCode().value());
            if (createsOnGithub && !exception.getStatusCode().is4xxClientError()) {
                throw new GithubOutcomeUnknownException();
            }
            throw GithubErrorTranslator.fromResponse(exception);
        } catch (RestClientException exception) {
            loggingService.error(LOG_PREFIX, LogLayer.CLIENT, CALL_FAILED_IO, exception, operation);
            if (createsOnGithub) {
                throw new GithubOutcomeUnknownException();
            }
            throw GithubErrorTranslator.unreachable();
        }
    }

    private void ensureConfigured(String operation) {
        if (!properties.isConfigured()) {
            loggingService.error(LOG_PREFIX, LogLayer.CLIENT, CALL_REFUSED_NOT_CONFIGURED, operation);
            throw new InternalServerErrorException(ExceptionDomainGithubError.INT_GITHUB_NOT_CONFIGURED);
        }
    }

    /**
     * Splits "owner/name" into the two path variables, because one variable would encode the "/"
     * between them.
     */
    private static String[] splitFullName(String fullName) {
        String[] parts = fullName == null ? new String[0] : fullName.split(GithubConstant.FULL_NAME_SEPARATOR, 2);
        if (parts.length != 2 || parts[0].isBlank() || parts[1].isBlank()) {
            throw new InternalServerErrorException(ExceptionInternalError.UNEXPECTED);
        }
        return parts;
    }
}
