package com.korur.oba.connect.google.config;

// 1. Framework-level
import org.springframework.boot.SpringApplication;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

// 2. Third-party
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.Mock;
import org.mockito.invocation.InvocationOnMock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

// 3. Java SDK
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

// 4. Internal
import com.korur.oba.connect.google.properties.GoogleConnectionProperties;
import com.korur.oba.connect.google.validator.GoogleConnectionValidator;
import com.korur.oba.connect.oidc.service.OidcAssertionService;
import com.korur.oba.dojo.logging.constant.LoggingConstant;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.mdc.LoggingMdc;
import com.korur.oba.dojo.logging.service.LoggingService;

import static com.korur.oba.connect.google.constant.validator.GoogleConnectionValidatorLogConstant.NOT_CONFIGURED;

/**
 * Purpose:
 * That a server starts whatever the settings of the Google connection are, and that an operator reads at startup
 * what is missing. The log line is the outcome an operator gets, so it is asserted.
 *
 * @docType STANDARD
 * @author oba-agent-1
 * @since 2026-12-30
 * @updated 2026-12-30
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("The startup check of the Google connection")
class GoogleConfigUnitTest {

    private static final String AUDIENCE_KEY = "OBA_GOOGLE_PROVIDER_AUDIENCE";
    private static final String ACCOUNT = "example-reader@example-project.iam.gserviceaccount.com";

    @Mock
    private OidcAssertionService oidcAssertionService;
    @Mock
    private LoggingService loggingService;
    @Mock
    private GoogleConnectionValidator mockedValidator;

    // A failing test must not leave its context on the thread for the next one.
    @AfterEach
    void clearLoggingContext() {
        LoggingMdc.clearManagedContext();
    }

    @Nested
    @DisplayName("Checking the settings once the server is ready")
    class LogIncompleteConfigurationOnApplicationReady {

        @ParameterizedTest
        @NullAndEmptySource
        @ValueSource(strings = " ")
        @DisplayName("A server without the connection starts")
        void bothNotSet_doesNotThrow(String notSet) {
            // Arrange: neither setting is set.
            GoogleConfig config = aConfig(notSet, notSet);

            // Act and Assert: the check lets the server start.
            assertThatCode(config::logIncompleteConfigurationOnApplicationReady).doesNotThrowAnyException();
        }

        @Test
        @DisplayName("A server with half of the settings starts, and the log names the missing key")
        void halfSet_doesNotThrowAndNamesMissingKey() {
            // Arrange: the service account is set, the audience is not, and the server has an issuer.
            when(oidcAssertionService.isConfigured()).thenReturn(true);
            GoogleConfig config = aConfig("", ACCOUNT);

            // Act and Assert: the check lets the server start.
            assertThatCode(config::logIncompleteConfigurationOnApplicationReady).doesNotThrowAnyException();
            // The operator reads which setting is missing.
            verify(loggingService).error(any(), eq(LogLayer.VALIDATOR), eq(NOT_CONFIGURED), eq(List.of(AUDIENCE_KEY)));
        }

        @Test
        @DisplayName("The check runs once when the server is ready, not while it is being built")
        void applicationReady_runsCheckOnce() {
            // Arrange: a server that holds the configuration and a validator that records its calls.
            ApplicationContextRunner contextRunner = new ApplicationContextRunner()
                    .withBean(GoogleConnectionValidator.class, () -> mockedValidator)
                    .withUserConfiguration(GoogleConfig.class);

            contextRunner.run(context -> {
                // Assert: creating the beans did not run the check.
                assertThat(context).hasSingleBean(GoogleConfig.class);
                verifyNoInteractions(mockedValidator);

                // Act: the server reports that it is ready.
                context.publishEvent(new ApplicationReadyEvent(new SpringApplication(), new String[0], context,
                        Duration.ZERO));

                // Assert: the check ran exactly once.
                verify(mockedValidator, times(1)).logIncompleteConfiguration();
            });
        }

        @Test
        @DisplayName("The check logs under a request id and leaves none behind")
        void requestId_isSetDuringTheCheckAndClearedAfterIt() {
            // Arrange: the request id is noted while the check runs.
            List<String> requestIds = new ArrayList<>();
            doAnswer((InvocationOnMock invocation) -> {
                requestIds.add(LoggingMdc.get(LoggingConstant.KEY_REQUEST_ID));
                return null;
            }).when(mockedValidator).logIncompleteConfiguration();
            GoogleConfig config = new GoogleConfig(mockedValidator);

            // Act: the server is ready.
            config.logIncompleteConfigurationOnApplicationReady();

            // Assert: the check ran once, under a request id.
            assertThat(requestIds).hasSize(1).doesNotContainNull();
            // The next work on this thread starts without that id.
            assertThat(LoggingMdc.get(LoggingConstant.KEY_REQUEST_ID)).isNull();
        }

        @Test
        @DisplayName("A check that fails reaches the caller and leaves no request id behind")
        void checkThrows_propagatesAndClearsRequestId() {
            // Arrange: the check fails.
            IllegalStateException failure = new IllegalStateException("check failed");
            doThrow(failure).when(mockedValidator).logIncompleteConfiguration();
            GoogleConfig config = new GoogleConfig(mockedValidator);

            // Act and Assert: the failure reaches the caller.
            assertThatThrownBy(config::logIncompleteConfigurationOnApplicationReady).isSameAs(failure);
            // The next work on this thread starts without that id.
            assertThat(LoggingMdc.get(LoggingConstant.KEY_REQUEST_ID)).isNull();
        }
    }

    /** The configuration with the real checks behind it, for the given settings. */
    private GoogleConfig aConfig(String providerAudience, String serviceAccount) {
        GoogleConnectionProperties properties = new GoogleConnectionProperties(providerAudience, serviceAccount, "");
        return new GoogleConfig(new GoogleConnectionValidator(properties, oidcAssertionService, loggingService));
    }
}
