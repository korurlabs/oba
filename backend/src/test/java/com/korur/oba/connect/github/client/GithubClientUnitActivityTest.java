package com.korur.oba.connect.github.client;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.json.JsonCompareMode;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.headerDoesNotExist;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

// 3. Java SDK
import java.io.IOException;
import java.net.URI;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

// 4. Internal
import com.korur.oba.connect.github.dto.GithubCommitListPayload;
import com.korur.oba.connect.github.dto.GithubCommitPayload;
import com.korur.oba.connect.github.dto.GithubIssueCommentPayload;
import com.korur.oba.connect.github.dto.GithubJobLogPayload;
import com.korur.oba.connect.github.dto.GithubPullRequestFileListPayload;
import com.korur.oba.connect.github.dto.GithubPullRequestFilePayload;
import com.korur.oba.connect.github.dto.GithubPullRequestPayload;
import com.korur.oba.connect.github.dto.GithubReviewCommentPayload;
import com.korur.oba.connect.github.dto.GithubReviewPayload;
import com.korur.oba.connect.github.dto.GithubWorkflowJobPayload;
import com.korur.oba.connect.github.dto.GithubWorkflowRunPayload;
import com.korur.oba.connect.github.enums.GithubPullRequestState;
import com.korur.oba.connect.github.exception.ExceptionDomainGithubError;
import com.korur.oba.connect.github.mapper.GithubPayloadMapperImpl;
import com.korur.oba.connect.github.mock_data.GithubMocks;
import com.korur.oba.connect.github.properties.GithubProperties;
import com.korur.oba.dojo.exception.internal.infrastructure.ApplicationException;
import com.korur.oba.dojo.exception.internal.infrastructure.BadGatewayException;
import com.korur.oba.dojo.exception.internal.infrastructure.InternalServerErrorException;
import com.korur.oba.dojo.logging.service.LoggingService;

/**
 * The pull request activity calls: open and closed pull requests, reviews, comments, commits, files,
 * workflow runs, jobs and job logs. Each asks for a token with only the permission its endpoint requires: Pull requests read for
 * the pull request reads, Actions read for the GitHub Actions reads.
 */
@ExtendWith(MockitoExtension.class)
class GithubClientUnitActivityTest {

    private static final String API = "https://api.github.com";
    private static final String FULL_NAME = "acme/shop";
    private static final String REPO = API + "/repos/acme/shop";
    private static final String TOKEN = "ghs_activity";
    private static final String TOKEN_URL = API + "/app/installations/777/access_tokens";
    private static final String PULL_REQUESTS_PERMISSIONS =
            "{\"permissions\":{\"pull_requests\":\"read\",\"metadata\":\"read\"}}";
    private static final String ACTIONS_PERMISSIONS =
            "{\"permissions\":{\"actions\":\"read\",\"metadata\":\"read\"}}";
    private static final String LOG_LOCATION =
            "https://results-receiver.actions.githubusercontent.com/logs/job-42.txt?sig=one-minute";

    @Mock
    private LoggingService loggingService;

    private MockRestServiceServer server;
    private MockRestServiceServer logServer;
    private GithubProperties properties;
    private GithubClient client;

    @BeforeEach
    void setUp() {
        properties = GithubMocks.properties(GithubMocks.privateKeyConfig(GithubMocks.generateKeyPair()),
                UUID.randomUUID());
        RestClient.Builder builder = GithubMocks.restClientBuilder();
        server = MockRestServiceServer.bindTo(builder).build();
        RestClient restClient = builder.build();
        RestClient.Builder logBuilder = GithubMocks.restClientBuilder();
        logServer = MockRestServiceServer.bindTo(logBuilder).build();
        GithubAppTokenProvider tokenProvider =
                new GithubAppTokenProvider(restClient, properties, GithubMocks.clock(), loggingService);
        client = new GithubClient(restClient, logBuilder.build(), tokenProvider, properties,
                new GithubPayloadMapperImpl(), GithubMocks.clock(), loggingService);
    }

    /**
     * Expects one token request that asks for exactly the given permissions, so a call that asked for
     * a wider or another scope fails the test.
     */
    private void expectToken(String permissions) {
        server.expect(requestTo(TOKEN_URL))
                .andExpect(method(HttpMethod.POST))
                .andExpect(content().json(permissions, JsonCompareMode.STRICT))
                .andRespond(withSuccess("{\"token\":\"" + TOKEN + "\",\"expires_at\":\"2026-10-28T12:00:00Z\"}",
                        MediaType.APPLICATION_JSON));
    }

    private void expectGet(String url, String body) {
        server.expect(requestTo(url))
                .andExpect(method(HttpMethod.GET))
                .andExpect(header("Authorization", "Bearer " + TOKEN))
                .andRespond(withSuccess(body, MediaType.APPLICATION_JSON));
    }

    private static String array(int count, Function<Integer, String> item) {
        return IntStream.rangeClosed(1, count).mapToObj(item::apply).collect(Collectors.joining(",", "[", "]"));
    }

    private static String user(String login, String type) {
        return "{\"login\":\"" + login + "\",\"type\":\"" + type + "\",\"id\":7,\"site_admin\":false}";
    }

    @Nested
    class Reviews {

        private static String review(int id) {
            return "{\"id\":" + id + ",\"node_id\":\"PRR\",\"user\":" + user("reviewer-one", "User")
                    + ",\"body\":\"Looks good\",\"state\":\"APPROVED\",\"commit_id\":\"head-sha-1\","
                    + "\"html_url\":\"https://github.com/acme/shop/pull/17#pullrequestreview-" + id + "\","
                    + "\"submitted_at\":\"2026-11-29T09:10:00Z\",\"author_association\":\"MEMBER\"}";
        }

        @Test
        void listReviews_onePage_mapsEveryReview() {
            // Arrange
            expectToken(PULL_REQUESTS_PERMISSIONS);
            expectGet(REPO + "/pulls/17/reviews?per_page=100&page=1", "[" + review(901) + "]");

            // Act
            List<GithubReviewPayload> result = client.listReviews(FULL_NAME, 17);

            // Assert
            assertThat(result).containsExactly(new GithubReviewPayload(901L, "reviewer-one", "User", "APPROVED",
                    "Looks good", "head-sha-1", "https://github.com/acme/shop/pull/17#pullrequestreview-901",
                    Instant.parse("2026-11-29T09:10:00Z")));
            server.verify();
        }

        @Test
        void listReviews_fullFirstPage_readsTheNextPage() {
            // Arrange
            expectToken(PULL_REQUESTS_PERMISSIONS);
            expectGet(REPO + "/pulls/17/reviews?per_page=100&page=1", array(100, Reviews::review));
            expectGet(REPO + "/pulls/17/reviews?per_page=100&page=2", "[" + review(101) + "]");

            // Act
            List<GithubReviewPayload> result = client.listReviews(FULL_NAME, 17);

            // Assert
            assertThat(result).hasSize(101);
            assertThat(result.getLast().id()).isEqualTo(101L);
            server.verify();
        }

        @Test
        void listReviews_tenFullPages_stopsAfterTheTenthPage() {
            // Arrange
            expectToken(PULL_REQUESTS_PERMISSIONS);
            for (int page = 1; page <= 10; page++) {
                expectGet(REPO + "/pulls/17/reviews?per_page=100&page=" + page, array(100, Reviews::review));
            }

            // Act
            List<GithubReviewPayload> result = client.listReviews(FULL_NAME, 17);

            // Assert
            assertThat(result).hasSize(1_000);
            server.verify();
        }
    }

    @Nested
    class Comments {

        @Test
        void listReviewComments_onePage_mapsThreadIdsAndPath() {
            // Arrange
            expectToken(PULL_REQUESTS_PERMISSIONS);
            expectGet(REPO + "/pulls/17/comments?per_page=100&page=1", "[{\"id\":5002,"
                    + "\"pull_request_review_id\":901,\"in_reply_to_id\":5001,\"user\":" + user("kazan-agent", "Bot")
                    + ",\"body\":\"Fixed\",\"path\":\"src/menu.ts\",\"commit_id\":\"head-sha-2\","
                    + "\"diff_hunk\":\"@@ -1 +1 @@\",\"html_url\":\"https://github.com/acme/shop/pull/17#discussion_r5002\","
                    + "\"created_at\":\"2026-11-29T09:30:00Z\"}]");

            // Act
            List<GithubReviewCommentPayload> result = client.listReviewComments(FULL_NAME, 17);

            // Assert
            assertThat(result).containsExactly(new GithubReviewCommentPayload(5002L, 901L, 5001L, "kazan-agent", "Bot",
                    "Fixed", "src/menu.ts", "head-sha-2", "https://github.com/acme/shop/pull/17#discussion_r5002",
                    Instant.parse("2026-11-29T09:30:00Z")));
            server.verify();
        }

        @Test
        void listIssueComments_onePage_readsTheConversationOfTheIssueWithTheSameNumber() {
            // Arrange
            expectToken(PULL_REQUESTS_PERMISSIONS);
            expectGet(REPO + "/issues/17/comments?per_page=100&page=1", "[{\"id\":7001,\"user\":"
                    + user("ada-dev", "User") + ",\"body\":\"Please also fix the footer\","
                    + "\"html_url\":\"https://github.com/acme/shop/pull/17#issuecomment-7001\","
                    + "\"created_at\":\"2026-11-29T09:12:00Z\",\"author_association\":\"MEMBER\"}]");

            // Act
            List<GithubIssueCommentPayload> result = client.listIssueComments(FULL_NAME, 17);

            // Assert
            assertThat(result).containsExactly(new GithubIssueCommentPayload(7001L, "ada-dev", "User",
                    "Please also fix the footer", "https://github.com/acme/shop/pull/17#issuecomment-7001",
                    Instant.parse("2026-11-29T09:12:00Z")));
            server.verify();
        }
    }

    @Nested
    class CommitsAndFiles {

        private static String commit(int index) {
            return "{\"sha\":\"sha-" + index + "\",\"commit\":{\"message\":\"step " + index
                    + "\",\"author\":{\"name\":\"Ada\",\"email\":\"ada@example.com\"}},\"author\":"
                    + user("ada-dev", "User") + "}";
        }

        private static String file(int index) {
            return "{\"filename\":\"src/file-" + index + ".ts\",\"status\":\"modified\",\"additions\":1}";
        }

        @Test
        void listPullRequestCommits_shortList_mapsAuthorLoginAndIsComplete() {
            // Arrange
            expectToken(PULL_REQUESTS_PERMISSIONS);
            expectGet(REPO + "/pulls/17/commits?per_page=100&page=1", "[" + commit(1)
                    + ",{\"sha\":\"sha-2\",\"commit\":{\"message\":\"no account\"},\"author\":null}]");

            // Act
            GithubCommitListPayload result = client.listPullRequestCommits(FULL_NAME, 17);

            // Assert
            assertThat(result.commits()).containsExactly(new GithubCommitPayload("sha-1", "ada-dev", "step 1"),
                    new GithubCommitPayload("sha-2", null, "no account"));
            assertThat(result.complete()).isTrue();
            server.verify();
        }

        @Test
        void listPullRequestCommits_gitHubsLimitOf250_isMarkedIncomplete() {
            // Arrange
            expectToken(PULL_REQUESTS_PERMISSIONS);
            expectGet(REPO + "/pulls/17/commits?per_page=100&page=1", array(100, CommitsAndFiles::commit));
            expectGet(REPO + "/pulls/17/commits?per_page=100&page=2", array(100, CommitsAndFiles::commit));
            expectGet(REPO + "/pulls/17/commits?per_page=100&page=3", array(50, CommitsAndFiles::commit));

            // Act
            GithubCommitListPayload result = client.listPullRequestCommits(FULL_NAME, 17);

            // Assert
            assertThat(result.commits()).hasSize(250);
            assertThat(result.complete()).isFalse();
            server.verify();
        }

        @Test
        void listPullRequestFiles_shortList_mapsRenamesAndIsComplete() {
            // Arrange
            expectToken(PULL_REQUESTS_PERMISSIONS);
            expectGet(REPO + "/pulls/17/files?per_page=100&page=1", "[" + file(1)
                    + ",{\"filename\":\".claude/settings.json\",\"previous_filename\":\"settings.json\","
                    + "\"status\":\"renamed\"}]");

            // Act
            GithubPullRequestFileListPayload result = client.listPullRequestFiles(FULL_NAME, 17);

            // Assert
            assertThat(result.files()).containsExactly(
                    new GithubPullRequestFilePayload("src/file-1.ts", null, "modified"),
                    new GithubPullRequestFilePayload(".claude/settings.json", "settings.json", "renamed"));
            assertThat(result.complete()).isTrue();
            server.verify();
        }
    }

    @Nested
    class WorkflowRuns {

        /**
         * Listing the workflow runs of one commit asks for a token with Actions read, filters the runs endpoint by the
         * head SHA, and maps a run with all of its fields, the full name of its head repository and the numbers of its
         * pull requests.
         */
        @Test
        void listWorkflowRuns_ofOneCommit_filtersByHeadShaAndMapsPullRequestNumbers() {
            // Arrange
            expectToken(ACTIONS_PERMISSIONS);
            expectGet(REPO + "/actions/runs?head_sha=head-sha-1&per_page=100&page=1", "{\"total_count\":1,"
                    + "\"workflow_runs\":[{\"id\":30433642,\"name\":\"CI\",\"path\":\".github/workflows/ci.yml\","
                    + "\"event\":\"pull_request\",\"status\":\"completed\",\"conclusion\":\"failure\","
                    + "\"head_sha\":\"head-sha-1\",\"head_branch\":\"fix/ACME-17-menu\",\"run_attempt\":1,"
                    + "\"head_repository\":{\"id\":1296269,\"full_name\":\"acme/shop\",\"private\":true},"
                    + "\"pull_requests\":[{\"number\":17,\"url\":\"x\"}],"
                    + "\"html_url\":\"https://github.com/acme/shop/actions/runs/30433642\","
                    + "\"created_at\":\"2026-11-29T09:00:00Z\",\"updated_at\":\"2026-11-29T09:20:00Z\"}]}");

            // Act
            List<GithubWorkflowRunPayload> result = client.listWorkflowRuns(FULL_NAME, "head-sha-1");

            // Assert
            assertThat(result).containsExactly(new GithubWorkflowRunPayload(30433642L, "CI",
                    ".github/workflows/ci.yml", "pull_request", "completed", "failure", "head-sha-1",
                    "fix/ACME-17-menu", "acme/shop", 1, List.of(17),
                    "https://github.com/acme/shop/actions/runs/30433642",
                    Instant.parse("2026-11-29T09:00:00Z"), Instant.parse("2026-11-29T09:20:00Z")));
            server.verify();
        }

        @Test
        void listWorkflowRuns_noRuns_returnsEmpty() {
            // Arrange
            expectToken(ACTIONS_PERMISSIONS);
            expectGet(REPO + "/actions/runs?head_sha=head-sha-1&per_page=100&page=1",
                    "{\"total_count\":0,\"workflow_runs\":[]}");

            // Act
            List<GithubWorkflowRunPayload> result = client.listWorkflowRuns(FULL_NAME, "head-sha-1");

            // Assert
            assertThat(result).isEmpty();
            server.verify();
        }

        @Test
        void listWorkflowRunJobs_ofOneRun_mapsEveryJob() {
            // Arrange
            expectToken(ACTIONS_PERMISSIONS);
            expectGet(REPO + "/actions/runs/30433642/jobs?per_page=100&page=1", "{\"total_count\":1,"
                    + "\"jobs\":[{\"id\":42,\"run_id\":30433642,\"name\":\"build\",\"status\":\"completed\","
                    + "\"conclusion\":\"failure\",\"started_at\":\"2026-11-29T09:01:00Z\","
                    + "\"completed_at\":\"2026-11-29T09:19:00Z\","
                    + "\"html_url\":\"https://github.com/acme/shop/actions/runs/30433642/job/42\",\"steps\":[]}]}");

            // Act
            List<GithubWorkflowJobPayload> result = client.listWorkflowRunJobs(FULL_NAME, 30433642L);

            // Assert
            assertThat(result).containsExactly(new GithubWorkflowJobPayload(42L, 30433642L, "build", "completed",
                    "failure", Instant.parse("2026-11-29T09:01:00Z"), Instant.parse("2026-11-29T09:19:00Z"),
                    "https://github.com/acme/shop/actions/runs/30433642/job/42"));
            server.verify();
        }
    }

    @Nested
    class JobLog {

        private void expectRedirectTo(String location) {
            logServer.expect(requestTo(REPO + "/actions/jobs/42/logs"))
                    .andExpect(method(HttpMethod.GET))
                    .andExpect(header("Authorization", "Bearer " + TOKEN))
                    .andRespond(withStatus(HttpStatus.FOUND).location(URI.create(location)));
        }

        @Test
        void tailJobLog_redirect_downloadsWithoutTheTokenAndKeepsTheLastLines() {
            // Arrange
            expectToken(ACTIONS_PERMISSIONS);
            expectRedirectTo(LOG_LOCATION);
            logServer.expect(requestTo(LOG_LOCATION))
                    .andExpect(method(HttpMethod.GET))
                    .andExpect(headerDoesNotExist("Authorization"))
                    .andRespond(withSuccess("step 1\r\nstep 2\r\nerror: test failed\r\n", MediaType.TEXT_PLAIN));

            // Act
            GithubJobLogPayload result = client.tailJobLog(FULL_NAME, 42L, 2);

            // Assert
            assertThat(result.lines()).containsExactly("step 2", "error: test failed");
            assertThat(result.complete()).isTrue();
            server.verify();
            logServer.verify();
        }

        @Test
        void tailJobLog_redirectToPlainHttp_throwsUnreachableWithoutDownloading() {
            // Arrange
            expectToken(ACTIONS_PERMISSIONS);
            expectRedirectTo("http://results-receiver.actions.githubusercontent.com/logs/job-42.txt");

            // Act
            BadGatewayException exception =
                    assertThrows(BadGatewayException.class, () -> client.tailJobLog(FULL_NAME, 42L, 200));

            // Assert
            assertThat(exception.getErrorCode()).isEqualTo(ExceptionDomainGithubError.UPS_GITHUB_UNREACHABLE.getCode());
            logServer.verify();
        }

        @Test
        void tailJobLog_answerWithoutLocation_throwsUnreachable() {
            // Arrange
            expectToken(ACTIONS_PERMISSIONS);
            logServer.expect(requestTo(REPO + "/actions/jobs/42/logs")).andRespond(withStatus(HttpStatus.FOUND));

            // Act
            BadGatewayException exception =
                    assertThrows(BadGatewayException.class, () -> client.tailJobLog(FULL_NAME, 42L, 200));

            // Assert
            assertThat(exception.getErrorCode()).isEqualTo(ExceptionDomainGithubError.UPS_GITHUB_UNREACHABLE.getCode());
        }

        @Test
        void tailJobLog_downloadAnswersAnError_throwsUnreachable() {
            // Arrange
            expectToken(ACTIONS_PERMISSIONS);
            expectRedirectTo(LOG_LOCATION);
            logServer.expect(requestTo(LOG_LOCATION)).andRespond(withStatus(HttpStatus.FORBIDDEN));

            // Act
            BadGatewayException exception =
                    assertThrows(BadGatewayException.class, () -> client.tailJobLog(FULL_NAME, 42L, 200));

            // Assert
            assertThat(exception.getErrorCode()).isEqualTo(ExceptionDomainGithubError.UPS_GITHUB_UNREACHABLE.getCode());
            logServer.verify();
        }

        @Test
        void tailJobLog_downloadConnectionFails_throwsUnreachable() {
            // Arrange
            expectToken(ACTIONS_PERMISSIONS);
            expectRedirectTo(LOG_LOCATION);
            logServer.expect(requestTo(LOG_LOCATION)).andRespond(request -> {
                throw new IOException("connection reset");
            });

            // Act
            BadGatewayException exception =
                    assertThrows(BadGatewayException.class, () -> client.tailJobLog(FULL_NAME, 42L, 200));

            // Assert
            assertThat(exception.getErrorCode()).isEqualTo(ExceptionDomainGithubError.UPS_GITHUB_UNREACHABLE.getCode());
        }

        @Test
        void tailJobLog_logsGone_throwsGithubError() {
            // Arrange
            expectToken(ACTIONS_PERMISSIONS);
            logServer.expect(requestTo(REPO + "/actions/jobs/42/logs")).andRespond(withStatus(HttpStatus.GONE));

            // Act and assert
            assertThrows(ApplicationException.class, () -> client.tailJobLog(FULL_NAME, 42L, 200));
        }
    }

    @Nested
    class OpenPullRequests {

        private static final String OPEN_URL = REPO + "/pulls?state=open&per_page=100&page=";

        private static String openPull(int number, boolean draft) {
            return "{\"number\":" + number + ",\"title\":\"Change " + number + "\",\"state\":\"open\","
                    + "\"draft\":" + draft + ",\"merged_at\":null,\"updated_at\":\"2026-11-29T09:00:00Z\","
                    + "\"user\":" + user("octo", "User") + ","
                    + "\"head\":{\"ref\":\"feat/change-" + number + "\",\"sha\":\"head-sha-" + number + "\"},"
                    + "\"base\":{\"ref\":\"main\",\"sha\":\"base-sha\"}}";
        }

        @Test
        void listOpenPullRequests_onePage_asksForOpenOnesWithAPullRequestsTokenAndMapsTheHeadCommit() {
            // Arrange
            expectToken(PULL_REQUESTS_PERMISSIONS);
            expectGet(OPEN_URL + 1, "[" + openPull(17, false) + "," + openPull(18, true) + "]");

            // Act
            List<GithubPullRequestPayload> result = client.listOpenPullRequests(FULL_NAME);

            // Assert
            assertThat(result).extracting(GithubPullRequestPayload::number).containsExactly(17, 18);
            assertThat(result).extracting(GithubPullRequestPayload::headSha)
                    .containsExactly("head-sha-17", "head-sha-18");
            assertThat(result).extracting(GithubPullRequestPayload::state)
                    .containsExactly(GithubPullRequestState.OPEN, GithubPullRequestState.DRAFT);
            assertThat(result.getFirst().url()).isEqualTo("https://github.com/acme/shop/pull/17");
            server.verify();
        }

        @Test
        void listOpenPullRequests_fullFirstPage_readsTheNextPage() {
            // Arrange
            expectToken(PULL_REQUESTS_PERMISSIONS);
            expectGet(OPEN_URL + 1, array(100, (Integer number) -> openPull(number, false)));
            expectGet(OPEN_URL + 2, "[" + openPull(101, false) + "]");

            // Act
            List<GithubPullRequestPayload> result = client.listOpenPullRequests(FULL_NAME);

            // Assert
            assertThat(result).hasSize(101);
            assertThat(result.getLast().headSha()).isEqualTo("head-sha-101");
            server.verify();
        }

        @Test
        void listOpenPullRequests_threeFullPages_stopsAfterTheThirdPage() {
            // Arrange
            expectToken(PULL_REQUESTS_PERMISSIONS);
            for (int page = 1; page <= 3; page++) {
                expectGet(OPEN_URL + page, array(100, (Integer number) -> openPull(number, false)));
            }

            // Act
            List<GithubPullRequestPayload> result = client.listOpenPullRequests(FULL_NAME);

            // Assert
            assertThat(result).hasSize(300);
            server.verify();
        }

        @Test
        void listOpenPullRequests_serverError_throwsUnreachable() {
            // Arrange
            expectToken(PULL_REQUESTS_PERMISSIONS);
            server.expect(requestTo(OPEN_URL + 1)).andRespond(withStatus(HttpStatus.INTERNAL_SERVER_ERROR));

            // Act
            BadGatewayException exception = assertThrows(BadGatewayException.class,
                    () -> client.listOpenPullRequests(FULL_NAME));

            // Assert
            assertThat(exception.getErrorCode())
                    .isEqualTo(ExceptionDomainGithubError.UPS_GITHUB_UNREACHABLE.getCode());
            server.verify();
        }
    }

    @Nested
    class ClosedPullRequests {

        private static final String CLOSED_URL =
                REPO + "/pulls?state=closed&sort=updated&direction=desc&per_page=100&page=";
        private static final Instant SINCE = Instant.parse("2026-11-29T08:45:00Z");
        private static final String CHANGED_SINCE = "2026-11-29T09:00:00Z";

        private static String mergedPull(int number, String updatedAt) {
            return "{\"number\":" + number + ",\"title\":\"Change " + number + "\",\"state\":\"closed\","
                    + "\"draft\":false,\"merged_at\":\"" + updatedAt + "\",\"updated_at\":\"" + updatedAt + "\","
                    + "\"user\":" + user("octo", "User") + ","
                    + "\"head\":{\"ref\":\"feat/change-" + number + "\",\"sha\":\"head-sha-" + number + "\"},"
                    + "\"base\":{\"ref\":\"main\",\"sha\":\"base-sha\"}}";
        }

        @Test
        void listClosedPullRequestsUpdatedSince_onePage_asksForTheMostRecentlyChangedFirstAndMapsTheHeadCommit() {
            // Arrange
            expectToken(PULL_REQUESTS_PERMISSIONS);
            expectGet(CLOSED_URL + 1, "[" + mergedPull(17, CHANGED_SINCE) + ","
                    + mergedPull(16, SINCE.toString()) + "]");

            // Act
            List<GithubPullRequestPayload> result = client.listClosedPullRequestsUpdatedSince(FULL_NAME, SINCE);

            // Assert
            assertThat(result).extracting(GithubPullRequestPayload::number).containsExactly(17, 16);
            assertThat(result).extracting(GithubPullRequestPayload::headSha)
                    .containsExactly("head-sha-17", "head-sha-16");
            assertThat(result).extracting(GithubPullRequestPayload::state)
                    .containsExactly(GithubPullRequestState.MERGED, GithubPullRequestState.MERGED);
            server.verify();
        }

        @Test
        void listClosedPullRequestsUpdatedSince_pullRequestChangedBefore_isNotReadAndEndsThePaging() {
            // Arrange
            expectToken(PULL_REQUESTS_PERMISSIONS);
            expectGet(CLOSED_URL + 1, array(100, (Integer number) ->
                    mergedPull(number, number < 100 ? CHANGED_SINCE : "2026-11-29T08:44:59Z")));

            // Act
            List<GithubPullRequestPayload> result = client.listClosedPullRequestsUpdatedSince(FULL_NAME, SINCE);

            // Assert
            assertThat(result).hasSize(99);
            assertThat(result).extracting(GithubPullRequestPayload::number).doesNotContain(100);
            server.verify();
        }

        @Test
        void listClosedPullRequestsUpdatedSince_fullPagesChangedSince_readsOnWithoutAPageLimit() {
            // Arrange
            expectToken(PULL_REQUESTS_PERMISSIONS);
            for (int page = 1; page <= 4; page++) {
                expectGet(CLOSED_URL + page, array(100, (Integer number) -> mergedPull(number, CHANGED_SINCE)));
            }
            expectGet(CLOSED_URL + 5, "[" + mergedPull(401, CHANGED_SINCE) + "]");

            // Act
            List<GithubPullRequestPayload> result = client.listClosedPullRequestsUpdatedSince(FULL_NAME, SINCE);

            // Assert
            assertThat(result).hasSize(401);
            server.verify();
        }

        @Test
        void listClosedPullRequestsUpdatedSince_serverError_throwsUnreachable() {
            // Arrange
            expectToken(PULL_REQUESTS_PERMISSIONS);
            server.expect(requestTo(CLOSED_URL + 1)).andRespond(withStatus(HttpStatus.INTERNAL_SERVER_ERROR));

            // Act
            BadGatewayException exception = assertThrows(BadGatewayException.class,
                    () -> client.listClosedPullRequestsUpdatedSince(FULL_NAME, SINCE));

            // Assert
            assertThat(exception.getErrorCode())
                    .isEqualTo(ExceptionDomainGithubError.UPS_GITHUB_UNREACHABLE.getCode());
            server.verify();
        }
    }

    @Nested
    class Gate {

        @Test
        void activityCallsWhileNotConfigured_throwNotConfiguredWithoutRequest() {
            // Arrange
            properties.setInstallationId(null);

            // Act and assert
            List<Runnable> calls = List.of(
                    () -> client.listOpenPullRequests(FULL_NAME),
                    () -> client.listClosedPullRequestsUpdatedSince(FULL_NAME, Instant.EPOCH),
                    () -> client.listReviews(FULL_NAME, 1),
                    () -> client.listReviewComments(FULL_NAME, 1),
                    () -> client.listIssueComments(FULL_NAME, 1),
                    () -> client.listPullRequestCommits(FULL_NAME, 1),
                    () -> client.listPullRequestFiles(FULL_NAME, 1),
                    () -> client.listWorkflowRuns(FULL_NAME, "head-sha-1"),
                    () -> client.listWorkflowRunJobs(FULL_NAME, 1L),
                    () -> client.tailJobLog(FULL_NAME, 1L, 200));
            for (Runnable call : calls) {
                InternalServerErrorException exception = assertThrows(InternalServerErrorException.class, call::run);
                assertThat(exception.getErrorCode())
                        .isEqualTo(ExceptionDomainGithubError.INT_GITHUB_NOT_CONFIGURED.getCode());
            }
            server.verify();
            logServer.verify();
        }
    }
}
