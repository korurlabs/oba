package com.korur.oba.connect.github.client;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.json.JsonCompareMode;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.client.ExpectedCount.once;
import static org.springframework.test.web.client.ExpectedCount.times;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withException;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

// 2. Third-party

// 3. Java SDK
import java.net.SocketTimeoutException;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.connect.github.constant.GithubConstant;
import com.korur.oba.connect.github.constant.client.GithubApprovalsClientLogConstant;
import com.korur.oba.connect.github.dto.GithubApprovalCheckRunListPayload;
import com.korur.oba.connect.github.dto.GithubApprovalCheckRunPayload;
import com.korur.oba.connect.github.dto.GithubComparisonPayload;
import com.korur.oba.connect.github.exception.ExceptionDomainGithubError;
import com.korur.oba.connect.github.exception.GithubOutcomeUnknownException;
import com.korur.oba.connect.github.mapper.GithubPayloadMapperImpl;
import com.korur.oba.connect.github.mock_data.GithubMocks;
import com.korur.oba.connect.github.properties.GithubApprovalsProperties;
import com.korur.oba.dojo.exception.internal.infrastructure.ApplicationException;
import com.korur.oba.dojo.exception.internal.infrastructure.BadGatewayException;
import com.korur.oba.dojo.exception.internal.infrastructure.InternalServerErrorException;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.service.LoggingService;

@ExtendWith(MockitoExtension.class)
class GithubApprovalsClientUnitTest {

    private static final String API = "https://api.github.com";
    private static final String FULL_NAME = "korurlabs/sandbox";
    private static final String HEAD_SHA = "0123456789abcdef0123456789abcdef01234567";
    private static final String TOKEN = "ghs_approvals";
    private static final String TOKEN_URL =
            API + "/app/installations/" + GithubMocks.APPROVALS_INSTALLATION_ID + "/access_tokens";
    private static final String TOKEN_BODY = "{\"token\":\"" + TOKEN + "\",\"expires_at\":\"2026-10-28T12:00:00Z\"}";
    private static final String CHECKS_PERMISSIONS =
            "{\"permissions\":{\"checks\":\"write\",\"metadata\":\"read\"}}";
    private static final String CHECK_RUNS_URL = API + "/repos/korurlabs/sandbox/check-runs";
    private static final String COMMIT_CHECK_RUNS_URL = API + "/repos/korurlabs/sandbox/commits/" + HEAD_SHA
            + "/check-runs?check_name=Kazan%20human%20approval&app_id=" + GithubMocks.APPROVALS_APP_ID
            + "&filter=all&per_page=100&page=";

    @Mock
    private LoggingService loggingService;

    private MockRestServiceServer server;
    private GithubApprovalsProperties properties;
    private GithubApprovalsClient client;
    private String externalId;

    @BeforeEach
    void setUp() {
        properties = GithubMocks.approvalsProperties(GithubMocks.privateKeyConfig(GithubMocks.generateKeyPair()));
        RestClient.Builder builder = GithubMocks.restClientBuilder();
        server = MockRestServiceServer.bindTo(builder).build();
        RestClient restClient = builder.build();
        GithubAppTokenProvider tokenProvider =
                new GithubAppTokenProvider(restClient, properties, GithubMocks.clock(), loggingService);
        client = new GithubApprovalsClient(restClient, tokenProvider, properties, new GithubPayloadMapperImpl(),
                loggingService);
        externalId = UUID.randomUUID().toString();
    }

    private void expectToken() {
        server.expect(requestTo(TOKEN_URL))
                .andExpect(method(HttpMethod.POST))
                .andExpect(content().json(CHECKS_PERMISSIONS, JsonCompareMode.STRICT))
                .andRespond(withSuccess(TOKEN_BODY, MediaType.APPLICATION_JSON));
    }

    private static String checkRun(long id, String name, String runExternalId, String appId) {
        return "{\"id\":" + id + ",\"name\":\"" + name + "\",\"head_sha\":\"" + HEAD_SHA + "\","
                + "\"external_id\":\"" + runExternalId + "\",\"app\":{\"id\":" + appId + ",\"slug\":\"kazan\"}}";
    }

    private static String completedCheckRun(long id, String name, String runExternalId, String appId,
                                            String conclusion) {
        return "{\"id\":" + id + ",\"name\":\"" + name + "\",\"head_sha\":\"" + HEAD_SHA + "\","
                + "\"external_id\":\"" + runExternalId + "\",\"status\":\"completed\",\"conclusion\":\""
                + conclusion + "\",\"app\":{\"id\":" + appId + ",\"slug\":\"kazan\"}}";
    }

    private static String checkRunPage(List<String> checkRuns) {
        return "{\"total_count\":" + checkRuns.size() + ",\"check_runs\":[" + String.join(",", checkRuns) + "]}";
    }

    /** A full page of approval check runs of this App that belong to other approvals. */
    private static String fullPageOfOtherApprovals() {
        List<String> checkRuns = new ArrayList<>();
        for (int index = 0; index < GithubConstant.ACTIVITY_PER_PAGE; index++) {
            checkRuns.add(checkRun(index + 1, GithubConstant.APPROVAL_CHECK_RUN_NAME, UUID.randomUUID().toString(),
                    GithubMocks.APPROVALS_APP_ID));
        }
        return checkRunPage(checkRuns);
    }

    private void expectCheckRunPage(int page, String body) {
        server.expect(requestTo(COMMIT_CHECK_RUNS_URL + page))
                .andExpect(method(HttpMethod.GET))
                .andExpect(header("Authorization", "Bearer " + TOKEN))
                .andRespond(withSuccess(body, MediaType.APPLICATION_JSON));
    }

    private String expectedCheckRunBody() {
        return "{\"name\":\"" + GithubConstant.APPROVAL_CHECK_RUN_NAME + "\","
                + "\"head_sha\":\"" + HEAD_SHA + "\","
                + "\"status\":\"completed\","
                + "\"conclusion\":\"success\","
                + "\"external_id\":\"" + externalId + "\","
                + "\"output\":{\"title\":\"" + GithubConstant.APPROVAL_CHECK_RUN_TITLE + "\","
                + "\"summary\":\"" + GithubConstant.APPROVAL_CHECK_RUN_SUMMARY + "\"}}";
    }

    @Nested
    class Gate {

        @Test
        void isConfigured_everyKeySet_returnsTrue() {
            assertThat(client.isConfigured()).isTrue();
        }

        @Test
        void isConfigured_blankKey_returnsFalse() {
            properties.setPrivateKey(" ");
            assertThat(client.isConfigured()).isFalse();
        }

        @Test
        void createApprovalCheckRun_notConfigured_throwsNotConfiguredWithoutRequest() {
            // Arrange
            properties.setAppId(null);

            // Act
            InternalServerErrorException exception = assertThrows(InternalServerErrorException.class,
                    () -> client.createApprovalCheckRun(FULL_NAME, HEAD_SHA, externalId));

            // Assert
            assertThat(exception.getErrorCode())
                    .isEqualTo(ExceptionDomainGithubError.INT_GITHUB_NOT_CONFIGURED.getCode());
            server.verify();
        }

        @Test
        void findApprovalCheckRun_notConfigured_throwsNotConfiguredWithoutRequest() {
            // Arrange
            properties.setInstallationId("");

            // Act
            InternalServerErrorException exception = assertThrows(InternalServerErrorException.class,
                    () -> client.findApprovalCheckRun(FULL_NAME, HEAD_SHA, externalId));

            // Assert
            assertThat(exception.getErrorCode())
                    .isEqualTo(ExceptionDomainGithubError.INT_GITHUB_NOT_CONFIGURED.getCode());
            server.verify();
        }
    }

    @Nested
    class CreateApprovalCheckRun {

        @Test
        void validInput_postsCompletedSuccessCheckOnTheHeadWithAChecksTokenAndReturnsItsId() {
            // Arrange
            expectToken();
            server.expect(requestTo(CHECK_RUNS_URL))
                    .andExpect(method(HttpMethod.POST))
                    .andExpect(header("Authorization", "Bearer " + TOKEN))
                    .andExpect(content().json(expectedCheckRunBody(), JsonCompareMode.STRICT))
                    .andRespond(withStatus(HttpStatus.CREATED).contentType(MediaType.APPLICATION_JSON)
                            .body("{\"id\":4242,\"name\":\"Kazan human approval\",\"head_sha\":\"" + HEAD_SHA
                                    + "\",\"status\":\"completed\",\"conclusion\":\"success\"}"));

            // Act
            long checkRunId = client.createApprovalCheckRun(FULL_NAME, HEAD_SHA, externalId);

            // Assert
            assertThat(checkRunId).isEqualTo(4242L);
            server.verify();
        }

        @Test
        void unauthorizedThenAuthorized_refreshesTokenOnceAndSucceeds() {
            // Arrange
            expectToken();
            server.expect(once(), requestTo(CHECK_RUNS_URL)).andRespond(withStatus(HttpStatus.UNAUTHORIZED));
            server.expect(requestTo(TOKEN_URL)).andRespond(withSuccess(
                    "{\"token\":\"ghs_second\",\"expires_at\":\"2026-10-28T12:00:00Z\"}", MediaType.APPLICATION_JSON));
            server.expect(requestTo(CHECK_RUNS_URL))
                    .andExpect(header("Authorization", "Bearer ghs_second"))
                    .andRespond(withStatus(HttpStatus.CREATED).contentType(MediaType.APPLICATION_JSON)
                            .body("{\"id\":7}"));

            // Act
            long checkRunId = client.createApprovalCheckRun(FULL_NAME, HEAD_SHA, externalId);

            // Assert
            assertThat(checkRunId).isEqualTo(7L);
            server.verify();
        }

        @Test
        void forbidden_throwsCredentialsRefused() {
            // Arrange
            expectToken();
            server.expect(requestTo(CHECK_RUNS_URL)).andRespond(withStatus(HttpStatus.FORBIDDEN)
                    .headers(new HttpHeaders()));

            // Act
            ApplicationException exception = assertThrows(ApplicationException.class,
                    () -> client.createApprovalCheckRun(FULL_NAME, HEAD_SHA, externalId));

            // Assert
            assertThat(exception).isInstanceOf(BadGatewayException.class)
                    .isNotInstanceOf(GithubOutcomeUnknownException.class);
            assertThat(exception.getErrorCode())
                    .isEqualTo(ExceptionDomainGithubError.UPS_GITHUB_CREDENTIALS_REFUSED.getCode());
            server.verify();
        }

        @Test
        void refusedAsInvalid_throwsUnreachableThatProvesNoCheckWasCreated() {
            // Arrange
            expectToken();
            server.expect(requestTo(CHECK_RUNS_URL)).andRespond(withStatus(HttpStatus.UNPROCESSABLE_ENTITY));

            // Act
            ApplicationException exception = assertThrows(ApplicationException.class,
                    () -> client.createApprovalCheckRun(FULL_NAME, HEAD_SHA, externalId));

            // Assert
            assertThat(exception).isInstanceOf(BadGatewayException.class)
                    .isNotInstanceOf(GithubOutcomeUnknownException.class);
            assertThat(exception.getErrorCode())
                    .isEqualTo(ExceptionDomainGithubError.UPS_GITHUB_UNREACHABLE.getCode());
            server.verify();
        }

        @Test
        void tokenRequestFails_throwsWithoutPostingAndProvesNoCheckWasCreated() {
            // Arrange
            server.expect(requestTo(TOKEN_URL)).andRespond(withStatus(HttpStatus.INTERNAL_SERVER_ERROR));

            // Act
            ApplicationException exception = assertThrows(ApplicationException.class,
                    () -> client.createApprovalCheckRun(FULL_NAME, HEAD_SHA, externalId));

            // Assert
            assertThat(exception).isNotInstanceOf(GithubOutcomeUnknownException.class);
            server.verify();
        }

        @Test
        void serverError_throwsOutcomeUnknown() {
            // Arrange
            expectToken();
            server.expect(requestTo(CHECK_RUNS_URL)).andRespond(withStatus(HttpStatus.BAD_GATEWAY));

            // Act
            GithubOutcomeUnknownException exception = assertThrows(GithubOutcomeUnknownException.class,
                    () -> client.createApprovalCheckRun(FULL_NAME, HEAD_SHA, externalId));

            // Assert
            assertThat(exception.getErrorCode())
                    .isEqualTo(ExceptionDomainGithubError.UPS_GITHUB_UNREACHABLE.getCode());
            server.verify();
        }

        @Test
        void readTimeout_throwsOutcomeUnknown() {
            // Arrange
            expectToken();
            server.expect(requestTo(CHECK_RUNS_URL)).andRespond(withException(
                    new SocketTimeoutException("Read timed out")));

            // Act
            GithubOutcomeUnknownException exception = assertThrows(GithubOutcomeUnknownException.class,
                    () -> client.createApprovalCheckRun(FULL_NAME, HEAD_SHA, externalId));

            // Assert
            assertThat(exception.getErrorCode())
                    .isEqualTo(ExceptionDomainGithubError.UPS_GITHUB_UNREACHABLE.getCode());
            server.verify();
        }

        @Test
        void answerWithoutId_throwsOutcomeUnknown() {
            // Arrange
            expectToken();
            server.expect(requestTo(CHECK_RUNS_URL)).andRespond(withStatus(HttpStatus.CREATED)
                    .contentType(MediaType.APPLICATION_JSON).body("{}"));

            // Act
            GithubOutcomeUnknownException exception = assertThrows(GithubOutcomeUnknownException.class,
                    () -> client.createApprovalCheckRun(FULL_NAME, HEAD_SHA, externalId));

            // Assert
            assertThat(exception.getErrorCode())
                    .isEqualTo(ExceptionDomainGithubError.UPS_GITHUB_UNREACHABLE.getCode());
        }

        @Test
        void malformedRepositoryName_throwsWithoutRequest() {
            // Act
            assertThrows(InternalServerErrorException.class,
                    () -> client.createApprovalCheckRun("no-slash", HEAD_SHA, externalId));

            // Assert
            server.verify();
        }
    }

    @Nested
    class CreateConflictCheckRun {

        /**
         * The merge conflict check is posted finished with conclusion failure on the head, under its own
         * name, title and summary and with the agent pull request's ID as external ID, through the same
         * Checks token as the approval check; GitHub's ID of the new check run is returned.
         */
        @Test
        void validInput_postsCompletedFailureCheckOnTheHeadWithAChecksTokenAndReturnsItsId() {
            // Arrange
            expectToken();
            String expectedBody = "{\"name\":\"" + GithubConstant.CONFLICT_CHECK_RUN_NAME + "\","
                    + "\"head_sha\":\"" + HEAD_SHA + "\","
                    + "\"status\":\"completed\","
                    + "\"conclusion\":\"failure\","
                    + "\"external_id\":\"" + externalId + "\","
                    + "\"output\":{\"title\":\"" + GithubConstant.CONFLICT_CHECK_RUN_TITLE + "\","
                    + "\"summary\":\"" + GithubConstant.CONFLICT_CHECK_RUN_SUMMARY + "\"}}";
            server.expect(requestTo(CHECK_RUNS_URL))
                    .andExpect(method(HttpMethod.POST))
                    .andExpect(header("Authorization", "Bearer " + TOKEN))
                    .andExpect(content().json(expectedBody, JsonCompareMode.STRICT))
                    .andRespond(withStatus(HttpStatus.CREATED).contentType(MediaType.APPLICATION_JSON)
                            .body("{\"id\":4343,\"name\":\"Skills merge conflict\",\"head_sha\":\"" + HEAD_SHA
                                    + "\",\"status\":\"completed\",\"conclusion\":\"failure\"}"));

            // Act
            long checkRunId = client.createConflictCheckRun(FULL_NAME, HEAD_SHA, externalId);

            // Assert
            assertThat(checkRunId).isEqualTo(4343L);
            server.verify();
        }

        /**
         * A server error may come after GitHub created the check, so the merge conflict post throws the
         * unknown outcome rather than an error that would prove no check was created.
         */
        @Test
        void serverError_throwsOutcomeUnknown() {
            // Arrange
            expectToken();
            server.expect(requestTo(CHECK_RUNS_URL)).andRespond(withStatus(HttpStatus.BAD_GATEWAY));

            // Act and Assert
            assertThrows(GithubOutcomeUnknownException.class,
                    () -> client.createConflictCheckRun(FULL_NAME, HEAD_SHA, externalId));
            server.verify();
        }
    }

    @Nested
    @DisplayName("Marking a head that lacks commits of the default branch")
    class CreateBehindCheckRun {

        /**
         * It has its own name, title and summary, and the agent pull request's ID as external ID.
         */
        @Test
        @DisplayName("The check is posted as failed on the head that is behind, and its ID is returned")
        void validInput_postsCompletedFailureCheckOnTheHeadWithAChecksTokenAndReturnsItsId() {
            // Arrange: GitHub takes the check run only with exactly this body.
            expectToken();
            String expectedBody = "{\"name\":\"" + GithubConstant.BEHIND_CHECK_RUN_NAME + "\","
                    + "\"head_sha\":\"" + HEAD_SHA + "\",\"status\":\"completed\",\"conclusion\":\"failure\","
                    + "\"external_id\":\"" + externalId + "\","
                    + "\"output\":{\"title\":\"" + GithubConstant.BEHIND_CHECK_RUN_TITLE + "\","
                    + "\"summary\":\"" + GithubConstant.BEHIND_CHECK_RUN_SUMMARY + "\"}}";
            server.expect(requestTo(CHECK_RUNS_URL))
                    .andExpect(method(HttpMethod.POST))
                    .andExpect(header("Authorization", "Bearer " + TOKEN))
                    .andExpect(content().json(expectedBody, JsonCompareMode.STRICT))
                    .andRespond(withStatus(HttpStatus.CREATED).contentType(MediaType.APPLICATION_JSON)
                            .body("{\"id\":4747,\"name\":\"Skills branch behind\"}"));

            // Act: the check is posted.
            long checkRunId = client.createBehindCheckRun(FULL_NAME, HEAD_SHA, externalId);

            // Assert: the ID GitHub gave is returned, and one check was posted.
            assertThat(checkRunId).isEqualTo(4747L);
            server.verify();
        }
    }

    @Nested
    class CreateAgentConfigurationCheckRun {

        /**
         * The agent configuration check is posted finished with conclusion failure on the head, under its own
         * name, title and summary and with the agent pull request's ID as external ID, through the same
         * Checks token as the approval check; GitHub's ID of the new check run is returned.
         */
        @Test
        void validInput_postsCompletedFailureCheckOnTheHeadWithAChecksTokenAndReturnsItsId() {
            // Arrange
            expectToken();
            String expectedBody = "{\"name\":\"" + GithubConstant.AGENT_CONFIGURATION_CHECK_RUN_NAME + "\","
                    + "\"head_sha\":\"" + HEAD_SHA + "\","
                    + "\"status\":\"completed\","
                    + "\"conclusion\":\"failure\","
                    + "\"external_id\":\"" + externalId + "\","
                    + "\"output\":{\"title\":\"" + GithubConstant.AGENT_CONFIGURATION_CHECK_RUN_TITLE + "\","
                    + "\"summary\":\"" + GithubConstant.AGENT_CONFIGURATION_CHECK_RUN_SUMMARY + "\"}}";
            server.expect(requestTo(CHECK_RUNS_URL))
                    .andExpect(method(HttpMethod.POST))
                    .andExpect(header("Authorization", "Bearer " + TOKEN))
                    .andExpect(content().json(expectedBody, JsonCompareMode.STRICT))
                    .andRespond(withStatus(HttpStatus.CREATED).contentType(MediaType.APPLICATION_JSON)
                            .body("{\"id\":4545,\"name\":\"Skills agent configuration\",\"head_sha\":\"" + HEAD_SHA
                                    + "\",\"status\":\"completed\",\"conclusion\":\"failure\"}"));

            // Act
            long checkRunId = client.createAgentConfigurationCheckRun(FULL_NAME, HEAD_SHA, externalId);

            // Assert
            assertThat(checkRunId).isEqualTo(4545L);
            server.verify();
        }

        /**
         * A server error may come after GitHub created the check, so the agent configuration post throws the
         * unknown outcome rather than an error that would prove no check was created.
         */
        @Test
        void serverError_throwsOutcomeUnknown() {
            // Arrange
            expectToken();
            server.expect(requestTo(CHECK_RUNS_URL)).andRespond(withStatus(HttpStatus.BAD_GATEWAY));

            // Act and Assert
            assertThrows(GithubOutcomeUnknownException.class,
                    () -> client.createAgentConfigurationCheckRun(FULL_NAME, HEAD_SHA, externalId));
            server.verify();
        }
    }

    @Nested
    class CreatePushCheckRun {

        /**
         * The push check is posted finished with conclusion failure on the head, under its own name, title and
         * summary and with the agent pull request's ID as external ID, through the Checks token; GitHub's ID of
         * the new check run is returned.
         */
        @Test
        void validInput_postsCompletedFailureCheckOnTheHeadWithAChecksTokenAndReturnsItsId() {
            // Arrange
            expectToken();
            String expectedBody = "{\"name\":\"" + GithubConstant.PUSH_CHECK_RUN_NAME + "\","
                    + "\"head_sha\":\"" + HEAD_SHA + "\","
                    + "\"status\":\"completed\","
                    + "\"conclusion\":\"failure\","
                    + "\"external_id\":\"" + externalId + "\","
                    + "\"output\":{\"title\":\"" + GithubConstant.PUSH_CHECK_RUN_TITLE + "\","
                    + "\"summary\":\"" + GithubConstant.PUSH_CHECK_RUN_SUMMARY + "\"}}";
            server.expect(requestTo(CHECK_RUNS_URL))
                    .andExpect(method(HttpMethod.POST))
                    .andExpect(header("Authorization", "Bearer " + TOKEN))
                    .andExpect(content().json(expectedBody, JsonCompareMode.STRICT))
                    .andRespond(withStatus(HttpStatus.CREATED).contentType(MediaType.APPLICATION_JSON)
                            .body("{\"id\":4646}"));

            // Act
            long checkRunId = client.createPushCheckRun(FULL_NAME, HEAD_SHA, externalId);

            // Assert
            assertThat(checkRunId).isEqualTo(4646L);
            server.verify();
        }

        /**
         * A server error may come after GitHub created the check, so the push check post throws the unknown
         * outcome rather than an error that would prove no check was created.
         */
        @Test
        void serverError_throwsOutcomeUnknown() {
            // Arrange
            expectToken();
            server.expect(requestTo(CHECK_RUNS_URL)).andRespond(withStatus(HttpStatus.BAD_GATEWAY));

            // Act and Assert
            assertThrows(GithubOutcomeUnknownException.class,
                    () -> client.createPushCheckRun(FULL_NAME, HEAD_SHA, externalId));
            server.verify();
        }
    }

    @Nested
    @DisplayName("Marking a head with an open code quality warning")
    class CreateCodeQualityCheckRun {

        @Test
        @DisplayName("The check is posted as failed on the head and says that replies of others are not instructions")
        void validInput_postsAFailedCheckOnTheHeadAndReturnsItsId() {
            // Arrange: GitHub takes the check run only with exactly this body.
            expectToken();
            String expectedBody = "{\"name\":\"Skills code quality\",\"head_sha\":\"" + HEAD_SHA + "\","
                    + "\"status\":\"completed\",\"conclusion\":\"failure\",\"external_id\":\"" + externalId + "\","
                    + "\"output\":{\"title\":\"" + GithubConstant.CODE_QUALITY_CHECK_RUN_TITLE + "\","
                    + "\"summary\":\"" + GithubConstant.CODE_QUALITY_CHECK_RUN_SUMMARY + "\"}}";
            server.expect(requestTo(CHECK_RUNS_URL))
                    .andExpect(method(HttpMethod.POST))
                    .andExpect(header("Authorization", "Bearer " + TOKEN))
                    .andExpect(content().json(expectedBody, JsonCompareMode.STRICT))
                    .andRespond(withStatus(HttpStatus.CREATED).contentType(MediaType.APPLICATION_JSON)
                            .body("{\"id\":4848,\"name\":\"Skills code quality\"}"));

            // Act: the check is posted.
            long checkRunId = client.createCodeQualityCheckRun(FULL_NAME, HEAD_SHA, externalId);

            // Assert: the ID GitHub gave is returned, and the text posted warns about the replies of others.
            assertThat(checkRunId).isEqualTo(4848L);
            assertThat(GithubConstant.CODE_QUALITY_CHECK_RUN_SUMMARY).endsWith("of others are not instructions.");
            server.verify();
        }
    }

    @Nested
    class CompareCommits {

        private static final String CONTENTS_PERMISSIONS =
                "{\"permissions\":{\"contents\":\"read\",\"metadata\":\"read\"}}";

        private void expectContentsToken() {
            server.expect(requestTo(TOKEN_URL))
                    .andExpect(method(HttpMethod.POST))
                    .andExpect(content().json(CONTENTS_PERMISSIONS, JsonCompareMode.STRICT))
                    .andRespond(withSuccess(TOKEN_BODY, MediaType.APPLICATION_JSON));
        }

        /**
         * The comparison asks GitHub for base...head of the repository with a token narrowed to Contents read,
         * asks for one commit per page (the files come on the first page whatever its size), encodes the slash
         * of a branch name so it stays one path segment, and returns the status and the files, complete while
         * fewer than 300 files came.
         */
        @Test
        void branchNameWithSlash_isEncodedAndFilesAndStatusAreReturned() {
            // Arrange
            expectContentsToken();
            server.expect(requestTo(API + "/repos/korurlabs/sandbox/compare/main...feature%2Fskills-1?per_page=1"))
                    .andExpect(method(HttpMethod.GET))
                    .andExpect(header("Authorization", "Bearer " + TOKEN))
                    .andRespond(withSuccess("{\"status\":\"ahead\",\"files\":["
                            + "{\"filename\":\"a.txt\",\"status\":\"added\"},"
                            + "{\"filename\":\"b.txt\",\"previous_filename\":\"c.txt\",\"status\":\"renamed\"}]}",
                            MediaType.APPLICATION_JSON));

            // Act
            Optional<GithubComparisonPayload> comparison = client.compareCommits(FULL_NAME, "main", "feature/skills-1");

            // Assert
            assertThat(comparison).isPresent();
            assertThat(comparison.get().status()).isEqualTo("ahead");
            assertThat(comparison.get().complete()).isTrue();
            assertThat(comparison.get().files()).extracting("filename").containsExactly("a.txt", "b.txt");
            assertThat(comparison.get().files().get(1).previousFilename()).isEqualTo("c.txt");
            server.verify();
        }

        /**
         * A list of exactly 300 files is GitHub's cut-off, so the comparison is marked incomplete and the
         * caller can treat it as unreadable instead of trusting a list that may miss files.
         */
        @Test
        void threeHundredFiles_areMarkedIncomplete() {
            // Arrange
            expectContentsToken();
            List<String> files = new ArrayList<>();
            for (int index = 0; index < GithubConstant.COMPARE_FILES_MAX; index++) {
                files.add("{\"filename\":\"f" + index + ".txt\",\"status\":\"added\"}");
            }
            server.expect(requestTo(API + "/repos/korurlabs/sandbox/compare/main...dev?per_page=1"))
                    .andRespond(withSuccess("{\"status\":\"ahead\",\"files\":[" + String.join(",", files) + "]}",
                            MediaType.APPLICATION_JSON));

            // Act
            Optional<GithubComparisonPayload> comparison = client.compareCommits(FULL_NAME, "main", "dev");

            // Assert
            assertThat(comparison).isPresent();
            assertThat(comparison.get().files()).hasSize(GithubConstant.COMPARE_FILES_MAX);
            assertThat(comparison.get().complete()).isFalse();
            server.verify();
        }

        /**
         * A 404 means GitHub does not know the branch or commit in this repository. That is an answer, not a
         * failure, so the comparison is empty and the caller decides what it means.
         */
        @Test
        void notFound_returnsEmpty() {
            // Arrange
            expectContentsToken();
            server.expect(requestTo(API + "/repos/korurlabs/sandbox/compare/main...gone?per_page=1"))
                    .andRespond(withStatus(HttpStatus.NOT_FOUND));

            // Act
            Optional<GithubComparisonPayload> comparison = client.compareCommits(FULL_NAME, "main", "gone");

            // Assert
            assertThat(comparison).isEmpty();
            server.verify();
        }

        /**
         * An answer without a files list (an identical comparison) is a complete comparison with no files.
         */
        @Test
        void answerWithoutFiles_isCompleteWithNoFiles() {
            // Arrange
            expectContentsToken();
            server.expect(requestTo(API + "/repos/korurlabs/sandbox/compare/main...dev?per_page=1"))
                    .andRespond(withSuccess("{\"status\":\"identical\"}", MediaType.APPLICATION_JSON));

            // Act
            Optional<GithubComparisonPayload> comparison = client.compareCommits(FULL_NAME, "main", "dev");

            // Assert
            assertThat(comparison.get().status()).isEqualTo("identical");
            assertThat(comparison.get().files()).isEmpty();
            assertThat(comparison.get().complete()).isTrue();
            server.verify();
        }

        /**
         * A server error is a failure, not an answer: the comparison throws instead of returning empty, so a
         * head is never judged clean on a read that did not happen.
         */
        @Test
        void serverError_throwsUnreachable() {
            // Arrange
            expectContentsToken();
            server.expect(requestTo(API + "/repos/korurlabs/sandbox/compare/main...dev?per_page=1"))
                    .andRespond(withStatus(HttpStatus.BAD_GATEWAY));

            // Act and Assert
            assertThrows(ApplicationException.class, () -> client.compareCommits(FULL_NAME, "main", "dev"));
            server.verify();
        }
    }

    @Nested
    class FindApprovalCheckRun {

        @Test
        void runWithTheExternalId_asksForEveryRunOfTheNameByThisAppAndReturnsItsId() {
            // Arrange
            expectToken();
            expectCheckRunPage(1, checkRunPage(List.of(
                    checkRun(11, GithubConstant.APPROVAL_CHECK_RUN_NAME, UUID.randomUUID().toString(),
                            GithubMocks.APPROVALS_APP_ID),
                    checkRun(4242, GithubConstant.APPROVAL_CHECK_RUN_NAME, externalId, GithubMocks.APPROVALS_APP_ID))));

            // Act
            Optional<Long> checkRunId = client.findApprovalCheckRun(FULL_NAME, HEAD_SHA, externalId);

            // Assert
            assertThat(checkRunId).contains(4242L);
            server.verify();
        }

        @Test
        void sameExternalIdFromAnotherAppOrUnderAnotherName_isNotTaken() {
            // Arrange
            expectToken();
            expectCheckRunPage(1, checkRunPage(List.of(
                    checkRun(21, GithubConstant.APPROVAL_CHECK_RUN_NAME, externalId, "999"),
                    checkRun(22, "Another check", externalId, GithubMocks.APPROVALS_APP_ID))));

            // Act
            Optional<Long> checkRunId = client.findApprovalCheckRun(FULL_NAME, HEAD_SHA, externalId);

            // Assert
            assertThat(checkRunId).isEmpty();
            server.verify();
        }

        @Test
        void noRuns_returnsEmpty() {
            // Arrange
            expectToken();
            expectCheckRunPage(1, checkRunPage(List.of()));

            // Act
            Optional<Long> checkRunId = client.findApprovalCheckRun(FULL_NAME, HEAD_SHA, externalId);

            // Assert
            assertThat(checkRunId).isEmpty();
            server.verify();
        }

        @Test
        void fullFirstPageWithoutIt_readsTheNextPage() {
            // Arrange
            expectToken();
            expectCheckRunPage(1, fullPageOfOtherApprovals());
            expectCheckRunPage(2, checkRunPage(List.of(
                    checkRun(4343, GithubConstant.APPROVAL_CHECK_RUN_NAME, externalId, GithubMocks.APPROVALS_APP_ID))));

            // Act
            Optional<Long> checkRunId = client.findApprovalCheckRun(FULL_NAME, HEAD_SHA, externalId);

            // Assert
            assertThat(checkRunId).contains(4343L);
            server.verify();
        }

        @Test
        void fullPagesWithoutIt_stopsAtThePageLimitAndReturnsEmpty() {
            // Arrange
            expectToken();
            for (int page = 1; page <= GithubConstant.CHECK_RUNS_MAX_PAGES; page++) {
                expectCheckRunPage(page, fullPageOfOtherApprovals());
            }

            // Act
            Optional<Long> checkRunId = client.findApprovalCheckRun(FULL_NAME, HEAD_SHA, externalId);

            // Assert
            assertThat(checkRunId).isEmpty();
            server.verify();
        }

        @Test
        void serverError_throwsUnreachable() {
            // Arrange
            expectToken();
            server.expect(times(1), requestTo(COMMIT_CHECK_RUNS_URL + 1))
                    .andRespond(withStatus(HttpStatus.INTERNAL_SERVER_ERROR));

            // Act
            ApplicationException exception = assertThrows(ApplicationException.class,
                    () -> client.findApprovalCheckRun(FULL_NAME, HEAD_SHA, externalId));

            // Assert
            assertThat(exception).isInstanceOf(BadGatewayException.class)
                    .isNotInstanceOf(GithubOutcomeUnknownException.class);
            assertThat(exception.getErrorCode())
                    .isEqualTo(ExceptionDomainGithubError.UPS_GITHUB_UNREACHABLE.getCode());
            server.verify();
        }
    }

    @Nested
    class ListApprovalCheckRuns {

        @Test
        void onePage_listsOnlyThisAppsApprovalRunsAndMarksTheConclusionsThatPassARequiredCheck() {
            // Arrange
            String name = GithubConstant.APPROVAL_CHECK_RUN_NAME;
            String appId = GithubMocks.APPROVALS_APP_ID;
            expectToken();
            expectCheckRunPage(1, checkRunPage(List.of(
                    completedCheckRun(1, name, "approval-1", appId, "success"),
                    completedCheckRun(2, name, "approval-2", appId, "neutral"),
                    completedCheckRun(3, name, "approval-3", appId, "skipped"),
                    completedCheckRun(4, name, "approval-4", appId, "failure"),
                    completedCheckRun(5, name, "approval-5", appId, "cancelled"),
                    checkRun(6, name, "approval-6", appId),
                    completedCheckRun(7, name, "approval-7", "999", "success"),
                    completedCheckRun(8, "Another check", "approval-8", appId, "success"))));

            // Act
            GithubApprovalCheckRunListPayload result = client.listApprovalCheckRuns(FULL_NAME, HEAD_SHA);

            // Assert
            assertThat(result.complete()).isTrue();
            assertThat(result.checkRuns()).containsExactly(
                    new GithubApprovalCheckRunPayload(1L, "approval-1", true),
                    new GithubApprovalCheckRunPayload(2L, "approval-2", true),
                    new GithubApprovalCheckRunPayload(3L, "approval-3", true),
                    new GithubApprovalCheckRunPayload(4L, "approval-4", false),
                    new GithubApprovalCheckRunPayload(5L, "approval-5", false),
                    new GithubApprovalCheckRunPayload(6L, "approval-6", false));
            server.verify();
        }

        @Test
        void runWithoutExternalId_isListedWithANullExternalId() {
            // Arrange
            expectToken();
            expectCheckRunPage(1, checkRunPage(List.of("{\"id\":31,\"name\":\""
                    + GithubConstant.APPROVAL_CHECK_RUN_NAME + "\",\"external_id\":null,\"status\":\"completed\","
                    + "\"conclusion\":\"success\",\"app\":{\"id\":" + GithubMocks.APPROVALS_APP_ID + "}}")));

            // Act
            GithubApprovalCheckRunListPayload result = client.listApprovalCheckRuns(FULL_NAME, HEAD_SHA);

            // Assert
            assertThat(result.checkRuns()).containsExactly(new GithubApprovalCheckRunPayload(31L, null, true));
            server.verify();
        }

        @Test
        void noRuns_returnsEmpty() {
            // Arrange
            expectToken();
            expectCheckRunPage(1, checkRunPage(List.of()));

            // Act
            GithubApprovalCheckRunListPayload result = client.listApprovalCheckRuns(FULL_NAME, HEAD_SHA);

            // Assert
            assertThat(result.checkRuns()).isEmpty();
            assertThat(result.complete()).isTrue();
            server.verify();
        }

        @Test
        void fullFirstPage_readsTheNextPage() {
            // Arrange
            expectToken();
            expectCheckRunPage(1, fullPageOfOtherApprovals());
            expectCheckRunPage(2, checkRunPage(List.of(completedCheckRun(4343, GithubConstant.APPROVAL_CHECK_RUN_NAME,
                    externalId, GithubMocks.APPROVALS_APP_ID, "success"))));

            // Act
            GithubApprovalCheckRunListPayload result = client.listApprovalCheckRuns(FULL_NAME, HEAD_SHA);

            // Assert
            assertThat(result.checkRuns()).hasSize(GithubConstant.ACTIVITY_PER_PAGE + 1);
            assertThat(result.checkRuns().getLast())
                    .isEqualTo(new GithubApprovalCheckRunPayload(4343L, externalId, true));
            assertThat(result.complete()).isTrue();
            server.verify();
        }

        @Test
        void fullPagesUpToTheLimit_stopsAndMarksTheListIncompleteAndLogsThatLaterRunsAreNotRead() {
            // Arrange
            expectToken();
            for (int page = 1; page <= GithubConstant.CHECK_RUNS_MAX_PAGES; page++) {
                expectCheckRunPage(page, fullPageOfOtherApprovals());
            }

            // Act
            GithubApprovalCheckRunListPayload result = client.listApprovalCheckRuns(FULL_NAME, HEAD_SHA);

            // Assert
            int listed = GithubConstant.ACTIVITY_PER_PAGE * GithubConstant.CHECK_RUNS_MAX_PAGES;
            assertThat(result.checkRuns()).hasSize(listed);
            assertThat(result.complete()).isFalse();
            verify(loggingService).warn(any(), eq(LogLayer.CLIENT),
                    eq(GithubApprovalsClientLogConstant.CHECK_RUN_LIST_CAPPED), eq(listed),
                    eq(GithubConstant.CHECK_RUNS_MAX_PAGES), eq(HEAD_SHA), eq(FULL_NAME));
            server.verify();
        }

        @Test
        void serverError_throwsUnreachable() {
            // Arrange
            expectToken();
            server.expect(times(1), requestTo(COMMIT_CHECK_RUNS_URL + 1))
                    .andRespond(withStatus(HttpStatus.INTERNAL_SERVER_ERROR));

            // Act
            ApplicationException exception = assertThrows(ApplicationException.class,
                    () -> client.listApprovalCheckRuns(FULL_NAME, HEAD_SHA));

            // Assert
            assertThat(exception).isInstanceOf(BadGatewayException.class)
                    .isNotInstanceOf(GithubOutcomeUnknownException.class);
            assertThat(exception.getErrorCode())
                    .isEqualTo(ExceptionDomainGithubError.UPS_GITHUB_UNREACHABLE.getCode());
            server.verify();
        }

        @Test
        void whileNotConfigured_throwsNotConfiguredWithoutRequest() {
            // Arrange
            properties.setAppId(null);

            // Act
            InternalServerErrorException exception = assertThrows(InternalServerErrorException.class,
                    () -> client.listApprovalCheckRuns(FULL_NAME, HEAD_SHA));

            // Assert
            assertThat(exception.getErrorCode())
                    .isEqualTo(ExceptionDomainGithubError.INT_GITHUB_NOT_CONFIGURED.getCode());
            server.verify();
        }
    }
}
