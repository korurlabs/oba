package com.korur.oba.connect.github.validator;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Named;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.junit.jupiter.api.Assertions.assertThrows;

// 2. Third-party

// 3. Java SDK
import java.util.Collections;
import java.util.List;

// 4. Internal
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
import com.korur.oba.dojo.logging.service.LoggingService;

@ExtendWith(MockitoExtension.class)
class GithubReviewerValidatorUnitTest {

    private static final String FULL_NAME = "korurlabs/sandbox";
    private static final int NUMBER = 42;
    private static final String HEAD_SHA = "0123456789abcdef0123456789abcdef01234567";

    @Mock
    private LoggingService loggingService;

    private GithubReviewerProperties properties;
    private GithubReviewerValidator validator;

    @BeforeEach
    void setUp() {
        properties = new GithubReviewerProperties();
        properties.setToken("ghp_reviewer0123456789");
        validator = new GithubReviewerValidator(properties, loggingService);
    }

    /** GitHub's answer to a stored review with the given ID. */
    private static GithubApiReview aReviewWithId(long id) {
        return new GithubApiReview(id, null, null, "APPROVED", HEAD_SHA, null, null);
    }

    /** GitHub's success answers that name no review: one without a body and an empty object. */
    static List<Arguments> answersWithoutAReviewId() {
        return List.of(
                Arguments.of(Named.named("no body", null)),
                Arguments.of(Named.named("an empty object", aReviewWithId(0))));
    }

    @Nested
    @DisplayName("Requiring the reviewer account's token")
    class EnsureTokenSet {

        /** A set token lets the review go to GitHub. */
        @Test
        @DisplayName("A set token passes")
        void tokenSet_passes() {
            // Act and Assert: the token from the setup is set, so the check passes.
            assertThatCode(() -> validator.ensureTokenSet(FULL_NAME, NUMBER)).doesNotThrowAnyException();
        }

        /** Without a token nothing may reach GitHub, and the refusal names the missing configuration. */
        @ParameterizedTest(name = "\"{0}\"")
        @NullAndEmptySource
        @ValueSource(strings = {" "})
        @DisplayName("A missing, empty or blank token is refused as GitHub not configured")
        void blankToken_isRefusedAsNotConfigured(String token) {
            // Arrange: the environment left the token missing, empty or blank.
            properties.setToken(token);

            // Act: the token is checked.
            InternalServerErrorException refusal = assertThrows(InternalServerErrorException.class,
                    () -> validator.ensureTokenSet(FULL_NAME, NUMBER));

            // Assert: the refusal names the missing configuration.
            assertThat(refusal.getErrorCode()).isEqualTo(ExceptionDomainGithubError.INT_GITHUB_NOT_CONFIGURED.getCode());
        }
    }

    @Nested
    @DisplayName("Requiring an owner and a name in the repository name")
    class EnsureOwnerAndName {

        /** A name with an owner and a name can become the review's address. */
        @Test
        @DisplayName("A name with an owner and a name passes")
        void ownerAndName_passes() {
            // Act and Assert: "owner/name" passes.
            assertThatCode(() -> validator.ensureOwnerAndName(FULL_NAME)).doesNotThrowAnyException();
        }

        /** A name without both parts cannot become the review's address, a server fault. */
        @ParameterizedTest(name = "\"{0}\"")
        @NullSource
        @ValueSource(strings = {"sandbox", "/sandbox", "korurlabs/", " /sandbox", "korurlabs/ "})
        @DisplayName("A missing name, or one without an owner or a name, is refused as unexpected")
        void nameWithoutOwnerOrName_isRefusedAsUnexpected(String fullName) {
            // Act: the name is checked.
            InternalServerErrorException refusal = assertThrows(InternalServerErrorException.class,
                    () -> validator.ensureOwnerAndName(fullName));

            // Assert: the refusal is an unexpected server fault.
            assertThat(refusal.getErrorCode()).isEqualTo(ExceptionInternalError.UNEXPECTED.getCode());
        }
    }

    @Nested
    @DisplayName("Requiring GitHub's answer to name the stored review")
    class EnsureReviewAnswered {

        /** An answer with the review's ID proves GitHub stored the review. */
        @Test
        @DisplayName("An answer with a review ID passes")
        void answerWithId_passes() {
            // Act and Assert: an answer naming review 80 passes.
            assertThatCode(() -> validator.ensureReviewAnswered(aReviewWithId(80), FULL_NAME, NUMBER, HEAD_SHA))
                    .doesNotThrowAnyException();
        }

        /** An answer without the review's ID leaves open whether GitHub stored one, so it is no success. */
        @ParameterizedTest(name = "{0}")
        @MethodSource("com.korur.oba.connect.github.validator.GithubReviewerValidatorUnitTest#answersWithoutAReviewId")
        @DisplayName("A success answer without a review ID is an unknown outcome")
        void answerWithoutId_isAnUnknownOutcome(GithubApiReview review) {
            // Act and Assert: the answer is refused as an unknown outcome.
            assertThrows(GithubOutcomeUnknownException.class,
                    () -> validator.ensureReviewAnswered(review, FULL_NAME, NUMBER, HEAD_SHA));
        }
    }

    @Nested
    @DisplayName("Requiring the open pull request in the answer to the auto-merge read")
    class EnsureAutoMergeRead {

        // Reads the answer for pull request 42 and expects it to be refused as unreachable.
        private void assertRefused(GithubApiPullRequestAutoMerge answer) {
            BadGatewayException refusal = assertThrows(BadGatewayException.class,
                    () -> validator.ensureAutoMergeRead(answer, FULL_NAME, NUMBER));
            assertThat(refusal.getErrorCode()).isEqualTo(ExceptionDomainGithubError.UPS_GITHUB_UNREACHABLE.getCode());
        }

        // Only on this answer does a missing auto-merge mean that it is off.
        @Test
        @DisplayName("The open pull request asked for passes")
        void openPullRequestAskedFor_passes() {
            // Act and Assert: the open pull request 42 passes.
            assertThatCode(() -> validator.ensureAutoMergeRead(
                    new GithubApiPullRequestAutoMerge(NUMBER, "open", null), FULL_NAME, NUMBER))
                    .doesNotThrowAnyException();
        }

        @Test
        @DisplayName("No answer is refused as unreachable")
        void noAnswer_isRefusedAsUnreachable() {
            // Act and Assert: an answer without a body is refused.
            assertRefused(null);
        }

        @Test
        @DisplayName("An answer without a number is refused as unreachable")
        void answerWithoutNumber_isRefusedAsUnreachable() {
            // Act and Assert: an answer that names no pull request is refused.
            assertRefused(new GithubApiPullRequestAutoMerge(null, "open", null));
        }

        @Test
        @DisplayName("Another pull request's number is refused as unreachable")
        void otherNumber_isRefusedAsUnreachable() {
            // Act and Assert: pull request 43 does not answer for 42.
            assertRefused(new GithubApiPullRequestAutoMerge(NUMBER + 1, "open", null));
        }

        // A merged pull request shows no auto-merge either, and must not pass as turned off in time.
        @Test
        @DisplayName("A closed pull request is refused as unreachable")
        void closedPullRequest_isRefusedAsUnreachable() {
            // Act and Assert: the closed pull request is refused.
            assertRefused(new GithubApiPullRequestAutoMerge(NUMBER, "closed", null));
        }
    }

    @Nested
    @DisplayName("Requiring GitHub to have turned auto-merge off")
    class EnsureAutoMergeDisabled {

        // Checks the answer and expects it to be refused as unreachable.
        private void assertRefused(GithubApiGraphqlAnswer answer) {
            BadGatewayException refusal = assertThrows(BadGatewayException.class,
                    () -> validator.ensureAutoMergeDisabled(answer, FULL_NAME, NUMBER));
            assertThat(refusal.getErrorCode()).isEqualTo(ExceptionDomainGithubError.UPS_GITHUB_UNREACHABLE.getCode());
        }

        @Test
        @DisplayName("An answer without errors passes")
        void answerWithoutErrors_passes() {
            // Act and Assert: an answer without an errors list passes.
            assertThatCode(() -> validator.ensureAutoMergeDisabled(new GithubApiGraphqlAnswer(null), FULL_NAME,
                    NUMBER)).doesNotThrowAnyException();
        }

        @Test
        @DisplayName("No answer is refused as unreachable")
        void noAnswer_isRefusedAsUnreachable() {
            // Act and Assert: an answer without a body proves nothing.
            assertRefused(null);
        }

        @Test
        @DisplayName("An answer with errors is refused as unreachable")
        void answerWithErrors_isRefusedAsUnreachable() {
            // Act and Assert: an answer with an error is refused.
            assertRefused(new GithubApiGraphqlAnswer(
                    List.of(new GithubApiGraphqlError("FORBIDDEN", "Resource not accessible"))));
        }
    }

    @Nested
    @DisplayName("Requiring the node ID of a pull request before its merge state is read")
    class EnsurePullRequestNodeIdSet {

        @ParameterizedTest(name = "node ID \"{0}\"")
        @NullAndEmptySource
        @ValueSource(strings = " ")
        @DisplayName("A missing or blank node ID is refused as unreachable")
        void blankNodeId_isRefusedAsUnreachable(String nodeId) {
            // Act and Assert: the refusal says GitHub gave no usable answer.
            assertThat(assertThrows(BadGatewayException.class,
                    () -> validator.ensurePullRequestNodeIdSet(nodeId, FULL_NAME, NUMBER)).getErrorCode())
                    .isEqualTo(ExceptionDomainGithubError.UPS_GITHUB_UNREACHABLE.getCode());
        }

        @Test
        @DisplayName("A set node ID passes")
        void setNodeId_passes() {
            // Act and Assert: nothing is thrown.
            assertThatCode(() -> validator.ensurePullRequestNodeIdSet("PR_42", FULL_NAME, NUMBER))
                    .doesNotThrowAnyException();
        }
    }

    @Nested
    @DisplayName("Requiring a complete answer to the merge state read")
    class EnsureMergeStateRead {

        static final GithubApiMergeStateAnswer.PageInfo LAST_PAGE = new GithubApiMergeStateAnswer.PageInfo(false);

        // GitHub's answer for this head with this page of review threads.
        private static GithubApiMergeStateAnswer anAnswer(String headSha, GithubApiMergeStateAnswer.PageInfo page,
                                                          List<GithubApiMergeStateAnswer.ReviewThread> threads) {
            return anAnswer(headSha, "CLEAN", false, new GithubApiMergeStateAnswer.ReviewThreads(page, threads));
        }

        // GitHub's answer with this merge state and queue flag, without a review decision and an auto-merge.
        private static GithubApiMergeStateAnswer anAnswer(String headSha, String mergeState, Boolean queued,
                                                          GithubApiMergeStateAnswer.ReviewThreads threads) {
            return new GithubApiMergeStateAnswer(new GithubApiMergeStateAnswer.Data(
                    new GithubApiMergeStateAnswer.PullRequest(headSha, null, mergeState, queued, null, threads)), null);
        }

        // A thread whose comments GitHub left out.
        private static List<GithubApiMergeStateAnswer.ReviewThread> aThreadWithoutComments(Boolean resolved) {
            return List.of(new GithubApiMergeStateAnswer.ReviewThread(resolved, null));
        }

        // Checks the answer and expects it to be refused as unreachable.
        private void assertRefused(GithubApiMergeStateAnswer answer) {
            BadGatewayException refusal = assertThrows(BadGatewayException.class,
                    () -> validator.ensureMergeStateRead(answer, FULL_NAME, NUMBER));
            assertThat(refusal.getErrorCode()).isEqualTo(ExceptionDomainGithubError.UPS_GITHUB_UNREACHABLE.getCode());
        }

        static List<Named<GithubApiMergeStateAnswer>> answersWithoutAPullRequest() {
            return List.of(
                    Named.of("no data", new GithubApiMergeStateAnswer(null, null)),
                    Named.of("no node", new GithubApiMergeStateAnswer(new GithubApiMergeStateAnswer.Data(null), null)),
                    Named.of("no head", anAnswer(null, LAST_PAGE, List.of())));
        }

        static List<Named<GithubApiMergeStateAnswer>> answersWithoutAMergeField() {
            GithubApiMergeStateAnswer.ReviewThreads noThreads =
                    new GithubApiMergeStateAnswer.ReviewThreads(LAST_PAGE, List.of());
            return List.of(
                    Named.of("no merge state", anAnswer(HEAD_SHA, null, false, noThreads)),
                    Named.of("a blank merge state", anAnswer(HEAD_SHA, " ", false, noThreads)),
                    Named.of("no queue flag", anAnswer(HEAD_SHA, "CLEAN", null, noThreads)));
        }

        static List<Named<GithubApiMergeStateAnswer>> answersWithIncompleteThreads() {
            return List.of(
                    Named.of("no threads", anAnswer(HEAD_SHA, "CLEAN", false, null)),
                    Named.of("no thread list", anAnswer(HEAD_SHA, LAST_PAGE, null)),
                    Named.of("no page info", anAnswer(HEAD_SHA, null, List.of())),
                    Named.of("no flag", anAnswer(HEAD_SHA, new GithubApiMergeStateAnswer.PageInfo(null), List.of())),
                    Named.of("a null thread", anAnswer(HEAD_SHA, LAST_PAGE, Collections.singletonList(null))),
                    Named.of("no isResolved", anAnswer(HEAD_SHA, LAST_PAGE, aThreadWithoutComments(null))),
                    Named.of("no comments", anAnswer(HEAD_SHA, LAST_PAGE, aThreadWithoutComments(false))));
        }

        @Test
        @DisplayName("No answer is refused as unreachable")
        void noAnswer_isRefusedAsUnreachable() {
            // Act and Assert: an answer without a body is refused.
            assertRefused(null);
        }

        @Test
        @DisplayName("An answer with errors is refused as unreachable, also with complete data")
        void answerWithErrors_isRefusedAsUnreachable() {
            // Act and Assert: the error decides, whatever was read next to it.
            assertRefused(new GithubApiMergeStateAnswer(anAnswer(HEAD_SHA, LAST_PAGE, List.of()).data(),
                    List.of(new GithubApiGraphqlError("FORBIDDEN", "Resource not accessible"))));
        }

        @ParameterizedTest(name = "{0}")
        @MethodSource("answersWithoutAPullRequest")
        @DisplayName("An answer without the pull request or its head is refused as unreachable")
        void noPullRequestOrHead_isRefusedAsUnreachable(GithubApiMergeStateAnswer answer) {
            // Act and Assert: the answer is refused.
            assertRefused(answer);
        }

        @ParameterizedTest(name = "{0}")
        @MethodSource("answersWithoutAMergeField")
        @DisplayName("An answer without the merge state or the merge queue flag is refused as unreachable")
        void noMergeStateOrQueueFlag_isRefusedAsUnreachable(GithubApiMergeStateAnswer answer) {
            // Act and Assert: the answer is refused.
            assertRefused(answer);
        }

        @ParameterizedTest(name = "{0}")
        @MethodSource("answersWithIncompleteThreads")
        @DisplayName("An answer with incomplete review threads is refused as unreachable")
        void incompleteThreads_isRefusedAsUnreachable(GithubApiMergeStateAnswer answer) {
            // Act and Assert: the answer is refused.
            assertRefused(answer);
        }

        // Who opened a resolved thread does not matter, so its comments may be missing.
        @Test
        @DisplayName("A complete answer passes, also without a review decision and an auto-merge")
        void completeAnswer_passes() {
            // Act and Assert: a head with one resolved thread passes.
            assertThatCode(() -> validator.ensureMergeStateRead(
                    anAnswer(HEAD_SHA, LAST_PAGE, aThreadWithoutComments(true)), FULL_NAME, NUMBER))
                    .doesNotThrowAnyException();
        }
    }
}
