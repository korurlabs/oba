package com.korur.oba.connect.google.validator;

// 1. Framework-level
import org.springframework.http.HttpStatus;

// 2. Third-party
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.Mock;
import org.mockito.invocation.Invocation;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.catchThrowableOfType;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mockingDetails;
import static org.mockito.Mockito.verify;

// 3. Java SDK
import java.util.ArrayList;
import java.util.List;

// 4. Internal
import com.korur.oba.connect.google.dto.api.GoogleApiTokenResponse;
import com.korur.oba.connect.google.properties.GoogleConnectionProperties;
import com.korur.oba.connect.oidc.service.OidcAssertionService;
import com.korur.oba.dojo.exception.internal.infrastructure.BadGatewayException;
import com.korur.oba.dojo.exception.internal.infrastructure.ServiceUnavailableException;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.service.LoggingService;

import static com.korur.oba.connect.google.constant.validator.GoogleConnectionValidatorLogConstant.NOT_CONFIGURED;
import static com.korur.oba.connect.google.constant.validator.GoogleConnectionValidatorLogConstant.REPORT_NOT_CONFIGURED;
import static com.korur.oba.connect.google.constant.validator.GoogleConnectionValidatorLogConstant.TOKEN_UNUSABLE;

/**
 * Purpose:
 * Which settings of the Google connection count as missing, and that an operator reads their names while no
 * value reaches a log line or the client. Also which Analytics property ids the report accepts, and which tokens
 * of Google are refused before they are used. The log line is the outcome an operator gets, so it is asserted.
 *
 * @docType STANDARD
 * @author oba-agent-1
 * @since 2026-12-30
 * @updated 2026-12-31
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("The checks of the Google connection")
class GoogleConnectionValidatorUnitTest {

    private static final String AUDIENCE_KEY = "OBA_GOOGLE_PROVIDER_AUDIENCE";
    private static final String ACCOUNT_KEY = "OBA_GOOGLE_SERVICE_ACCOUNT";
    private static final String ISSUER_KEY = "OBA_OIDC_ISSUER_URL";
    private static final String AUDIENCE = "//iam.googleapis.com/projects/123456789012"
            + "/locations/global/workloadIdentityPools/example-pool/providers/example-provider";
    private static final String ACCOUNT = "example-reader@example-project.iam.gserviceaccount.com";
    private static final String PROPERTY_ID_KEY = "OBA_GOOGLE_ANALYTICS_PROPERTY_ID";
    private static final String PROPERTY_ID = "987654321";
    private static final String STEP = "token exchange";
    private static final String INVALID_SETTINGS =
            "com.korur.oba.connect.google.validator.GoogleConnectionValidatorUnitTest#invalidSettings";

    @Mock
    private OidcAssertionService oidcAssertionService;
    @Mock
    private LoggingService loggingService;

    @Nested
    @DisplayName("Refusing a use of a connection that is not set up")
    class EnsureConfigured {

        @ParameterizedTest
        @ValueSource(strings = {ACCOUNT, "example-reader@example-project.example.com.iam.gserviceaccount.com",
                "example-reader@a.b.c.d.e.f.g.h.i.j.iam.gserviceaccount.com"})
        @DisplayName("Complete settings pass quietly, also when the project holds up to ten dotted parts")
        void completeSettings_pass(String serviceAccount) {
            // Arrange: both settings are valid and the server has an issuer.
            GoogleConnectionValidator validator = aValidator(AUDIENCE, serviceAccount, true);

            // Act and Assert: the use is allowed.
            assertThatCode(validator::ensureConfigured).doesNotThrowAnyException();
            // Nothing is logged that an operator would have to read.
            assertThat(findLevelsAboveDebug()).isEmpty();
        }

        @ParameterizedTest
        @NullAndEmptySource
        @ValueSource(strings = " ")
        @DisplayName("Without a provider audience the use is refused and only that key is named")
        void audienceNotSet_isNamedAlone(String notSet) {
            // Arrange: only the audience is not set.
            GoogleConnectionValidator validator = aValidator(notSet, ACCOUNT, true);

            // Act: the connection is about to be used.
            ServiceUnavailableException refusal = catchThrowableOfType(ServiceUnavailableException.class,
                    validator::ensureConfigured);

            // Assert: the use is refused and the log names the audience.
            assertRefusedWithoutDetails(refusal);
            verify(loggingService).error(any(), eq(LogLayer.VALIDATOR), eq(NOT_CONFIGURED), eq(List.of(AUDIENCE_KEY)));
            assertThat(findLevelsAboveDebug()).containsExactly("error");
        }

        @ParameterizedTest
        @NullAndEmptySource
        @ValueSource(strings = " ")
        @DisplayName("Without a service account the use is refused and only that key is named")
        void accountNotSet_isNamedAlone(String notSet) {
            // Arrange: only the service account is not set.
            GoogleConnectionValidator validator = aValidator(AUDIENCE, notSet, true);

            // Act: the connection is about to be used.
            ServiceUnavailableException refusal = catchThrowableOfType(ServiceUnavailableException.class,
                    validator::ensureConfigured);

            // Assert: the use is refused and the log names the service account.
            assertRefusedWithoutDetails(refusal);
            verify(loggingService).error(any(), eq(LogLayer.VALIDATOR), eq(NOT_CONFIGURED), eq(List.of(ACCOUNT_KEY)));
            assertThat(findLevelsAboveDebug()).containsExactly("error");
        }

        @ParameterizedTest
        @NullAndEmptySource
        @ValueSource(strings = " ")
        @DisplayName("A connection that is off is refused too, and both keys are named")
        void bothNotSet_namesBoth(String notSet) {
            // Arrange: neither setting is set.
            GoogleConnectionValidator validator = aValidator(notSet, notSet, true);

            // Act: the connection is about to be used.
            ServiceUnavailableException refusal = catchThrowableOfType(ServiceUnavailableException.class,
                    validator::ensureConfigured);

            // Assert: the use is refused and the log names both settings.
            assertRefusedWithoutDetails(refusal);
            verify(loggingService).error(any(), eq(LogLayer.VALIDATOR), eq(NOT_CONFIGURED),
                    eq(List.of(AUDIENCE_KEY, ACCOUNT_KEY)));
            assertThat(findLevelsAboveDebug()).containsExactly("error");
        }

        @Test
        @DisplayName("Without the server's own issuer the use is refused and the issuer key is named")
        void issuerMissing_isNamed() {
            // Arrange: both settings are valid, but the server has no issuer.
            GoogleConnectionValidator validator = aValidator(AUDIENCE, ACCOUNT, false);

            // Act: the connection is about to be used.
            ServiceUnavailableException refusal = catchThrowableOfType(ServiceUnavailableException.class,
                    validator::ensureConfigured);

            // Assert: the use is refused and the log names the issuer, neither value.
            assertRefusedWithoutDetails(refusal);
            verify(loggingService).error(any(), eq(LogLayer.VALIDATOR), eq(NOT_CONFIGURED), eq(List.of(ISSUER_KEY)));
            assertThat(findLevelsAboveDebug()).containsExactly("error");
            assertThat(findLoggedText()).doesNotContain(AUDIENCE, ACCOUNT);
        }

        @ParameterizedTest(name = "{0}")
        @MethodSource(INVALID_SETTINGS)
        @DisplayName("A setting of another shape counts as missing, and no value is logged")
        void invalidShape_countsAsMissing(String situation, String audience, String account, String invalidKey) {
            // Arrange: one setting has another shape, the other one is valid.
            GoogleConnectionValidator validator = aValidator(audience, account, true);

            // Act: the connection is about to be used.
            ServiceUnavailableException refusal = catchThrowableOfType(ServiceUnavailableException.class,
                    validator::ensureConfigured);

            // Assert: the use is refused and the log names the invalid setting, neither value.
            assertRefusedWithoutDetails(refusal);
            verify(loggingService).error(any(), eq(LogLayer.VALIDATOR), eq(NOT_CONFIGURED), eq(List.of(invalidKey)));
            assertThat(findLevelsAboveDebug()).containsExactly("error");
            assertThat(findLoggedText()).doesNotContain(audience, account);
        }

        @ParameterizedTest
        @NullAndEmptySource
        @ValueSource(strings = {" ", "G-987654321"})
        @DisplayName("A blank or malformed property id does not stop the sign-in")
        void blankOrMalformedPropertyId_passes(String propertyId) {
            // Arrange: the sign-in is completely set up.
            GoogleConnectionValidator validator = aValidatorWithPropertyId(AUDIENCE, ACCOUNT, propertyId);

            // Act and Assert: the use is allowed and nothing is reported.
            assertThatCode(validator::ensureConfigured).doesNotThrowAnyException();
            assertThat(findLevelsAboveDebug()).isEmpty();
        }
    }

    @Nested
    @DisplayName("Refusing a report without a usable property id")
    class EnsureReportConfigured {

        @ParameterizedTest
        @ValueSource(strings = {"1", PROPERTY_ID, "12345678901234567890"})
        @DisplayName("A number of 1 to 20 digits passes quietly, whatever the sign-in settings are")
        void digitsOnly_passes(String propertyId) {
            // Arrange: only the property id is set.
            GoogleConnectionValidator validator = aValidatorWithPropertyId("", "", propertyId);

            // Act and Assert: the report is allowed and nothing is reported.
            assertThatCode(validator::ensureReportConfigured).doesNotThrowAnyException();
            assertThat(findLevelsAboveDebug()).isEmpty();
        }

        @ParameterizedTest
        @NullAndEmptySource
        @ValueSource(strings = {" ", "example-property", "G-987654321", "properties/987654321", "987654321/1",
                "987654321\n", "\u0669\u0668\u0667", "\uFF19\uFF18\uFF17", "123456789012345678901"})
        @DisplayName("A blank property id, or one of another shape, is refused and only its key is logged")
        void blankOrMalformed_isRefused(String propertyId) {
            // Arrange: the sign-in is completely set up, but the property id cannot be used.
            GoogleConnectionValidator validator = aValidatorWithPropertyId(AUDIENCE, ACCOUNT, propertyId);

            // Act: a report is about to be asked for.
            ServiceUnavailableException refusal = catchThrowableOfType(ServiceUnavailableException.class,
                    validator::ensureReportConfigured);

            // Assert: the client learns neither a key nor a value.
            assertRefusedWithoutDetails(refusal);
            assertThat(refusal.getErrorMessage()).doesNotContain(PROPERTY_ID_KEY);
            // One error names the property id key and no setting's value.
            verify(loggingService).error(any(), eq(LogLayer.VALIDATOR), eq(REPORT_NOT_CONFIGURED),
                    eq(PROPERTY_ID_KEY));
            assertThat(findLevelsAboveDebug()).containsExactly("error");
            assertThat(findLoggedText()).doesNotContain(AUDIENCE, ACCOUNT);
        }

        @ParameterizedTest
        @ValueSource(strings = {"example-property", "G-987654321", "properties/987654321", "987654321/1",
                "987654321\n", "\u0669\u0668\u0667", "123456789012345678901"})
        @DisplayName("A refused property id never reaches the log")
        void malformed_valueIsNotLogged(String propertyId) {
            // Arrange: the property id has another shape.
            GoogleConnectionValidator validator = aValidatorWithPropertyId(AUDIENCE, ACCOUNT, propertyId);

            // Act: a report is about to be asked for.
            catchThrowableOfType(ServiceUnavailableException.class, validator::ensureReportConfigured);

            // Assert: no log line holds the value.
            assertThat(findLoggedText()).doesNotContain(propertyId);
        }
    }

    @Nested
    @DisplayName("Telling the operator at startup what is missing")
    class LogIncompleteConfiguration {

        @ParameterizedTest
        @NullAndEmptySource
        @ValueSource(strings = " ")
        @DisplayName("A connection that is off is not reported on a server with an issuer")
        void bothNotSetWithIssuer_staysQuiet(String notSet) {
            // Arrange: neither setting is set; the issuer serves other connections.
            GoogleConnectionValidator validator = aValidator(notSet, notSet, true);

            // Act: the server has started.
            validator.logIncompleteConfiguration();

            // Assert: the operator reads nothing about it.
            assertThat(findLevelsAboveDebug()).isEmpty();
        }

        @ParameterizedTest
        @NullAndEmptySource
        @ValueSource(strings = " ")
        @DisplayName("A connection that is off is not reported on a server without an issuer either")
        void bothNotSetWithoutIssuer_staysQuiet(String notSet) {
            // Arrange: neither setting is set and the server has no issuer.
            GoogleConnectionValidator validator = aValidator(notSet, notSet, false);

            // Act: the server has started.
            validator.logIncompleteConfiguration();

            // Assert: the operator reads nothing about it.
            assertThat(findLevelsAboveDebug()).isEmpty();
        }

        @Test
        @DisplayName("Complete settings are not reported")
        void completeSettings_stayQuiet() {
            // Arrange: both settings are valid and the server has an issuer.
            GoogleConnectionValidator validator = aValidator(AUDIENCE, ACCOUNT, true);

            // Act: the server has started.
            validator.logIncompleteConfiguration();

            // Assert: the operator reads nothing about it.
            assertThat(findLevelsAboveDebug()).isEmpty();
        }

        @Test
        @DisplayName("With only the service account set, one error names the audience and not the account's value")
        void onlyAccountSet_namesTheAudience() {
            // Arrange: the operator set only the service account.
            GoogleConnectionValidator validator = aValidator("", ACCOUNT, true);

            // Act: the server has started.
            validator.logIncompleteConfiguration();

            // Assert: one error names the missing key, and the value that is set stays out of the log.
            verify(loggingService).error(any(), eq(LogLayer.VALIDATOR), eq(NOT_CONFIGURED), eq(List.of(AUDIENCE_KEY)));
            assertThat(findLevelsAboveDebug()).containsExactly("error");
            assertThat(findLoggedText()).doesNotContain(ACCOUNT);
        }

        @Test
        @DisplayName("With only the audience set, one error names the service account and not the audience's value")
        void onlyAudienceSet_namesTheAccount() {
            // Arrange: the operator set only the audience.
            GoogleConnectionValidator validator = aValidator(AUDIENCE, "", true);

            // Act: the server has started.
            validator.logIncompleteConfiguration();

            // Assert: one error names the missing key, and the value that is set stays out of the log.
            verify(loggingService).error(any(), eq(LogLayer.VALIDATOR), eq(NOT_CONFIGURED), eq(List.of(ACCOUNT_KEY)));
            assertThat(findLevelsAboveDebug()).containsExactly("error");
            assertThat(findLoggedText()).doesNotContain(AUDIENCE);
        }

        @Test
        @DisplayName("Complete settings on a server without an issuer are one error that names the issuer key")
        void issuerMissing_isNamedWithoutValues() {
            // Arrange: both settings are valid, but the server has no issuer.
            GoogleConnectionValidator validator = aValidator(AUDIENCE, ACCOUNT, false);

            // Act: the server has started.
            validator.logIncompleteConfiguration();

            // Assert: one error names the issuer key and neither value.
            verify(loggingService).error(any(), eq(LogLayer.VALIDATOR), eq(NOT_CONFIGURED), eq(List.of(ISSUER_KEY)));
            assertThat(findLevelsAboveDebug()).containsExactly("error");
            assertThat(findLoggedText()).doesNotContain(AUDIENCE, ACCOUNT);
        }

        @ParameterizedTest(name = "{0}")
        @MethodSource(INVALID_SETTINGS)
        @DisplayName("A setting of another shape is one error that names its key, never a value, and never throws")
        void invalidShape_isNamedWithoutValues(String situation, String audience, String account, String invalidKey) {
            // Arrange: one setting has another shape, the other one is valid.
            GoogleConnectionValidator validator = aValidator(audience, account, true);

            // Act: the server has started.
            validator.logIncompleteConfiguration();

            // Assert: one error names the invalid setting and neither value.
            verify(loggingService).error(any(), eq(LogLayer.VALIDATOR), eq(NOT_CONFIGURED), eq(List.of(invalidKey)));
            assertThat(findLevelsAboveDebug()).containsExactly("error");
            assertThat(findLoggedText()).doesNotContain(audience, account);
        }

        @ParameterizedTest
        @NullAndEmptySource
        @ValueSource(strings = {" ", PROPERTY_ID})
        @DisplayName("Beside a complete sign-in, a blank or valid property id is not reported")
        void blankOrValidPropertyId_staysQuiet(String propertyId) {
            // Arrange: the sign-in is complete.
            GoogleConnectionValidator validator = aValidatorWithPropertyId(AUDIENCE, ACCOUNT, propertyId);

            // Act: the server has started.
            validator.logIncompleteConfiguration();

            // Assert: the operator reads nothing about it.
            assertThat(findLevelsAboveDebug()).isEmpty();
        }

        @Test
        @DisplayName("Beside a complete sign-in, a malformed property id is one error that names only its key")
        void malformedPropertyId_isNamedWithoutValue() {
            // Arrange: the operator set the measurement id instead of the property id.
            GoogleConnectionValidator validator = aValidatorWithPropertyId(AUDIENCE, ACCOUNT, "G-987654321");

            // Act: the server has started.
            validator.logIncompleteConfiguration();

            // Assert: one error names the property id key, and no value is logged.
            verify(loggingService).error(any(), eq(LogLayer.VALIDATOR), eq(REPORT_NOT_CONFIGURED),
                    eq(PROPERTY_ID_KEY));
            assertThat(findLevelsAboveDebug()).containsExactly("error");
            assertThat(findLoggedText()).doesNotContain(PROPERTY_ID, AUDIENCE, ACCOUNT);
        }

        @Test
        @DisplayName("With only the property id set, one error names the audience and the service account")
        void onlyPropertyIdSet_namesTheSignInKeys() {
            // Arrange: the operator set only the property id.
            GoogleConnectionValidator validator = aValidatorWithPropertyId("", "", PROPERTY_ID);

            // Act: the server has started.
            validator.logIncompleteConfiguration();

            // Assert: a property id alone is a started setup, so the missing sign-in keys are named.
            verify(loggingService).error(any(), eq(LogLayer.VALIDATOR), eq(NOT_CONFIGURED),
                    eq(List.of(AUDIENCE_KEY, ACCOUNT_KEY)));
            assertThat(findLevelsAboveDebug()).containsExactly("error");
            assertThat(findLoggedText()).doesNotContain(PROPERTY_ID);
        }

        @Test
        @DisplayName("With only a malformed property id set, both mistakes are reported")
        void onlyMalformedPropertyIdSet_reportsBoth() {
            // Arrange: the operator set only a property id of another shape.
            GoogleConnectionValidator validator = aValidatorWithPropertyId("", "", "G-987654321");

            // Act: the server has started.
            validator.logIncompleteConfiguration();

            // Assert: one error names the property id key and one the sign-in keys.
            verify(loggingService).error(any(), eq(LogLayer.VALIDATOR), eq(REPORT_NOT_CONFIGURED),
                    eq(PROPERTY_ID_KEY));
            verify(loggingService).error(any(), eq(LogLayer.VALIDATOR), eq(NOT_CONFIGURED),
                    eq(List.of(AUDIENCE_KEY, ACCOUNT_KEY)));
            assertThat(findLevelsAboveDebug()).containsExactly("error", "error");
            assertThat(findLoggedText()).doesNotContain(PROPERTY_ID);
        }
    }

    @Nested
    @DisplayName("Refusing an answer of Google without a usable token")
    class EnsureUsableToken {

        @ParameterizedTest
        @ValueSource(strings = {"token-value", "!token.value_with/signs+and=~"})
        @DisplayName("A token of visible ASCII characters passes quietly and is not logged")
        void usableToken_passes(String token) {
            // Arrange: Google answered with a token that fits in a header.
            GoogleConnectionValidator validator = aValidator(AUDIENCE, ACCOUNT, true);
            GoogleApiTokenResponse answer = new GoogleApiTokenResponse(token);

            // Act and Assert: the token may be used.
            assertThatCode(() -> validator.ensureUsableToken(answer, STEP)).doesNotThrowAnyException();
            // Nothing is logged that an operator would have to read, and the token at no level.
            assertThat(findLevelsAboveDebug()).isEmpty();
            assertThat(findLoggedText()).doesNotContain(token);
        }

        @Test
        @DisplayName("An answer that is JSON null is refused and the call is named")
        void nullAnswer_isRefused() {
            // Arrange: the body of Google's answer was JSON null.
            GoogleConnectionValidator validator = aValidator(AUDIENCE, ACCOUNT, true);

            // Act: the answer is checked.
            BadGatewayException refusal = catchThrowableOfType(BadGatewayException.class,
                    () -> validator.ensureUsableToken(null, STEP));

            // Assert: the answer is refused and one error names the call.
            assertAnswerRefusedWithoutDetails(refusal);
        }

        @ParameterizedTest
        @NullAndEmptySource
        @ValueSource(strings = {" ", "example value", " example-value", "example-value ", "example-value\n",
                "example\r\nvalue", "example\tvalue", "example\u0000value", "example\u007Fvalue", "example-v\u00E4lue"})
        @DisplayName("A missing or blank token, or one with a character no header may hold, is refused and not logged")
        void unusableToken_isRefused(String token) {
            // Arrange: Google's answer holds no token that can be sent on.
            GoogleConnectionValidator validator = aValidator(AUDIENCE, ACCOUNT, true);
            GoogleApiTokenResponse answer = new GoogleApiTokenResponse(token);

            // Act: the answer is checked.
            BadGatewayException refusal = catchThrowableOfType(BadGatewayException.class,
                    () -> validator.ensureUsableToken(answer, STEP));

            // Assert: the answer is refused, one error names the call, and no part of the token is logged.
            assertAnswerRefusedWithoutDetails(refusal);
            assertThat(findLoggedText()).doesNotContain("example");
        }
    }

    /** One setting of each row has another shape: the situation, the audience, the account and the invalid key. */
    static List<Arguments> invalidSettings() {
        String longProject = "a.".repeat(9_999) + "a";
        return List.of(
                Arguments.of("audience: another host",
                        AUDIENCE.replace("iam.googleapis.com", "iam.example.com"), ACCOUNT, AUDIENCE_KEY),
                Arguments.of("audience: a principal", "principal:" + AUDIENCE, ACCOUNT, AUDIENCE_KEY),
                Arguments.of("audience: a project name instead of its number",
                        AUDIENCE.replace("123456789012", "example-project"), ACCOUNT, AUDIENCE_KEY),
                Arguments.of("audience: text before", "x" + AUDIENCE, ACCOUNT, AUDIENCE_KEY),
                Arguments.of("audience: text after", AUDIENCE + "/x", ACCOUNT, AUDIENCE_KEY),
                Arguments.of("audience: a line break after", AUDIENCE + "\n", ACCOUNT, AUDIENCE_KEY),
                Arguments.of("audience: a line break inside",
                        AUDIENCE.replace("example-pool", "example\npool"), ACCOUNT, AUDIENCE_KEY),
                Arguments.of("account: another domain", AUDIENCE, "example-reader@example.com", ACCOUNT_KEY),
                Arguments.of("account: a slash", AUDIENCE, ACCOUNT.replace("reader", "reader/x"), ACCOUNT_KEY),
                Arguments.of("account: a question mark", AUDIENCE, ACCOUNT.replace("reader", "reader?x"), ACCOUNT_KEY),
                Arguments.of("account: two dots in a row", AUDIENCE, ACCOUNT.replace("project", "..project"),
                        ACCOUNT_KEY),
                Arguments.of("account: a line break after", AUDIENCE, ACCOUNT + "\n", ACCOUNT_KEY),
                Arguments.of("account: a line break inside", AUDIENCE, ACCOUNT.replace("reader", "reader\nx"),
                        ACCOUNT_KEY),
                Arguments.of("account: a project of eleven dotted parts", AUDIENCE,
                        ACCOUNT.replace("example-project", "a.b.c.d.e.f.g.h.i.j.k"), ACCOUNT_KEY),
                Arguments.of("account: a project of 10,000 dotted parts", AUDIENCE,
                        ACCOUNT.replace("example-project", longProject), ACCOUNT_KEY),
                Arguments.of("account: text before", AUDIENCE, "x " + ACCOUNT, ACCOUNT_KEY),
                Arguments.of("account: text after", AUDIENCE, ACCOUNT + ".example.com", ACCOUNT_KEY));
    }

    /** The checks on a server with these settings; the issuer is not asked for when the connection is off. */
    private GoogleConnectionValidator aValidator(String audience, String account, boolean issuerConfigured) {
        lenient().when(oidcAssertionService.isConfigured()).thenReturn(issuerConfigured);
        return new GoogleConnectionValidator(new GoogleConnectionProperties(audience, account, ""),
                oidcAssertionService, loggingService);
    }

    /** The checks on a server with an issuer, these sign-in settings and this property id. */
    private GoogleConnectionValidator aValidatorWithPropertyId(String audience, String account, String propertyId) {
        lenient().when(oidcAssertionService.isConfigured()).thenReturn(true);
        return new GoogleConnectionValidator(new GoogleConnectionProperties(audience, account, propertyId),
                oidcAssertionService, loggingService);
    }

    /** The client learns that the connection is not configured, and neither a key name nor a value. */
    private void assertRefusedWithoutDetails(ServiceUnavailableException refusal) {
        assertThat(refusal.getStatusCode()).isEqualTo(HttpStatus.SERVICE_UNAVAILABLE);
        assertThat(refusal.getErrorCode()).isEqualTo("GGL_UPS_001");
        assertThat(refusal.getErrorValues()).isNull();
        assertThat(refusal.getErrorMessage()).isEqualTo("The Google connection is not configured on this server.")
                .doesNotContain(AUDIENCE_KEY, ACCOUNT_KEY, ISSUER_KEY);
    }

    /** The client learns that the answer could not be used, and one error tells the operator at which call. */
    private void assertAnswerRefusedWithoutDetails(BadGatewayException refusal) {
        assertThat(refusal.getStatusCode()).isEqualTo(HttpStatus.BAD_GATEWAY);
        assertThat(refusal.getErrorCode()).isEqualTo("GGL_UPS_005");
        assertThat(refusal.getErrorValues()).isNull();
        assertThat(refusal.getCause()).isNull();
        assertThat(refusal.getErrorMessage()).isEqualTo("Google sent an answer that could not be used.");
        verify(loggingService).error(any(), eq(LogLayer.VALIDATOR), eq(TOKEN_UNUSABLE), eq(STEP));
        assertThat(findLevelsAboveDebug()).containsExactly("error");
    }

    /** The level of every log line an operator reads in production, in order. */
    private List<String> findLevelsAboveDebug() {
        List<String> levels = new ArrayList<>();
        // Look at every line that was logged.
        for (Invocation invocation : mockingDetails(loggingService).getInvocations()) {
            String level = invocation.getMethod().getName();
            // observe writes at DEBUG and debug at TRACE, so both stay out of a production log.
            if (!level.equals("observe") && !level.equals("debug")) {
                levels.add(level);
            }
        }
        return levels;
    }

    /** Everything handed to the log, at any level, as one text. */
    private String findLoggedText() {
        StringBuilder loggedText = new StringBuilder();
        // Look at every line that was logged.
        for (Invocation invocation : mockingDetails(loggingService).getInvocations()) {
            // Add each of its arguments, the message included.
            for (Object argument : invocation.getArguments()) {
                loggedText.append(argument).append('\n');
            }
        }
        return loggedText.toString();
    }
}
