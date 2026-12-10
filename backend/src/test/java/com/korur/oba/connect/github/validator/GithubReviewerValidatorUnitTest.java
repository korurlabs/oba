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
import java.util.List;

// 4. Internal
import com.korur.oba.connect.github.dto.api.GithubApiReview;
import com.korur.oba.connect.github.exception.ExceptionDomainGithubError;
import com.korur.oba.connect.github.exception.GithubOutcomeUnknownException;
import com.korur.oba.connect.github.properties.GithubReviewerProperties;
import com.korur.oba.dojo.exception.enums.ExceptionInternalError;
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
}
