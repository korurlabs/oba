package com.korur.oba.connect.github.client;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Named;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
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
import static org.springframework.test.web.client.ExpectedCount.once;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.queryParam;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withException;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;

// 2. Third-party

// 3. Java SDK
import java.net.SocketTimeoutException;
import java.time.Instant;
import java.util.Collections;
import java.util.List;

// 4. Internal
import com.korur.oba.connect.github.constant.GithubConstant;
import com.korur.oba.connect.github.dto.GithubBranchRuleListPayload;
import com.korur.oba.connect.github.dto.GithubBranchRulePayload;
import com.korur.oba.connect.github.dto.GithubCheckRunListPayload;
import com.korur.oba.connect.github.dto.GithubCheckRunPayload;
import com.korur.oba.connect.github.dto.GithubMergeStatePayload;
import com.korur.oba.connect.github.dto.GithubReviewPayload;
import com.korur.oba.connect.github.exception.ExceptionDomainGithubError;
import com.korur.oba.connect.github.exception.GithubOutcomeUnknownException;
import com.korur.oba.connect.github.mapper.GithubPayloadMapperImpl;
import com.korur.oba.connect.github.mock_data.GithubMocks;
import com.korur.oba.connect.github.properties.GithubReviewerProperties;
import com.korur.oba.connect.github.validator.GithubReviewerValidator;
import com.korur.oba.dojo.exception.enums.ExceptionInternalError;
import com.korur.oba.dojo.exception.internal.infrastructure.ApplicationException;
import com.korur.oba.dojo.exception.internal.infrastructure.BadGatewayException;
import com.korur.oba.dojo.exception.internal.infrastructure.InternalServerErrorException;
import com.korur.oba.dojo.logging.service.LoggingService;

@ExtendWith(MockitoExtension.class)
class GithubReviewerClientUnitTest {

    private static final String FULL_NAME = "korurlabs/sandbox";
    private static final int NUMBER = 42;
    private static final String HEAD_SHA = "0123456789abcdef0123456789abcdef01234567";
    private static final String TOKEN = "ghp_reviewer0123456789";
    private static final String BODY = "backend/src/Foo.java:12 the null check is missing";
    private static final String REVIEWS_URL = "https://api.github.com/repos/korurlabs/sandbox/pulls/42/reviews";
    private static final String REVIEW_URL = "https://github.com/korurlabs/sandbox/pull/42#pullrequestreview-80";
    private static final String GRAPHQL_URL = "https://api.github.com/graphql";
    private static final String NODE_ID = "PR_kwDOAbc42";
    private static final String PULL_REQUEST_URL = "https://api.github.com/repos/korurlabs/sandbox/pulls/42";
    private static final String CHECK_NAME = "pr-size-limit";
    private static final long GITHUB_ACTIONS_APP_ID = 15368L;
    private static final String CHECK_RUNS_URL = "https://api.github.com/repos/korurlabs/sandbox/commits/" + HEAD_SHA
            + "/check-runs?check_name=pr-size-limit&app_id=15368&per_page=100";
    private static final String BRANCH = "main";
    private static final String BRANCH_RULES_URL =
            "https://api.github.com/repos/korurlabs/sandbox/rules/branches/main?per_page=100";
    private static final String DESCRIPTION =
            "Adds the null check.\n\n<!-- skills-agent:f1e0e251-6728-4505-b5da-7805a0841b59 -->";

    @Mock
    private LoggingService loggingService;

    private MockRestServiceServer server;
    private GithubReviewerProperties properties;
    private GithubReviewerClient client;

    @BeforeEach
    void setUp() {
        properties = new GithubReviewerProperties();
        properties.setToken(TOKEN);
        RestClient.Builder builder = GithubMocks.restClientBuilder();
        server = MockRestServiceServer.bindTo(builder).build();
        client = new GithubReviewerClient(builder.build(), properties, new GithubPayloadMapperImpl(),
                new GithubReviewerValidator(properties, loggingService), loggingService);
    }

    /** The body GitHub must receive for an approval of the head. */
    private static String expectedApprovalBody() {
        return "{\"commit_id\":\"" + HEAD_SHA + "\",\"event\":\"APPROVE\",\"body\":\"" + BODY + "\"}";
    }

    /** GitHub's answer to a stored approval. */
    private static String storedApproval() {
        return "{\"id\":80,\"user\":{\"login\":\"reviewer-agent-1\",\"type\":\"User\"},\"body\":\"" + BODY + "\","
                + "\"state\":\"APPROVED\",\"commit_id\":\"" + HEAD_SHA + "\",\"html_url\":\"" + REVIEW_URL + "\","
                + "\"submitted_at\":\"2026-12-10T10:00:00Z\"}";
    }

    /** The body GitHub's GraphQL API must receive to turn on auto-merge at the head, with no merge method. */
    private static String expectedAutoMergeBody() {
        return "{\"query\":\"mutation($pullRequestId: ID!, $expectedHeadOid: GitObjectID!) { "
                + "enablePullRequestAutoMerge(input: {pullRequestId: $pullRequestId, expectedHeadOid: $expectedHeadOid})"
                + " { clientMutationId } }\",\"variables\":{\"pullRequestId\":\"" + NODE_ID + "\","
                + "\"expectedHeadOid\":\"" + HEAD_SHA + "\"}}";
    }

    @Nested
    @DisplayName("Telling whether the reviewer account's token is set")
    class IsTokenSet {

        /** A set token turns agent reviews on. */
        @Test
        @DisplayName("A set token is reported as set")
        void tokenSet_isTrue() {
            // Act and Assert: the token from the setup is set.
            assertThat(client.isTokenSet()).isTrue();
        }

        /** A blank token keeps agent reviews off. */
        @Test
        @DisplayName("A token of only spaces is reported as not set")
        void blankToken_isFalse() {
            // Arrange: the environment set only spaces.
            properties.setToken(" ");

            // Act and Assert: the client reports the token as not set.
            assertThat(client.isTokenSet()).isFalse();
        }
    }

    @Nested
    @DisplayName("Posting a review")
    class CreateReview {

        /** The review goes to GitHub once, on the head, with the reviewer account's token, and comes back mapped. */
        @Test
        @DisplayName("A review is posted on the head with the reviewer token and its ID, state and address come back")
        void validInput_postsTheReviewOnTheHeadAndReturnsIt() {
            // Arrange: GitHub stores the approval.
            server.expect(once(), requestTo(REVIEWS_URL))
                    .andExpect(method(HttpMethod.POST))
                    .andExpect(header("Authorization", "Bearer " + TOKEN))
                    .andExpect(content().json(expectedApprovalBody(), JsonCompareMode.STRICT))
                    .andRespond(withStatus(HttpStatus.OK).contentType(MediaType.APPLICATION_JSON)
                            .body(storedApproval()));

            // Act: the approval is posted.
            GithubReviewPayload review = client.createReview(FULL_NAME, NUMBER, HEAD_SHA, "APPROVE", BODY);

            // Assert: the stored review is returned as GitHub named it.
            assertThat(review.id()).isEqualTo(80L);
            assertThat(review.state()).isEqualTo("APPROVED");
            assertThat(review.htmlUrl()).isEqualTo(REVIEW_URL);
            assertThat(review.commitId()).isEqualTo(HEAD_SHA);
            assertThat(review.submittedAt()).isEqualTo(Instant.parse("2026-12-10T10:00:00Z"));
            server.verify();
        }

        /** Without a token nothing reaches GitHub. */
        @Test
        @DisplayName("A blank token is refused as not configured before anything is sent")
        void blankToken_throwsNotConfiguredWithoutRequest() {
            // Arrange: the token is blank.
            properties.setToken("");

            // Act: a review is posted.
            InternalServerErrorException exception = assertThrows(InternalServerErrorException.class,
                    () -> client.createReview(FULL_NAME, NUMBER, HEAD_SHA, "APPROVE", BODY));

            // Assert: the refusal names the missing configuration, and no request went out.
            assertThat(exception.getErrorCode()).isEqualTo(ExceptionDomainGithubError.INT_GITHUB_NOT_CONFIGURED.getCode());
            server.verify();
        }

        /** A name without an owner and a repository cannot be turned into an address. */
        @Test
        @DisplayName("A repository name without an owner is refused before anything is sent")
        void nameWithoutOwner_throwsUnexpectedWithoutRequest() {
            // Act: a review is posted for a name with no "/".
            InternalServerErrorException exception = assertThrows(InternalServerErrorException.class,
                    () -> client.createReview("sandbox", NUMBER, HEAD_SHA, "APPROVE", BODY));

            // Assert: the refusal is unexpected, and no request went out.
            assertThat(exception.getErrorCode()).isEqualTo(ExceptionInternalError.UNEXPECTED.getCode());
            server.verify();
        }

        /** A refused token is reported as refused credentials and never carried in the refusal. */
        @Test
        @DisplayName("A token GitHub refuses answers refused credentials, once, without the token in the refusal")
        void unauthorized_throwsCredentialsRefusedOnceWithoutTheToken() {
            // Arrange: GitHub refuses the token.
            server.expect(once(), requestTo(REVIEWS_URL)).andRespond(withStatus(HttpStatus.UNAUTHORIZED));

            // Act: a review is posted.
            BadGatewayException exception = assertThrows(BadGatewayException.class,
                    () -> client.createReview(FULL_NAME, NUMBER, HEAD_SHA, "APPROVE", BODY));

            // Assert: the refusal names refused credentials, holds no token and the post was sent once.
            assertThat(exception.getErrorCode())
                    .isEqualTo(ExceptionDomainGithubError.UPS_GITHUB_CREDENTIALS_REFUSED.getCode());
            assertThat(String.valueOf(exception.getMessage())).doesNotContain(TOKEN);
            assertThat(String.valueOf(exception.getErrorValues())).doesNotContain(TOKEN);
            server.verify();
        }

        /** A review GitHub rejected was not stored, so it is not reported as an unknown outcome. */
        @Test
        @DisplayName("A review GitHub rejects answers unreachable, not an unknown outcome, and is not sent again")
        void unprocessable_throwsUnreachableNotOutcomeUnknown() {
            // Arrange: GitHub rejects the review, for example on a commit that is not in the pull request.
            server.expect(once(), requestTo(REVIEWS_URL)).andRespond(withStatus(HttpStatus.UNPROCESSABLE_ENTITY));

            // Act: a review is posted.
            BadGatewayException exception = assertThrows(BadGatewayException.class,
                    () -> client.createReview(FULL_NAME, NUMBER, HEAD_SHA, "APPROVE", BODY));

            // Assert: the refusal is GitHub's, with no claim that the review may exist.
            assertThat(exception).isNotInstanceOf(GithubOutcomeUnknownException.class);
            assertThat(exception.getErrorCode()).isEqualTo(ExceptionDomainGithubError.UPS_GITHUB_UNREACHABLE.getCode());
            server.verify();
        }

        /** A server error may come after GitHub stored the review, so the post is not repeated. */
        @Test
        @DisplayName("A server error answers an unknown outcome and the review is not posted again")
        void serverError_throwsOutcomeUnknownWithoutRetry() {
            // Arrange: GitHub answers with a server error once.
            server.expect(once(), requestTo(REVIEWS_URL)).andRespond(withStatus(HttpStatus.BAD_GATEWAY));

            // Act and Assert: the outcome is unknown, and only one post was sent.
            assertThrows(GithubOutcomeUnknownException.class,
                    () -> client.createReview(FULL_NAME, NUMBER, HEAD_SHA, "APPROVE", BODY));
            server.verify();
        }

        /** A timeout may come after GitHub stored the review, so the post is not repeated. */
        @Test
        @DisplayName("A timeout answers an unknown outcome and the review is not posted again")
        void timeout_throwsOutcomeUnknownWithoutRetry() {
            // Arrange: the call times out.
            server.expect(once(), requestTo(REVIEWS_URL))
                    .andRespond(withException(new SocketTimeoutException("read timed out")));

            // Act and Assert: the outcome is unknown, and only one post was sent.
            assertThrows(GithubOutcomeUnknownException.class,
                    () -> client.createReview(FULL_NAME, NUMBER, HEAD_SHA, "APPROVE", BODY));
            server.verify();
        }

        /** A success answer without the review's ID leaves open whether a review was stored. */
        @Test
        @DisplayName("A success answer without a review ID answers an unknown outcome")
        void answerWithoutId_throwsOutcomeUnknown() {
            // Arrange: GitHub answers success with an empty object.
            server.expect(once(), requestTo(REVIEWS_URL))
                    .andRespond(withStatus(HttpStatus.OK).contentType(MediaType.APPLICATION_JSON).body("{}"));

            // Act and Assert: the outcome is unknown.
            assertThrows(GithubOutcomeUnknownException.class,
                    () -> client.createReview(FULL_NAME, NUMBER, HEAD_SHA, "APPROVE", BODY));
            server.verify();
        }
    }

    @Nested
    @DisplayName("Turning on auto-merge")
    class EnableAutoMerge {

        /** The mutation goes to GitHub once, for the pull request's node at the approved head. */
        @Test
        @DisplayName("Auto-merge is asked for once at the approved head with the reviewer token and no merge method")
        void validInput_sendsTheMutationAtTheApprovedHead() {
            // Arrange: GitHub turns auto-merge on.
            server.expect(once(), requestTo(GRAPHQL_URL))
                    .andExpect(method(HttpMethod.POST))
                    .andExpect(header("Authorization", "Bearer " + TOKEN))
                    .andExpect(content().json(expectedAutoMergeBody(), JsonCompareMode.STRICT))
                    .andRespond(withStatus(HttpStatus.OK).contentType(MediaType.APPLICATION_JSON)
                            .body("{\"data\":{\"enablePullRequestAutoMerge\":{\"clientMutationId\":null}}}"));

            // Act: auto-merge is turned on.
            client.enableAutoMerge(FULL_NAME, NUMBER, NODE_ID, HEAD_SHA);

            // Assert: the one mutation was sent.
            server.verify();
        }

        /** GitHub refuses a mutation with status 200 and an errors list, which must not pass as success. */
        @Test
        @DisplayName("A 200 answer with GraphQL errors answers unreachable")
        void answerWithErrors_throwsUnreachable() {
            // Arrange: GitHub refuses, for example because auto-merge is off for the repository.
            server.expect(once(), requestTo(GRAPHQL_URL))
                    .andRespond(withStatus(HttpStatus.OK).contentType(MediaType.APPLICATION_JSON)
                            .body("{\"data\":{\"enablePullRequestAutoMerge\":null},\"errors\":[{\"type\":"
                                    + "\"UNPROCESSABLE\",\"message\":\"Auto merge is not allowed for this "
                                    + "repository\"}]}"));

            // Act: auto-merge is turned on.
            BadGatewayException exception = assertThrows(BadGatewayException.class,
                    () -> client.enableAutoMerge(FULL_NAME, NUMBER, NODE_ID, HEAD_SHA));

            // Assert: the refusal names GitHub as unreachable and the mutation was sent once.
            assertThat(exception.getErrorCode()).isEqualTo(ExceptionDomainGithubError.UPS_GITHUB_UNREACHABLE.getCode());
            server.verify();
        }

        /** A server error left auto-merge off as far as anyone knows, so it is reported as unreachable. */
        @Test
        @DisplayName("A server error answers unreachable")
        void serverError_throwsUnreachable() {
            // Arrange: GitHub answers with a server error.
            server.expect(once(), requestTo(GRAPHQL_URL)).andRespond(withStatus(HttpStatus.BAD_GATEWAY));

            // Act: auto-merge is turned on.
            BadGatewayException exception = assertThrows(BadGatewayException.class,
                    () -> client.enableAutoMerge(FULL_NAME, NUMBER, NODE_ID, HEAD_SHA));

            // Assert: the refusal names GitHub as unreachable.
            assertThat(exception.getErrorCode()).isEqualTo(ExceptionDomainGithubError.UPS_GITHUB_UNREACHABLE.getCode());
            server.verify();
        }

        /** A refused token is reported as refused credentials and never carried in the refusal. */
        @Test
        @DisplayName("A token GitHub refuses answers refused credentials without the token in the refusal")
        void unauthorized_throwsCredentialsRefusedWithoutTheToken() {
            // Arrange: GitHub refuses the token.
            server.expect(once(), requestTo(GRAPHQL_URL)).andRespond(withStatus(HttpStatus.UNAUTHORIZED));

            // Act: auto-merge is turned on.
            BadGatewayException exception = assertThrows(BadGatewayException.class,
                    () -> client.enableAutoMerge(FULL_NAME, NUMBER, NODE_ID, HEAD_SHA));

            // Assert: the refusal names refused credentials and holds no token.
            assertThat(exception.getErrorCode())
                    .isEqualTo(ExceptionDomainGithubError.UPS_GITHUB_CREDENTIALS_REFUSED.getCode());
            assertThat(String.valueOf(exception.getMessage())).doesNotContain(TOKEN);
            server.verify();
        }

        /** Without a token nothing reaches GitHub. */
        @Test
        @DisplayName("A blank token answers not configured and sends nothing")
        void blankToken_throwsNotConfiguredWithoutRequest() {
            // Arrange: the environment set only spaces.
            properties.setToken(" ");

            // Act: auto-merge is turned on.
            InternalServerErrorException exception = assertThrows(InternalServerErrorException.class,
                    () -> client.enableAutoMerge(FULL_NAME, NUMBER, NODE_ID, HEAD_SHA));

            // Assert: the refusal names the missing configuration, and no request was sent.
            assertThat(exception.getErrorCode())
                    .isEqualTo(ExceptionDomainGithubError.INT_GITHUB_NOT_CONFIGURED.getCode());
            server.verify();
        }
    }

    @Nested
    @DisplayName("Reading a pull request's description")
    class FindPullRequestDescription {

        /** The description is read once with the reviewer account's token and comes back as GitHub stored it. */
        @Test
        @DisplayName("The description is read once with the reviewer token and returned as GitHub stored it")
        void validInput_readsTheDescriptionWithTheReviewerToken() {
            // Arrange: GitHub answers with the pull request and its description, with line breaks.
            server.expect(once(), requestTo(PULL_REQUEST_URL))
                    .andExpect(method(HttpMethod.GET))
                    .andExpect(header("Authorization", "Bearer " + TOKEN))
                    .andRespond(withStatus(HttpStatus.OK).contentType(MediaType.APPLICATION_JSON)
                            .body("{\"number\":42,\"title\":\"Null check\",\"body\":\"Adds the null check.\\n\\n"
                                    + "<!-- skills-agent:f1e0e251-6728-4505-b5da-7805a0841b59 -->\"}"));

            // Act: the description is read.
            String description = client.findPullRequestDescription(FULL_NAME, NUMBER);

            // Assert: the description came back with its line breaks, after one read.
            assertThat(description).isEqualTo(DESCRIPTION);
            server.verify();
        }

        /** GitHub answers null for a pull request without a description. */
        @Test
        @DisplayName("A pull request without a description answers null")
        void noDescription_answersNull() {
            // Arrange: GitHub answers with a pull request whose description is null.
            server.expect(once(), requestTo(PULL_REQUEST_URL))
                    .andRespond(withStatus(HttpStatus.OK).contentType(MediaType.APPLICATION_JSON)
                            .body("{\"number\":42,\"body\":null}"));

            // Act: the description is read.
            String description = client.findPullRequestDescription(FULL_NAME, NUMBER);

            // Assert: there is no description.
            assertThat(description).isNull();
            server.verify();
        }

        /** Without a token nothing reaches GitHub. */
        @Test
        @DisplayName("A blank token answers not configured and sends nothing")
        void blankToken_throwsNotConfiguredWithoutRequest() {
            // Arrange: the token is blank.
            properties.setToken("");

            // Act: the description is read.
            InternalServerErrorException exception = assertThrows(InternalServerErrorException.class,
                    () -> client.findPullRequestDescription(FULL_NAME, NUMBER));

            // Assert: the refusal names the missing configuration, and no request went out.
            assertThat(exception.getErrorCode())
                    .isEqualTo(ExceptionDomainGithubError.INT_GITHUB_NOT_CONFIGURED.getCode());
            server.verify();
        }

        /** A name without an owner and a repository cannot be turned into an address. */
        @Test
        @DisplayName("A repository name without an owner is refused before anything is sent")
        void nameWithoutOwner_throwsUnexpectedWithoutRequest() {
            // Act: the description is read for a name with no "/".
            InternalServerErrorException exception = assertThrows(InternalServerErrorException.class,
                    () -> client.findPullRequestDescription("sandbox", NUMBER));

            // Assert: the refusal is unexpected, and no request went out.
            assertThat(exception.getErrorCode()).isEqualTo(ExceptionInternalError.UNEXPECTED.getCode());
            server.verify();
        }

        /** A refused token is reported as refused credentials and never carried in the refusal. */
        @Test
        @DisplayName("A token GitHub refuses answers refused credentials without the token in the refusal")
        void unauthorized_throwsCredentialsRefusedWithoutTheToken() {
            // Arrange: GitHub refuses the token.
            server.expect(once(), requestTo(PULL_REQUEST_URL)).andRespond(withStatus(HttpStatus.UNAUTHORIZED));

            // Act: the description is read.
            BadGatewayException exception = assertThrows(BadGatewayException.class,
                    () -> client.findPullRequestDescription(FULL_NAME, NUMBER));

            // Assert: the refusal names refused credentials and holds no token.
            assertThat(exception.getErrorCode())
                    .isEqualTo(ExceptionDomainGithubError.UPS_GITHUB_CREDENTIALS_REFUSED.getCode());
            assertThat(String.valueOf(exception.getMessage())).doesNotContain(TOKEN);
            server.verify();
        }

        /** A read that timed out has no answer, so GitHub counts as unreachable. */
        @Test
        @DisplayName("A timeout answers unreachable")
        void timeout_throwsUnreachable() {
            // Arrange: the call times out.
            server.expect(once(), requestTo(PULL_REQUEST_URL))
                    .andRespond(withException(new SocketTimeoutException("read timed out")));

            // Act: the description is read.
            BadGatewayException exception = assertThrows(BadGatewayException.class,
                    () -> client.findPullRequestDescription(FULL_NAME, NUMBER));

            // Assert: the refusal names GitHub as unreachable.
            assertThat(exception.getErrorCode()).isEqualTo(ExceptionDomainGithubError.UPS_GITHUB_UNREACHABLE.getCode());
            server.verify();
        }
    }

    @Nested
    @DisplayName("Replacing a pull request's description")
    class UpdatePullRequestDescription {

        /** Only the description is sent, once, with the reviewer account's token, so nothing else changes. */
        @Test
        @DisplayName("Only the description is sent once with the reviewer token")
        void validInput_sendsOnlyTheDescriptionWithTheReviewerToken() {
            // Arrange: GitHub takes the new description.
            server.expect(once(), requestTo(PULL_REQUEST_URL))
                    .andExpect(method(HttpMethod.PATCH))
                    .andExpect(header("Authorization", "Bearer " + TOKEN))
                    .andExpect(content().json("{\"body\":\"Adds the null check.\\n\\n"
                            + "<!-- skills-agent:f1e0e251-6728-4505-b5da-7805a0841b59 -->\"}", JsonCompareMode.STRICT))
                    .andRespond(withStatus(HttpStatus.OK).contentType(MediaType.APPLICATION_JSON)
                            .body("{\"number\":42}"));

            // Act: the description is replaced.
            client.updatePullRequestDescription(FULL_NAME, NUMBER, DESCRIPTION);

            // Assert: the one edit was sent with only the description.
            server.verify();
        }

        /** Without a token nothing reaches GitHub. */
        @Test
        @DisplayName("A blank token answers not configured and sends nothing")
        void blankToken_throwsNotConfiguredWithoutRequest() {
            // Arrange: the environment set only spaces.
            properties.setToken(" ");

            // Act: the description is replaced.
            InternalServerErrorException exception = assertThrows(InternalServerErrorException.class,
                    () -> client.updatePullRequestDescription(FULL_NAME, NUMBER, DESCRIPTION));

            // Assert: the refusal names the missing configuration, and no request was sent.
            assertThat(exception.getErrorCode())
                    .isEqualTo(ExceptionDomainGithubError.INT_GITHUB_NOT_CONFIGURED.getCode());
            server.verify();
        }

        /** A name without an owner and a repository cannot be turned into an address. */
        @Test
        @DisplayName("A repository name without an owner is refused before anything is sent")
        void nameWithoutOwner_throwsUnexpectedWithoutRequest() {
            // Act: the description is replaced for a name with no "/".
            InternalServerErrorException exception = assertThrows(InternalServerErrorException.class,
                    () -> client.updatePullRequestDescription("sandbox", NUMBER, DESCRIPTION));

            // Assert: the refusal is unexpected, and no request went out.
            assertThat(exception.getErrorCode()).isEqualTo(ExceptionInternalError.UNEXPECTED.getCode());
            server.verify();
        }

        /** A token without write access is refused by GitHub, which is reported as refused credentials. */
        @Test
        @DisplayName("An edit GitHub forbids answers refused credentials without the token in the refusal")
        void forbidden_throwsCredentialsRefusedWithoutTheToken() {
            // Arrange: GitHub forbids the edit, as it does for a token without write access.
            server.expect(once(), requestTo(PULL_REQUEST_URL)).andRespond(withStatus(HttpStatus.FORBIDDEN));

            // Act: the description is replaced.
            BadGatewayException exception = assertThrows(BadGatewayException.class,
                    () -> client.updatePullRequestDescription(FULL_NAME, NUMBER, DESCRIPTION));

            // Assert: the refusal names refused credentials and holds no token.
            assertThat(exception.getErrorCode())
                    .isEqualTo(ExceptionDomainGithubError.UPS_GITHUB_CREDENTIALS_REFUSED.getCode());
            assertThat(String.valueOf(exception.getMessage())).doesNotContain(TOKEN);
            server.verify();
        }

        /** An edit can be sent again without harm, so a server error is reported as unreachable. */
        @Test
        @DisplayName("A server error answers unreachable")
        void serverError_throwsUnreachable() {
            // Arrange: GitHub answers with a server error.
            server.expect(once(), requestTo(PULL_REQUEST_URL)).andRespond(withStatus(HttpStatus.BAD_GATEWAY));

            // Act: the description is replaced.
            BadGatewayException exception = assertThrows(BadGatewayException.class,
                    () -> client.updatePullRequestDescription(FULL_NAME, NUMBER, DESCRIPTION));

            // Assert: the refusal names GitHub as unreachable, not an unknown outcome.
            assertThat(exception).isNotInstanceOf(GithubOutcomeUnknownException.class);
            assertThat(exception.getErrorCode()).isEqualTo(ExceptionDomainGithubError.UPS_GITHUB_UNREACHABLE.getCode());
            server.verify();
        }
    }

    @Nested
    @DisplayName("Reading the check runs of one name on a commit")
    class ListCheckRuns {

        /**
         * The runs are read once with the reviewer account's token, for the name and the app, and each run's
         * conclusion comes back.
         */
        @Test
        @DisplayName("The runs of the name and the app on the commit are read once with the reviewer token, with "
                + "their conclusions")
        void validInput_readsTheRunsOfTheNameAndTheAppWithTheReviewerToken() {
            // Arrange: GitHub answers the read for the name and the app with two runs of the check on the commit, one
            // passed and one still running.
            server.expect(once(), requestTo(CHECK_RUNS_URL))
                    .andExpect(method(HttpMethod.GET))
                    .andExpect(queryParam("app_id", "15368"))
                    .andExpect(header("Authorization", "Bearer " + TOKEN))
                    .andRespond(withStatus(HttpStatus.OK).contentType(MediaType.APPLICATION_JSON)
                            .body("{\"total_count\":2,\"check_runs\":["
                                    + "{\"id\":11,\"name\":\"pr-size-limit\",\"status\":\"completed\","
                                    + "\"conclusion\":\"success\",\"app\":{\"id\":15368}},"
                                    + "{\"id\":12,\"name\":\"pr-size-limit\",\"status\":\"in_progress\","
                                    + "\"conclusion\":null,\"app\":{\"id\":15368}}]}"));

            // Act: the runs of the check are read.
            GithubCheckRunListPayload checkRuns = client.listCheckRuns(FULL_NAME, NUMBER, HEAD_SHA, CHECK_NAME,
                    GITHUB_ACTIONS_APP_ID);

            // Assert: both runs came back with their conclusions in GitHub's order, as the whole list, after one read.
            assertThat(checkRuns.checkRuns()).extracting(GithubCheckRunPayload::conclusion)
                    .containsExactly("success", null);
            assertThat(checkRuns.complete()).isTrue();
            server.verify();
        }

        /** A commit without a run of the name answers an empty list that is whole. */
        @Test
        @DisplayName("A commit without a run of the name answers no runs and a whole list")
        void noRun_answersAnEmptyWholeList() {
            // Arrange: GitHub holds no run of the check on the commit.
            server.expect(once(), requestTo(CHECK_RUNS_URL))
                    .andRespond(withStatus(HttpStatus.OK).contentType(MediaType.APPLICATION_JSON)
                            .body("{\"total_count\":0,\"check_runs\":[]}"));

            // Act: the runs of the check are read.
            GithubCheckRunListPayload checkRuns = client.listCheckRuns(FULL_NAME, NUMBER, HEAD_SHA, CHECK_NAME,
                    GITHUB_ACTIONS_APP_ID);

            // Assert: no run came back, and nothing is missing.
            assertThat(checkRuns.checkRuns()).isEmpty();
            assertThat(checkRuns.complete()).isTrue();
            server.verify();
        }

        /** Runs beyond the one page read may not have passed, so the list says it is not whole. */
        @Test
        @DisplayName("A commit with more runs of the name than one page holds answers an incomplete list")
        void moreRunsThanOnePage_answersAnIncompleteList() {
            // Arrange: GitHub counts 101 runs of the check but the page holds one.
            server.expect(once(), requestTo(CHECK_RUNS_URL))
                    .andRespond(withStatus(HttpStatus.OK).contentType(MediaType.APPLICATION_JSON)
                            .body("{\"total_count\":101,\"check_runs\":[{\"id\":11,\"name\":\"pr-size-limit\","
                                    + "\"conclusion\":\"success\",\"app\":{\"id\":15368}}]}"));

            // Act: the runs of the check are read.
            GithubCheckRunListPayload checkRuns = client.listCheckRuns(FULL_NAME, NUMBER, HEAD_SHA, CHECK_NAME,
                    GITHUB_ACTIONS_APP_ID);

            // Assert: the run read came back, and the list is marked incomplete.
            assertThat(checkRuns.checkRuns()).extracting(GithubCheckRunPayload::conclusion).containsExactly("success");
            assertThat(checkRuns.complete()).isFalse();
            server.verify();
        }

        /**
         * Any app with checks access can post a run of the same name, so a run another app posted, or one that names
         * no app, is left out even when GitHub returns it.
         */
        @Test
        @DisplayName("A run of the name that another app posted, or that names no app, is left out")
        void runOfAnotherApp_isLeftOut() {
            // Arrange: GitHub returns a run of the app, a run of another app and a run that names no app.
            server.expect(once(), requestTo(CHECK_RUNS_URL))
                    .andRespond(withStatus(HttpStatus.OK).contentType(MediaType.APPLICATION_JSON)
                            .body("{\"total_count\":3,\"check_runs\":["
                                    + "{\"id\":11,\"name\":\"pr-size-limit\",\"conclusion\":\"failure\","
                                    + "\"app\":{\"id\":15368}},"
                                    + "{\"id\":12,\"name\":\"pr-size-limit\",\"conclusion\":\"success\","
                                    + "\"app\":{\"id\":99}},"
                                    + "{\"id\":13,\"name\":\"pr-size-limit\",\"conclusion\":\"success\"}]}"));

            // Act: the runs of the check are read.
            GithubCheckRunListPayload checkRuns = client.listCheckRuns(FULL_NAME, NUMBER, HEAD_SHA, CHECK_NAME,
                    GITHUB_ACTIONS_APP_ID);

            // Assert: only the app's run came back, and the list GitHub sent was whole.
            assertThat(checkRuns.checkRuns()).extracting(GithubCheckRunPayload::conclusion).containsExactly("failure");
            assertThat(checkRuns.complete()).isTrue();
            server.verify();
        }

        /** Without a token nothing reaches GitHub. */
        @Test
        @DisplayName("A blank token answers not configured and sends nothing")
        void blankToken_throwsNotConfiguredWithoutRequest() {
            // Arrange: the token is blank.
            properties.setToken("");

            // Act: the runs of the check are read.
            InternalServerErrorException exception = assertThrows(InternalServerErrorException.class,
                    () -> client.listCheckRuns(FULL_NAME, NUMBER, HEAD_SHA, CHECK_NAME, GITHUB_ACTIONS_APP_ID));

            // Assert: the refusal names the missing configuration, and no request went out.
            assertThat(exception.getErrorCode())
                    .isEqualTo(ExceptionDomainGithubError.INT_GITHUB_NOT_CONFIGURED.getCode());
            server.verify();
        }

        /** A name without an owner and a repository cannot be turned into an address. */
        @Test
        @DisplayName("A repository name without an owner is refused before anything is sent")
        void nameWithoutOwner_throwsUnexpectedWithoutRequest() {
            // Act: the runs of the check are read for a name with no "/".
            InternalServerErrorException exception = assertThrows(InternalServerErrorException.class,
                    () -> client.listCheckRuns("sandbox", NUMBER, HEAD_SHA, CHECK_NAME, GITHUB_ACTIONS_APP_ID));

            // Assert: the refusal is unexpected, and no request went out.
            assertThat(exception.getErrorCode()).isEqualTo(ExceptionInternalError.UNEXPECTED.getCode());
            server.verify();
        }

        /** A read changes nothing on GitHub, so a server error is reported as unreachable. */
        @Test
        @DisplayName("A server error answers unreachable")
        void serverError_throwsUnreachable() {
            // Arrange: GitHub answers with a server error.
            server.expect(once(), requestTo(CHECK_RUNS_URL)).andRespond(withStatus(HttpStatus.BAD_GATEWAY));

            // Act: the runs of the check are read.
            BadGatewayException exception = assertThrows(BadGatewayException.class,
                    () -> client.listCheckRuns(FULL_NAME, NUMBER, HEAD_SHA, CHECK_NAME, GITHUB_ACTIONS_APP_ID));

            // Assert: the refusal names GitHub as unreachable.
            assertThat(exception.getErrorCode()).isEqualTo(ExceptionDomainGithubError.UPS_GITHUB_UNREACHABLE.getCode());
            server.verify();
        }
    }

    @Nested
    @DisplayName("Reading the active rules of a branch")
    class ListBranchRules {

        // GitHub answers the read of the rules of the main branch with this body.
        private void gitHubShowsTheRules(String body) {
            server.expect(once(), requestTo(BRANCH_RULES_URL))
                    .andRespond(withStatus(HttpStatus.OK).contentType(MediaType.APPLICATION_JSON).body(body));
        }

        // A "/" in a branch name is encoded, so the name stays one part of the address.
        @ParameterizedTest
        @CsvSource({"main, main", "release/2.0, release%2F2.0"})
        @DisplayName("The rules of the branch are read once with the reviewer token, one page of 100")
        void validInput_readsTheRulesOfTheBranchWithTheReviewerToken(String branch, String branchInTheAddress) {
            // Arrange: GitHub answers the read for the branch without a rule.
            server.expect(once(), requestTo("https://api.github.com/repos/korurlabs/sandbox/rules/branches/"
                            + branchInTheAddress + "?per_page=100"))
                    .andExpect(method(HttpMethod.GET))
                    .andExpect(header("Authorization", "Bearer " + TOKEN))
                    .andRespond(withStatus(HttpStatus.OK).contentType(MediaType.APPLICATION_JSON).body("[]"));

            // Act: the rules of the branch are read.
            GithubBranchRuleListPayload branchRules = client.listBranchRules(FULL_NAME, NUMBER, branch);

            // Assert: no rule came back, nothing is missing, and one read went out.
            assertThat(branchRules.rules()).isEmpty();
            assertThat(branchRules.complete()).isTrue();
            server.verify();
        }

        @Test
        @DisplayName("Every rule comes back in GitHub's order, and a setting GitHub did not give reads as not set")
        void rulesOfSeveralTypes_comeBackInOrderWithTheirSettings() {
            // Arrange: a strict rule with two checks, a pull request rule, a rule without settings and a rule of a
            // type with other settings.
            gitHubShowsTheRules("[{\"type\":\"required_status_checks\",\"ruleset_id\":7,\"parameters\":{"
                    + "\"strict_required_status_checks_policy\":true,\"required_status_checks\":["
                    + "{\"context\":\"backend-build-test\",\"integration_id\":15368},"
                    + "{\"context\":\"pr-size-limit\"}]}},"
                    + "{\"type\":\"pull_request\",\"parameters\":{\"required_approving_review_count\":2,"
                    + "\"dismiss_stale_reviews_on_push\":true,\"require_last_push_approval\":true}},"
                    + "{\"type\":\"deletion\"},"
                    + "{\"type\":\"merge_queue\",\"parameters\":{\"merge_method\":\"SQUASH\"}}]");

            // Act: the rules of the branch are read.
            GithubBranchRuleListPayload branchRules = client.listBranchRules(FULL_NAME, NUMBER, BRANCH);

            // Assert: the four rules came back with their settings, as the whole list.
            assertThat(branchRules.rules()).containsExactly(
                    new GithubBranchRulePayload("required_status_checks", true, 2, 0, false, false),
                    new GithubBranchRulePayload("pull_request", false, 0, 2, true, true),
                    new GithubBranchRulePayload("deletion", false, 0, 0, false, false),
                    new GithubBranchRulePayload("merge_queue", false, 0, 0, false, false));
            assertThat(branchRules.complete()).isTrue();
            server.verify();
        }

        // A rule nobody can name still applies to the branch, so it must not disappear.
        @ParameterizedTest
        @ValueSource(strings = {"null", "{\"parameters\":{\"required_approving_review_count\":0}}"})
        @DisplayName("An empty entry and an entry without a type stay in the list with a null type")
        void ruleWithoutAType_staysInTheListWithANullType(String entry) {
            // Arrange: GitHub sends the entry before a rule with a type.
            gitHubShowsTheRules("[" + entry + ",{\"type\":\"deletion\"}]");

            // Act: the rules of the branch are read.
            GithubBranchRuleListPayload branchRules = client.listBranchRules(FULL_NAME, NUMBER, BRANCH);

            // Assert: the entry kept its place, with nothing set.
            assertThat(branchRules.rules()).containsExactly(
                    new GithubBranchRulePayload(null, false, 0, 0, false, false),
                    new GithubBranchRulePayload("deletion", false, 0, 0, false, false));
            server.verify();
        }

        // GitHub gives no total, so only a page that is not full proves that no rule is missing.
        @ParameterizedTest
        @CsvSource({"99, true", "100, false"})
        @DisplayName("A full page of 100 rules answers an incomplete list, and one rule less a whole one")
        void pageOfRules_isCompleteOnlyWhenNotFull(int ruleCount, boolean complete) {
            // Arrange: GitHub sends that many rules.
            gitHubShowsTheRules("[" + String.join(",", Collections.nCopies(ruleCount, "{\"type\":\"deletion\"}"))
                    + "]");

            // Act: the rules of the branch are read.
            GithubBranchRuleListPayload branchRules = client.listBranchRules(FULL_NAME, NUMBER, BRANCH);

            // Assert: every rule came back, and the list says whether rules may be missing.
            assertThat(branchRules.rules()).hasSize(ruleCount);
            assertThat(branchRules.complete()).isEqualTo(complete);
            server.verify();
        }

        @Test
        @DisplayName("An answer without a body answers no rules and a whole list")
        void answerWithoutBody_answersAnEmptyWholeList() {
            // Arrange: GitHub answers without a body.
            server.expect(once(), requestTo(BRANCH_RULES_URL)).andRespond(withStatus(HttpStatus.OK));

            // Act: the rules of the branch are read.
            GithubBranchRuleListPayload branchRules = client.listBranchRules(FULL_NAME, NUMBER, BRANCH);

            // Assert: no rule came back, and nothing is missing.
            assertThat(branchRules.rules()).isEmpty();
            assertThat(branchRules.complete()).isTrue();
            server.verify();
        }

        @Test
        @DisplayName("A refused read answers refused credentials without the token in the refusal")
        void forbidden_throwsCredentialsRefusedWithoutTheToken() {
            // Arrange: GitHub refuses the read.
            server.expect(once(), requestTo(BRANCH_RULES_URL)).andRespond(withStatus(HttpStatus.FORBIDDEN));

            // Act: the rules of the branch are read.
            BadGatewayException exception = assertThrows(BadGatewayException.class,
                    () -> client.listBranchRules(FULL_NAME, NUMBER, BRANCH));

            // Assert: the refusal names the cause, and no token.
            assertThat(exception.getErrorCode())
                    .isEqualTo(ExceptionDomainGithubError.UPS_GITHUB_CREDENTIALS_REFUSED.getCode());
            assertThat(String.valueOf(exception.getMessage())).doesNotContain(TOKEN);
            server.verify();
        }

        @Test
        @DisplayName("A server error answers unreachable")
        void serverError_throwsUnreachable() {
            // Arrange: GitHub answers with a server error.
            server.expect(once(), requestTo(BRANCH_RULES_URL)).andRespond(withStatus(HttpStatus.BAD_GATEWAY));

            // Act: the rules of the branch are read.
            BadGatewayException exception = assertThrows(BadGatewayException.class,
                    () -> client.listBranchRules(FULL_NAME, NUMBER, BRANCH));

            // Assert: the refusal names GitHub as unreachable.
            assertThat(exception.getErrorCode()).isEqualTo(ExceptionDomainGithubError.UPS_GITHUB_UNREACHABLE.getCode());
            server.verify();
        }

        @Test
        @DisplayName("A call without an answer answers unreachable")
        void timeout_throwsUnreachable() {
            // Arrange: GitHub does not answer in time.
            server.expect(once(), requestTo(BRANCH_RULES_URL))
                    .andRespond(withException(new SocketTimeoutException("Read timed out")));

            // Act: the rules of the branch are read.
            BadGatewayException exception = assertThrows(BadGatewayException.class,
                    () -> client.listBranchRules(FULL_NAME, NUMBER, BRANCH));

            // Assert: the refusal names GitHub as unreachable.
            assertThat(exception.getErrorCode()).isEqualTo(ExceptionDomainGithubError.UPS_GITHUB_UNREACHABLE.getCode());
            server.verify();
        }

        @Test
        @DisplayName("A blank token answers not configured and sends nothing")
        void blankToken_throwsNotConfiguredWithoutRequest() {
            // Arrange: the token is blank.
            properties.setToken("");

            // Act: the rules of the branch are read.
            InternalServerErrorException exception = assertThrows(InternalServerErrorException.class,
                    () -> client.listBranchRules(FULL_NAME, NUMBER, BRANCH));

            // Assert: the refusal names the missing configuration, and no request went out.
            assertThat(exception.getErrorCode())
                    .isEqualTo(ExceptionDomainGithubError.INT_GITHUB_NOT_CONFIGURED.getCode());
            server.verify();
        }

        // A name without an owner and a repository cannot be turned into an address.
        @Test
        @DisplayName("A repository name without an owner is refused before anything is sent")
        void nameWithoutOwner_throwsUnexpectedWithoutRequest() {
            // Act: the rules are read for a name with no "/".
            InternalServerErrorException exception = assertThrows(InternalServerErrorException.class,
                    () -> client.listBranchRules("sandbox", NUMBER, BRANCH));

            // Assert: the refusal is unexpected, and no request went out.
            assertThat(exception.getErrorCode()).isEqualTo(ExceptionInternalError.UNEXPECTED.getCode());
            server.verify();
        }
    }

    @Nested
    @DisplayName("Telling whether auto-merge is on")
    class IsAutoMergeOn {

        // GitHub answers the read of the pull request with this body.
        private void gitHubShowsThePullRequest(String body) {
            server.expect(once(), requestTo(PULL_REQUEST_URL))
                    .andExpect(method(HttpMethod.GET))
                    .andExpect(header("Authorization", "Bearer " + TOKEN))
                    .andRespond(withStatus(HttpStatus.OK).contentType(MediaType.APPLICATION_JSON).body(body));
        }

        // GitHub names the auto-merge only while it is on.
        @Test
        @DisplayName("An open pull request with an auto-merge has it on")
        void autoMergeSet_isTrue() {
            // Arrange: the pull request names its auto-merge.
            gitHubShowsThePullRequest(
                    "{\"number\":42,\"state\":\"open\",\"auto_merge\":{\"merge_method\":\"squash\"}}");

            // Act and Assert: auto-merge is on.
            assertThat(client.isAutoMergeOn(FULL_NAME, NUMBER)).isTrue();
            server.verify();
        }

        @Test
        @DisplayName("An open pull request with a null auto-merge has it off")
        void autoMergeNull_isFalse() {
            // Arrange: the pull request names no auto-merge.
            gitHubShowsThePullRequest("{\"number\":42,\"state\":\"open\",\"auto_merge\":null}");

            // Act and Assert: auto-merge is off.
            assertThat(client.isAutoMergeOn(FULL_NAME, NUMBER)).isFalse();
            server.verify();
        }

        // An answer that is no pull request must not read as auto-merge being off.
        @Test
        @DisplayName("An empty object answers unreachable")
        void emptyObject_throwsUnreachable() {
            // Arrange: GitHub answers an empty object.
            gitHubShowsThePullRequest("{}");

            // Act: the auto-merge is read.
            BadGatewayException exception = assertThrows(BadGatewayException.class,
                    () -> client.isAutoMergeOn(FULL_NAME, NUMBER));

            // Assert: the refusal names GitHub as unreachable.
            assertThat(exception.getErrorCode()).isEqualTo(ExceptionDomainGithubError.UPS_GITHUB_UNREACHABLE.getCode());
            server.verify();
        }

        // No body says nothing about the auto-merge.
        @Test
        @DisplayName("An answer without a body answers unreachable")
        void answerWithoutBody_throwsUnreachable() {
            // Arrange: GitHub answers without a body.
            server.expect(once(), requestTo(PULL_REQUEST_URL)).andRespond(withStatus(HttpStatus.OK));

            // Act: the auto-merge is read.
            BadGatewayException exception = assertThrows(BadGatewayException.class,
                    () -> client.isAutoMergeOn(FULL_NAME, NUMBER));

            // Assert: the refusal names the cause.
            assertThat(exception.getErrorCode())
                    .isEqualTo(ExceptionDomainGithubError.UPS_GITHUB_UNREACHABLE.getCode());
            server.verify();
        }

        // A read changes nothing on GitHub.
        @Test
        @DisplayName("A server error answers unreachable")
        void serverError_throwsUnreachable() {
            // Arrange: GitHub answers with a server error.
            server.expect(once(), requestTo(PULL_REQUEST_URL)).andRespond(withStatus(HttpStatus.BAD_GATEWAY));

            // Act: the auto-merge is read.
            BadGatewayException exception = assertThrows(BadGatewayException.class,
                    () -> client.isAutoMergeOn(FULL_NAME, NUMBER));

            // Assert: the refusal names the cause.
            assertThat(exception.getErrorCode())
                    .isEqualTo(ExceptionDomainGithubError.UPS_GITHUB_UNREACHABLE.getCode());
            server.verify();
        }

        @Test
        @DisplayName("A token GitHub refuses answers refused credentials without the token in the refusal")
        void unauthorized_throwsCredentialsRefusedWithoutTheToken() {
            // Arrange: GitHub refuses the token.
            server.expect(once(), requestTo(PULL_REQUEST_URL)).andRespond(withStatus(HttpStatus.UNAUTHORIZED));

            // Act: the auto-merge is read.
            BadGatewayException exception = assertThrows(BadGatewayException.class,
                    () -> client.isAutoMergeOn(FULL_NAME, NUMBER));

            // Assert: the refusal names the cause, and no token.
            assertThat(exception.getErrorCode())
                    .isEqualTo(ExceptionDomainGithubError.UPS_GITHUB_CREDENTIALS_REFUSED.getCode());
            assertThat(String.valueOf(exception.getMessage())).doesNotContain(TOKEN);
            server.verify();
        }

        @Test
        @DisplayName("A blank token answers not configured and sends nothing")
        void blankToken_throwsNotConfiguredWithoutRequest() {
            // Arrange: the token is blank.
            properties.setToken("");

            // Act: the auto-merge is read.
            InternalServerErrorException exception = assertThrows(InternalServerErrorException.class,
                    () -> client.isAutoMergeOn(FULL_NAME, NUMBER));

            // Assert: the refusal names the cause.
            assertThat(exception.getErrorCode())
                    .isEqualTo(ExceptionDomainGithubError.INT_GITHUB_NOT_CONFIGURED.getCode());
            server.verify();
        }

        // A name without an owner and a repository cannot be turned into an address.
        @Test
        @DisplayName("A repository name without an owner is refused before anything is sent")
        void nameWithoutOwner_throwsUnexpectedWithoutRequest() {
            // Act: the auto-merge is read for a name with no "/".
            InternalServerErrorException exception = assertThrows(InternalServerErrorException.class,
                    () -> client.isAutoMergeOn("sandbox", NUMBER));

            // Assert: the refusal names the cause.
            assertThat(exception.getErrorCode())
                    .isEqualTo(ExceptionInternalError.UNEXPECTED.getCode());
            server.verify();
        }
    }

    @Nested
    @DisplayName("Turning off auto-merge")
    class DisableAutoMerge {

        // Auto-merge goes off whichever commit it was turned on for, so no head is sent.
        @Test
        @DisplayName("The mutation names only the pull request and is sent once with the reviewer token")
        void validInput_sendsTheMutationWithoutAHead() {
            // Arrange: GitHub takes the mutation.
            server.expect(once(), requestTo(GRAPHQL_URL))
                    .andExpect(method(HttpMethod.POST))
                    .andExpect(header("Authorization", "Bearer " + TOKEN))
                    .andExpect(content().json("{\"query\":\"mutation($pullRequestId: ID!) { "
                            + "disablePullRequestAutoMerge(input: {pullRequestId: $pullRequestId}) "
                            + "{ clientMutationId } }\",\"variables\":{\"pullRequestId\":\"" + NODE_ID + "\"}}",
                            JsonCompareMode.STRICT))
                    .andRespond(withStatus(HttpStatus.OK).contentType(MediaType.APPLICATION_JSON)
                            .body("{\"data\":{\"disablePullRequestAutoMerge\":{\"clientMutationId\":null}}}"));

            // Act: auto-merge is turned off.
            client.disableAutoMerge(FULL_NAME, NUMBER, NODE_ID);

            // Assert: the one mutation was sent.
            server.verify();
        }

        // A refused mutation must not pass as turned off.
        @Test
        @DisplayName("A 200 answer with GraphQL errors answers unreachable")
        void answerWithErrors_throwsUnreachable() {
            // Arrange: GitHub refuses the mutation with status 200.
            server.expect(once(), requestTo(GRAPHQL_URL))
                    .andRespond(withStatus(HttpStatus.OK).contentType(MediaType.APPLICATION_JSON)
                            .body("{\"errors\":[{\"message\":\"Resource not accessible\"}]}"));

            // Act: auto-merge is turned off.
            BadGatewayException exception = assertThrows(BadGatewayException.class,
                    () -> client.disableAutoMerge(FULL_NAME, NUMBER, NODE_ID));

            // Assert: the refusal names the cause.
            assertThat(exception.getErrorCode())
                    .isEqualTo(ExceptionDomainGithubError.UPS_GITHUB_UNREACHABLE.getCode());
            server.verify();
        }

        // Turning auto-merge off twice changes nothing, so no outcome is unknown.
        @Test
        @DisplayName("A server error answers unreachable")
        void serverError_throwsUnreachable() {
            // Arrange: GitHub answers with a server error.
            server.expect(once(), requestTo(GRAPHQL_URL)).andRespond(withStatus(HttpStatus.BAD_GATEWAY));

            // Act: auto-merge is turned off.
            BadGatewayException exception = assertThrows(BadGatewayException.class,
                    () -> client.disableAutoMerge(FULL_NAME, NUMBER, NODE_ID));

            // Assert: the refusal names the cause.
            assertThat(exception.getErrorCode())
                    .isEqualTo(ExceptionDomainGithubError.UPS_GITHUB_UNREACHABLE.getCode());
            server.verify();
        }

        @Test
        @DisplayName("A token GitHub refuses answers refused credentials without the token in the refusal")
        void unauthorized_throwsCredentialsRefusedWithoutTheToken() {
            // Arrange: GitHub refuses the token.
            server.expect(once(), requestTo(GRAPHQL_URL)).andRespond(withStatus(HttpStatus.UNAUTHORIZED));

            // Act: auto-merge is turned off.
            BadGatewayException exception = assertThrows(BadGatewayException.class,
                    () -> client.disableAutoMerge(FULL_NAME, NUMBER, NODE_ID));

            // Assert: the refusal names the cause, and no token.
            assertThat(exception.getErrorCode())
                    .isEqualTo(ExceptionDomainGithubError.UPS_GITHUB_CREDENTIALS_REFUSED.getCode());
            assertThat(String.valueOf(exception.getMessage())).doesNotContain(TOKEN);
            server.verify();
        }

        @Test
        @DisplayName("A blank token answers not configured and sends nothing")
        void blankToken_throwsNotConfiguredWithoutRequest() {
            // Arrange: the token is blank.
            properties.setToken("");

            // Act: auto-merge is turned off.
            InternalServerErrorException exception = assertThrows(InternalServerErrorException.class,
                    () -> client.disableAutoMerge(FULL_NAME, NUMBER, NODE_ID));

            // Assert: the refusal names the cause.
            assertThat(exception.getErrorCode())
                    .isEqualTo(ExceptionDomainGithubError.INT_GITHUB_NOT_CONFIGURED.getCode());
            server.verify();
        }
    }

    @Nested
    @DisplayName("Reading the head and an open code quality warning")
    class ReadMergeState {

        // GitHub's answer for the head with these review threads: blocked, not approved and without auto-merge.
        private static String aMergeState(String threads, boolean moreThreads) {
            return aMergeState("null", "BLOCKED", false, "null", threads, moreThreads);
        }

        // GitHub's answer for the head with these merge fields and review threads; the decision and the auto-merge
        // are JSON values.
        private static String aMergeState(String decision, String mergeState, boolean queued, String autoMerge,
                                          String threads, boolean moreThreads) {
            return "{\"data\":{\"node\":{\"headRefOid\":\"" + HEAD_SHA + "\",\"reviewDecision\":" + decision
                    + ",\"mergeStateStatus\":\"" + mergeState + "\",\"isInMergeQueue\":" + queued
                    + ",\"autoMergeRequest\":" + autoMerge + ",\"reviewThreads\":{\"pageInfo\":"
                    + "{\"hasNextPage\":" + moreThreads + "},\"nodes\":[" + threads + "]}}}}";
        }

        // A review thread that an account of this type opened.
        private static String aThread(boolean resolved, String authorType, String login) {
            return "{\"isResolved\":" + resolved + ",\"comments\":{\"nodes\":[{\"author\":{\"__typename\":\""
                    + authorType + "\",\"login\":\"" + login + "\"}}]}}";
        }

        // GitHub takes the query once, with the reviewer token and no variable but the node ID.
        private void gitHubAnswers(HttpStatus status, String body) {
            server.expect(once(), requestTo(GRAPHQL_URL))
                    .andExpect(method(HttpMethod.POST))
                    .andExpect(header("Authorization", "Bearer " + TOKEN))
                    .andExpect(content().json("{\"query\":\"" + GithubConstant.MERGE_STATE_QUERY
                            + "\",\"variables\":{\"pullRequestId\":\"" + NODE_ID + "\"}}", JsonCompareMode.STRICT))
                    .andRespond(withStatus(status).contentType(MediaType.APPLICATION_JSON).body(body));
        }

        // Reads the merge state and expects this refusal.
        private void assertRefused(String nodeId, ExceptionDomainGithubError error) {
            ApplicationException refusal = assertThrows(ApplicationException.class,
                    () -> client.readMergeState(FULL_NAME, NUMBER, nodeId));
            assertThat(refusal.getErrorCode()).isEqualTo(error.getCode());
        }

        static List<Named<String>> threadsWithoutAWarning() {
            return List.of(
                    Named.of("a person's thread", aThread(false, "User", "github-code-quality")),
                    Named.of("another bot's thread", aThread(false, "Bot", "dependabot")),
                    Named.of("no author", "{\"isResolved\":false,\"comments\":{\"nodes\":[{\"author\":null}]}}"),
                    Named.of("no comment", "{\"isResolved\":false,\"comments\":{\"nodes\":[]}}"),
                    Named.of("no thread", ""));
        }

        @ParameterizedTest
        @ValueSource(strings = {"github-code-quality", "github-code-quality[bot]"})
        @DisplayName("An unresolved thread of the analysis is an open warning, under both forms of its login")
        void openWarning_isReportedWithTheHead(String login) {
            // Arrange: the analysis opened a thread after a person did.
            gitHubAnswers(HttpStatus.OK, aMergeState(aThread(false, "User", "octocat") + ","
                    + aThread(false, "Bot", login), false));

            // Act and Assert: the warning is open on the head.
            assertThat(client.readMergeState(FULL_NAME, NUMBER, NODE_ID))
                    .isEqualTo(new GithubMergeStatePayload(HEAD_SHA, true, false, "BLOCKED", false, false));
        }

        @ParameterizedTest(name = "decision {0}, auto-merge {1}, queued {2}")
        @CsvSource(delimiter = '|', quoteCharacter = '\'', value = {
                "\"APPROVED\"          | {\"enabledAt\":\"2026-12-28T10:00:00Z\"} | false | true  | true",
                "\"APPROVED\"          | null                                 | true  | true  | false",
                "\"CHANGES_REQUESTED\" | {\"enabledAt\":\"2026-12-28T10:00:00Z\"} | false | false | true",
                "null                | null                                 | false | false | false"})
        @DisplayName("The approval, merge state, auto-merge and merge queue are read; no decision is no approval")
        void mergeFields_areRead(String decision, String autoMerge, boolean queued, boolean approved,
                                 boolean autoMergeOn) {
            // Arrange: GitHub shows a clean pull request with these fields and no review thread.
            gitHubAnswers(HttpStatus.OK, aMergeState(decision, "CLEAN", queued, autoMerge, "", false));

            // Act and Assert: each field is told as GitHub shows it.
            assertThat(client.readMergeState(FULL_NAME, NUMBER, NODE_ID)).isEqualTo(
                    new GithubMergeStatePayload(HEAD_SHA, false, approved, "CLEAN", autoMergeOn, queued));
        }

        @ParameterizedTest(name = "{0}")
        @MethodSource("threadsWithoutAWarning")
        @DisplayName("A thread the analysis did not open is no warning")
        void otherThread_isNoWarning(String threads) {
            // Arrange: GitHub shows only this.
            gitHubAnswers(HttpStatus.OK, aMergeState(threads, false));

            // Act and Assert: no warning is open.
            assertThat(client.readMergeState(FULL_NAME, NUMBER, NODE_ID).codeQualityWarningOpen()).isFalse();
        }

        @Test
        @DisplayName("A resolved thread of the analysis is no open warning")
        void resolvedWarning_isNotOpen() {
            // Arrange: the warning was resolved.
            gitHubAnswers(HttpStatus.OK, aMergeState(aThread(true, "Bot", "github-code-quality"), false));

            // Act and Assert: no warning is open.
            assertThat(client.readMergeState(FULL_NAME, NUMBER, NODE_ID).codeQualityWarningOpen()).isFalse();
        }

        @Test
        @DisplayName("More threads than were read, without a warning among them, count as no open warning")
        void moreThreadsWithoutAWarning_isNoOpenWarning() {
            // Arrange: GitHub has more threads than the one it shows.
            gitHubAnswers(HttpStatus.OK, aMergeState(aThread(false, "User", "octocat"), true));

            // Act and Assert: no warning is open among the threads that were read.
            assertThat(client.readMergeState(FULL_NAME, NUMBER, NODE_ID).codeQualityWarningOpen()).isFalse();
        }

        @Test
        @DisplayName("A 200 answer with GraphQL errors answers unreachable")
        void answerWithErrors_throwsUnreachable() {
            // Arrange: GitHub refuses the query with status 200.
            gitHubAnswers(HttpStatus.OK, "{\"data\":{\"node\":null},\"errors\":[{\"message\":\"Not accessible\"}]}");

            // Act and Assert: the read fails as unreachable.
            assertRefused(NODE_ID, ExceptionDomainGithubError.UPS_GITHUB_UNREACHABLE);
        }

        @Test
        @DisplayName("A token GitHub refuses answers refused credentials")
        void unauthorized_throwsCredentialsRefused() {
            // Arrange: GitHub refuses the token.
            gitHubAnswers(HttpStatus.UNAUTHORIZED, "{}");

            // Act and Assert: the read fails as refused credentials.
            assertRefused(NODE_ID, ExceptionDomainGithubError.UPS_GITHUB_CREDENTIALS_REFUSED);
        }

        @ParameterizedTest(name = "token \"{0}\", node ID \"{1}\"")
        @CsvSource(nullValues = "null", value = {"'', PR_42, INT_GITHUB_NOT_CONFIGURED",
                "ghp_1, null, UPS_GITHUB_UNREACHABLE", "ghp_1, '', UPS_GITHUB_UNREACHABLE",
                "ghp_1, ' ', UPS_GITHUB_UNREACHABLE"})
        @DisplayName("Without a token or a node ID nothing is sent")
        void noTokenOrNodeId_isRefusedWithoutRequest(String token, String nodeId, ExceptionDomainGithubError error) {
            // Arrange: the environment holds this token; the server fails any request.
            properties.setToken(token);

            // Act and Assert: the refusal names what is missing.
            assertRefused(nodeId, error);
        }
    }
}
