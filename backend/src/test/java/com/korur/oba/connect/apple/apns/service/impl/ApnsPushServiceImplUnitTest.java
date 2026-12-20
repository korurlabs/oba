package com.korur.oba.connect.apple.apns.service.impl;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

// 3. Java SDK
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.connect.apple.apns.client.ApnsClient;
import com.korur.oba.connect.apple.apns.dto.ApnsCredentials;
import com.korur.oba.connect.apple.apns.enums.ApnsPushOutcome;
import com.korur.oba.connect.apple.apns.service.ApnsCertificateAlertService;
import com.korur.oba.connect.apple.apns.validator.ApnsPushValidator;
import com.korur.oba.connect.apple.entity.AppleConnection;
import com.korur.oba.connect.apple.exception.ExceptionDomainAppleError;
import com.korur.oba.connect.apple.fixture.AppleCredentialTestData;
import com.korur.oba.connect.apple.helper.AppleCredentialHelper;
import com.korur.oba.connect.apple.repository.AppleConnectionRepository;
import com.korur.oba.connect.apple.validator.AppleCredentialValidator;
import com.korur.oba.dojo.exception.external.InternalProcessException;
import com.korur.oba.dojo.exception.external.ThirdPartyException;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.dojo.security.service.AESEncryptionService;
import com.korur.oba.shrine.device.dto.DevicePushTarget;
import com.korur.oba.shrine.device.service.DeviceCommandQueryService;
import com.korur.oba.shrine.device.service.DeviceCommandService;

/**
 * Purpose:
 * Pins what Ulak does with each answer to a push: a refused token is forgotten, a refused certificate marks
 * the connection and raises an incident, and every failure reaches the outbox as a retry or a dead event.
 *
 * Bigger picture:
 * The APNs client is mocked; the credential helper and encryption are real, so the stored certificate and
 * key are read as in production.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-20
 * @updated 2026-12-20
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("Pushing an enrollment's Mac")
class ApnsPushServiceImplUnitTest {

    private static final String TOPIC = "com.apple.mgmt.External.test-topic";
    private static final AppleCredentialTestData.Credential PUSH_CERTIFICATE =
            AppleCredentialTestData.rsa(TOPIC, Instant.now().plus(30, ChronoUnit.DAYS));

    private final UUID organizationId = UUID.randomUUID();
    private final UUID enrollmentId = UUID.randomUUID();
    private final UUID connectionId = UUID.randomUUID();
    private final DevicePushTarget pushTarget = new DevicePushTarget(enrollmentId, "token-of-the-mac",
            "magic-of-the-mac");

    @Mock
    private DeviceCommandQueryService deviceCommandQueryService;

    @Mock
    private DeviceCommandService deviceCommandService;

    @Mock
    private AppleConnectionRepository appleConnectionRepository;

    @Mock
    private ApnsClient apnsClient;

    @Mock
    private ApnsCertificateAlertService apnsCertificateAlertService;

    @Mock
    private LoggingService loggingService;

    // Encrypts with a fixed test key, as the connection's key is stored.
    private final AESEncryptionService aesEncryptionService =
            new AESEncryptionService("unit-test-encryption-secret-0123");

    // The service under test.
    private ApnsPushServiceImpl service;

    /**
     * Purpose:
     * Builds the service with the real validators, credential helper and encryption.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     */
    @BeforeEach
    void setUp() {
        AppleCredentialHelper appleCredentialHelper =
                new AppleCredentialHelper(new AppleCredentialValidator(loggingService), loggingService);
        service = new ApnsPushServiceImpl(deviceCommandQueryService, deviceCommandService, appleConnectionRepository,
                new ApnsPushValidator(loggingService), appleCredentialHelper, aesEncryptionService, apnsClient,
                apnsCertificateAlertService, loggingService);
    }

    /**
     * Purpose:
     * Arranges an ACTIVE enrollment, a connection with a push certificate, and APNs answering the outcome.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param outcome what becomes of the push
     */
    private void aPushThatEnds(ApnsPushOutcome outcome) {
        AppleConnection connection = AppleConnection.builder()
                .id(connectionId)
                .organizationId(organizationId)
                .apnsCertificate(PUSH_CERTIFICATE.certificatePem())
                .apnsKeyEncrypted(aesEncryptionService.encrypt(PUSH_CERTIFICATE.pkcs8KeyPem()))
                .apnsTopic(TOPIC)
                .build();
        when(deviceCommandQueryService.findPushTarget(organizationId, enrollmentId))
                .thenReturn(Optional.of(pushTarget));
        when(appleConnectionRepository.findByOrganizationId(organizationId)).thenReturn(Optional.of(connection));
        when(apnsClient.push(any(ApnsCredentials.class), eq("token-of-the-mac"), eq("magic-of-the-mac")))
                .thenReturn(outcome);
    }

    /**
     * Purpose:
     * Pushing the Mac of an enrollment.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     */
    @Nested
    @DisplayName("Pushing an enrollment")
    class PushEnrollment {

        @Test
        @DisplayName("The push uses the connection's certificate, decrypted key and topic")
        void deliveredPush_usesTheConnectionsCredentials() {
            // Arrange
            aPushThatEnds(ApnsPushOutcome.DELIVERED);

            // Act
            service.pushEnrollment(organizationId, enrollmentId);

            // Assert
            ArgumentCaptor<ApnsCredentials> credentials = ArgumentCaptor.forClass(ApnsCredentials.class);
            verify(apnsClient).push(credentials.capture(), eq("token-of-the-mac"), eq("magic-of-the-mac"));
            assertThat(credentials.getValue().connectionId()).isEqualTo(connectionId);
            assertThat(credentials.getValue().topic()).isEqualTo(TOPIC);
            assertThat(credentials.getValue().certificate()).isEqualTo(PUSH_CERTIFICATE.certificate());
            assertThat(credentials.getValue().privateKey().getEncoded())
                    .isEqualTo(PUSH_CERTIFICATE.keyPair().getPrivate().getEncoded());
            verifyNoInteractions(deviceCommandService, apnsCertificateAlertService);
        }

        @Test
        @DisplayName("An enrollment that cannot be pushed is skipped without a call to Apple")
        void noPushTarget_isSkipped() {
            // Arrange
            when(deviceCommandQueryService.findPushTarget(organizationId, enrollmentId)).thenReturn(Optional.empty());

            // Act
            service.pushEnrollment(organizationId, enrollmentId);

            // Assert
            verifyNoInteractions(apnsClient, appleConnectionRepository);
        }

        @Test
        @DisplayName("A connection without a push certificate ends the event at once")
        void connectionWithoutCertificate_endsTheEvent() {
            // Arrange
            when(deviceCommandQueryService.findPushTarget(organizationId, enrollmentId))
                    .thenReturn(Optional.of(pushTarget));
            when(appleConnectionRepository.findByOrganizationId(organizationId)).thenReturn(Optional.of(
                    AppleConnection.builder().id(connectionId).organizationId(organizationId).build()));

            // Act and Assert
            assertThatThrownBy(() -> service.pushEnrollment(organizationId, enrollmentId))
                    .isInstanceOf(InternalProcessException.class)
                    .hasFieldOrPropertyWithValue("code",
                            ExceptionDomainAppleError.STA_APPLE_APNS_CERTIFICATE_MISSING.getCode());
            verifyNoInteractions(apnsClient);
        }

        @Test
        @DisplayName("A refused token is cleared, and the event ends without a retry")
        void rejectedToken_isCleared() {
            // Arrange
            aPushThatEnds(ApnsPushOutcome.TOKEN_REJECTED);

            // Act
            service.pushEnrollment(organizationId, enrollmentId);

            // Assert
            verify(deviceCommandService).clearRejectedPushToken(organizationId, enrollmentId, "token-of-the-mac");
            verifyNoInteractions(apnsCertificateAlertService);
        }

        @Test
        @DisplayName("A refused certificate marks the connection and ends the event without a retry")
        void rejectedCertificate_marksFailingAndAlerts() {
            // Arrange
            aPushThatEnds(ApnsPushOutcome.CERTIFICATE_REJECTED);

            // Act and Assert
            assertThatThrownBy(() -> service.pushEnrollment(organizationId, enrollmentId))
                    .isInstanceOf(InternalProcessException.class)
                    .hasFieldOrPropertyWithValue("code",
                            ExceptionDomainAppleError.UPS_APPLE_APNS_CERTIFICATE_REJECTED.getCode());
            verify(apnsCertificateAlertService).markCertificateRejected(organizationId, connectionId);
        }

        @Test
        @DisplayName("An unavailable service hands the push to the outbox for a later retry")
        void unavailableService_isRetriedByTheOutbox() {
            // Arrange
            aPushThatEnds(ApnsPushOutcome.UNAVAILABLE);

            // Act and Assert
            assertThatThrownBy(() -> service.pushEnrollment(organizationId, enrollmentId))
                    .isInstanceOf(ThirdPartyException.class)
                    .hasFieldOrPropertyWithValue("code", ExceptionDomainAppleError.UPS_APPLE_APNS_UNAVAILABLE.getCode());
        }

        @Test
        @DisplayName("Another refusal ends the event at once")
        void refusedPush_endsTheEvent() {
            // Arrange
            aPushThatEnds(ApnsPushOutcome.REFUSED);

            // Act and Assert
            assertThatThrownBy(() -> service.pushEnrollment(organizationId, enrollmentId))
                    .isInstanceOf(InternalProcessException.class)
                    .hasFieldOrPropertyWithValue("code", ExceptionDomainAppleError.UPS_APPLE_APNS_PUSH_REFUSED.getCode());
            verifyNoInteractions(deviceCommandService, apnsCertificateAlertService);
        }
    }
}
