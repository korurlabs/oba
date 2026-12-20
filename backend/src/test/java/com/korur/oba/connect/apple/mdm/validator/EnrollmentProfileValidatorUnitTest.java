package com.korur.oba.connect.apple.mdm.validator;

// 1. Framework-level

// 2. Third-party
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

// 3. Java SDK
import java.net.URI;
import java.util.UUID;

// 4. Internal
import com.korur.oba.connect.apple.entity.AppleConnection;
import com.korur.oba.connect.apple.properties.ApplePlatformSettings;
import com.korur.oba.dojo.exception.internal.business.ConflictException;
import com.korur.oba.dojo.logging.service.LoggingService;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@ExtendWith(MockitoExtension.class)
class EnrollmentProfileValidatorUnitTest {

    private static final URI ORIGIN = URI.create("https://devices.example.test");

    @Mock
    private LoggingService loggingService;

    private static AppleConnection aConnectionWithTheTopic(String apnsTopic) {
        AppleConnection connection = AppleConnection.builder().apnsTopic(apnsTopic).build();
        connection.setId(UUID.randomUUID());
        return connection;
    }

    @Nested
    @DisplayName("Checking the public device origin")
    class EnsureAcmeConfigured {

        @Test
        @DisplayName("A configured origin passes")
        void configuredOrigin_passes() {
            // Arrange: the platform has a public device origin.
            EnrollmentProfileValidator validator =
                    new EnrollmentProfileValidator(new ApplePlatformSettings(null, null, ORIGIN), loggingService);

            // Act and Assert: nothing is thrown.
            assertThatCode(() -> validator.ensureAcmeConfigured(aConnectionWithTheTopic("topic")))
                    .doesNotThrowAnyException();
        }

        @Test
        @DisplayName("A missing origin answers 409 APL_STA_006")
        void missingOrigin_isRefused() {
            // Arrange: the platform has no public device origin.
            EnrollmentProfileValidator validator =
                    new EnrollmentProfileValidator(new ApplePlatformSettings(null, null, null), loggingService);

            // Act and Assert: the state code names the missing origin.
            assertThatThrownBy(() -> validator.ensureAcmeConfigured(aConnectionWithTheTopic("topic")))
                    .isInstanceOf(ConflictException.class)
                    .hasFieldOrPropertyWithValue("errorCode", "APL_STA_006");
        }
    }

    @Nested
    @DisplayName("Checking the connection's push topic")
    class EnsureApnsTopicPresent {

        @Test
        @DisplayName("A connection with a push topic passes")
        void topicPresent_passes() {
            // Arrange: the connection holds the topic of its push certificate.
            EnrollmentProfileValidator validator =
                    new EnrollmentProfileValidator(new ApplePlatformSettings(null, null, ORIGIN), loggingService);

            // Act and Assert: nothing is thrown.
            assertThatCode(() -> validator.ensureApnsTopicPresent(
                    aConnectionWithTheTopic("com.apple.mgmt.External.example-topic"))).doesNotThrowAnyException();
        }

        @ParameterizedTest(name = "topic \"{0}\"")
        @ValueSource(strings = {"", " "})
        @DisplayName("A blank push topic answers 409 APL_STA_007")
        void blankTopic_isRefused(String apnsTopic) {
            // Arrange: the connection has no usable topic.
            EnrollmentProfileValidator validator =
                    new EnrollmentProfileValidator(new ApplePlatformSettings(null, null, ORIGIN), loggingService);

            // Act and Assert: the state code names the missing topic.
            assertThatThrownBy(() -> validator.ensureApnsTopicPresent(aConnectionWithTheTopic(apnsTopic)))
                    .isInstanceOf(ConflictException.class)
                    .hasFieldOrPropertyWithValue("errorCode", "APL_STA_007");
        }

        @Test
        @DisplayName("A connection without a push certificate answers 409 APL_STA_007")
        void noTopic_isRefused() {
            // Arrange: the connection has no push certificate yet.
            EnrollmentProfileValidator validator =
                    new EnrollmentProfileValidator(new ApplePlatformSettings(null, null, ORIGIN), loggingService);

            // Act and Assert: the state code names the missing topic.
            assertThatThrownBy(() -> validator.ensureApnsTopicPresent(aConnectionWithTheTopic(null)))
                    .isInstanceOf(ConflictException.class)
                    .hasFieldOrPropertyWithValue("errorCode", "APL_STA_007");
        }
    }
}
