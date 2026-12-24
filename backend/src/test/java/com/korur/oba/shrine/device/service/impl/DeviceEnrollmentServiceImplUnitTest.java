package com.korur.oba.shrine.device.service.impl;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.AdditionalAnswers;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

// 3. Java SDK
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.dojo.exception.internal.business.ConflictException;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.device.dto.IssuedEnrollment;
import com.korur.oba.shrine.device.entity.Device;
import com.korur.oba.shrine.device.entity.DeviceEnrollment;
import com.korur.oba.shrine.device.entity.DeviceEnrollmentRequest;
import com.korur.oba.shrine.device.enums.DeviceEnrollmentStatus;
import com.korur.oba.shrine.device.helper.DeviceClientIdentifierHelper;
import com.korur.oba.shrine.device.repository.DeviceEnrollmentRepository;
import com.korur.oba.shrine.device.repository.DeviceEnrollmentRequestRepository;
import com.korur.oba.shrine.device.repository.DeviceProfileRepository;
import com.korur.oba.shrine.device.repository.DeviceRepository;
import com.korur.oba.shrine.device.validator.DeviceValidator;

@ExtendWith(MockitoExtension.class)
@DisplayName("Writing the enrollments of Macs")
class DeviceEnrollmentServiceImplUnitTest {

    private static final String SERIAL = "C02TEST0001";

    private final UUID organizationId = UUID.randomUUID();
    private final UUID requestId = UUID.randomUUID();
    private final UUID renewedId = UUID.randomUUID();
    private final Instant notAfter = Instant.parse("2027-12-20T00:00:00Z");

    @Mock
    private DeviceRepository deviceRepository;

    @Mock
    private DeviceEnrollmentRepository deviceEnrollmentRepository;

    @Mock
    private DeviceEnrollmentRequestRepository deviceEnrollmentRequestRepository;

    @Mock
    private LoggingService loggingService;

    private DeviceClientIdentifierHelper clientIdentifierHelper;

    private DeviceEnrollmentServiceImpl service;

    @BeforeEach
    void setUp() {
        DeviceValidator deviceValidator = new DeviceValidator(deviceRepository, deviceEnrollmentRepository,
                deviceEnrollmentRequestRepository, mock(DeviceProfileRepository.class), loggingService);
        clientIdentifierHelper = new DeviceClientIdentifierHelper("platform-secret-for-tests", loggingService);
        service = new DeviceEnrollmentServiceImpl(deviceRepository, deviceEnrollmentRepository,
                deviceEnrollmentRequestRepository, deviceValidator, clientIdentifierHelper, loggingService);
    }

    private IssuedEnrollment anIssue() {
        return new IssuedEnrollment(organizationId, requestId, SERIAL, "UDID-ONE", "fingerprint-hex", notAfter);
    }

    private void givenRequest(Instant usedAt) {
        givenRequest(usedAt, Instant.now().plusSeconds(3600));
    }

    private void givenRequest(Instant usedAt, Instant expiresAt) {
        DeviceEnrollmentRequest request = DeviceEnrollmentRequest.builder().id(requestId)
                .organizationId(organizationId).serialNumber(SERIAL).renewsEnrollmentId(renewedId)
                .usedAt(usedAt).expiresAt(expiresAt).build();
        when(deviceEnrollmentRequestRepository.findByIdAndOrganizationId(requestId, organizationId))
                .thenReturn(Optional.of(request));
    }

    @Nested
    @DisplayName("recordIssuance")
    class RecordIssuance {

        @Test
        @DisplayName("A first enrollment makes the device and a PENDING row and closes the serial's requests")
        void firstEnrollment_makesDeviceAndPendingRow() {
            // Arrange
            givenRequest(null);
            UUID deviceId = UUID.randomUUID();
            Device device = Device.builder().id(deviceId).organizationId(organizationId).serialNumber(SERIAL).build();
            when(deviceRepository.findByOrganizationIdAndSerialNumberForUpdate(organizationId, SERIAL))
                    .thenReturn(Optional.empty());
            when(deviceRepository.saveAndFlush(any(Device.class))).thenReturn(device);
            when(deviceEnrollmentRepository.save(any(DeviceEnrollment.class)))
                    .thenAnswer(AdditionalAnswers.returnsFirstArg());

            // Act
            service.recordIssuance(anIssue());

            // Assert
            ArgumentCaptor<DeviceEnrollment> saved = ArgumentCaptor.forClass(DeviceEnrollment.class);
            verify(deviceEnrollmentRepository).save(saved.capture());
            assertThat(saved.getValue().getStatus()).isEqualTo(DeviceEnrollmentStatus.PENDING);
            assertThat(saved.getValue().getDeviceId()).isEqualTo(deviceId);
            assertThat(saved.getValue().getIdentityCertificateSha256()).isEqualTo("fingerprint-hex");
            assertThat(saved.getValue().getIdentityCertificateNotAfter()).isEqualTo(notAfter);
            assertThat(saved.getValue().getAttestedUdid()).isEqualTo("UDID-ONE");
            assertThat(saved.getValue().getRenewsEnrollmentId()).isEqualTo(renewedId);
            verify(deviceEnrollmentRequestRepository).markUsedBySerial(eq(organizationId), eq(SERIAL),
                    any(Instant.class));
        }

        @Test
        @DisplayName("A known Mac keeps its device row")
        void knownMac_keepsDevice() {
            // Arrange
            givenRequest(null);
            UUID deviceId = UUID.randomUUID();
            Device device = Device.builder().id(deviceId).organizationId(organizationId).serialNumber(SERIAL).build();
            when(deviceRepository.findByOrganizationIdAndSerialNumberForUpdate(organizationId, SERIAL))
                    .thenReturn(Optional.of(device));
            when(deviceEnrollmentRepository.save(any(DeviceEnrollment.class)))
                    .thenAnswer(AdditionalAnswers.returnsFirstArg());

            // Act
            service.recordIssuance(anIssue());

            // Assert
            verify(deviceRepository, never()).saveAndFlush(any(Device.class));
        }

        @Test
        @DisplayName("A used request issues nothing")
        void usedRequest_conflict() {
            // Arrange
            givenRequest(Instant.now());

            // Act & Assert
            assertThatThrownBy(() -> service.recordIssuance(anIssue())).isInstanceOf(ConflictException.class);
            verify(deviceEnrollmentRepository, never()).save(any(DeviceEnrollment.class));
        }

        @Test
        @DisplayName("A request that expired before finalize issues nothing")
        void expiredRequest_conflict() {
            // Arrange
            givenRequest(null, Instant.now().minusSeconds(1));

            // Act & Assert
            assertThatThrownBy(() -> service.recordIssuance(anIssue()))
                    .isInstanceOf(ConflictException.class)
                    .hasFieldOrPropertyWithValue("errorCode", "DEV_STA_002");
            verify(deviceEnrollmentRepository, never()).save(any(DeviceEnrollment.class));
            verify(deviceEnrollmentRequestRepository, never()).markUsedBySerial(any(), any(), any());
        }

        @Test
        @DisplayName("A request of another organization issues nothing")
        void otherOrganization_conflict() {
            // Arrange
            when(deviceEnrollmentRequestRepository.findByIdAndOrganizationId(requestId, organizationId))
                    .thenReturn(Optional.empty());

            // Act & Assert
            assertThatThrownBy(() -> service.recordIssuance(anIssue())).isInstanceOf(ConflictException.class);
            verify(deviceEnrollmentRequestRepository, never()).markUsedBySerial(any(), any(), any());
        }
    }

    @Nested
    @DisplayName("openEnrollmentRequest")
    class OpenEnrollmentRequest {

        private DeviceEnrollmentRequest aLiveRequest(Instant expiresAt, String clientIdentifierSha256) {
            return DeviceEnrollmentRequest.builder().id(UUID.randomUUID()).organizationId(organizationId)
                    .serialNumber(SERIAL).clientIdentifierSha256(clientIdentifierSha256).expiresAt(expiresAt).build();
        }

        @Test
        @DisplayName("A first enroll writes a request valid for a day that stores only the hash of the value")
        void noLiveRequest_writesRequestWithHashOnly() {
            // Arrange: the serial has no live request.
            when(deviceEnrollmentRequestRepository.findLiveEnrollRequests(eq(organizationId), eq(SERIAL),
                    any(Instant.class))).thenReturn(List.of());
            when(deviceEnrollmentRequestRepository.save(any(DeviceEnrollmentRequest.class)))
                    .thenAnswer(AdditionalAnswers.returnsFirstArg());
            Instant before = Instant.now();

            // Act: the Mac enrolls.
            String clientIdentifier = service.openEnrollmentRequest(organizationId, SERIAL);

            // Assert: the row holds the hash of the value, the serial and a one-day expiry, and no renewal.
            ArgumentCaptor<DeviceEnrollmentRequest> saved = ArgumentCaptor.forClass(DeviceEnrollmentRequest.class);
            verify(deviceEnrollmentRequestRepository).save(saved.capture());
            DeviceEnrollmentRequest request = saved.getValue();
            assertThat(request.getClientIdentifierSha256())
                    .isEqualTo(clientIdentifierHelper.hashClientIdentifier(clientIdentifier))
                    .isNotEqualTo(clientIdentifier);
            assertThat(request.getOrganizationId()).isEqualTo(organizationId);
            assertThat(request.getSerialNumber()).isEqualTo(SERIAL);
            assertThat(request.getRenewsEnrollmentId()).isNull();
            assertThat(request.getExpiresAt()).isBetween(before.plus(1, ChronoUnit.DAYS).minusSeconds(1),
                    Instant.now().plus(1, ChronoUnit.DAYS));
            assertThat(request.getExpiresAt().getNano() % 1000).isZero();
        }

        @Test
        @DisplayName("A repeated enroll while a request is live gets the same value and writes nothing")
        void liveRequest_returnsSameValue() {
            // Arrange: a live request whose value was derived from its row.
            Instant expiresAt = Instant.parse("2026-12-21T10:15:30.123456Z");
            String handedOut = clientIdentifierHelper.deriveClientIdentifier(organizationId, SERIAL, expiresAt);
            DeviceEnrollmentRequest live = aLiveRequest(expiresAt, clientIdentifierHelper.hashClientIdentifier(handedOut));
            when(deviceEnrollmentRequestRepository.findLiveEnrollRequests(eq(organizationId), eq(SERIAL),
                    any(Instant.class))).thenReturn(List.of(live));

            // Act: the Mac enrolls again.
            String clientIdentifier = service.openEnrollmentRequest(organizationId, SERIAL);

            // Assert: the same value comes back and no request is written.
            assertThat(clientIdentifier).isEqualTo(handedOut);
            verify(deviceEnrollmentRequestRepository, never()).save(any(DeviceEnrollmentRequest.class));
        }

        @Test
        @DisplayName("A live request whose value can no longer be derived is left alone and a new one is written")
        void underivableLiveRequest_writesNewRequest() {
            // Arrange: a live request whose hash does not come from the current key.
            DeviceEnrollmentRequest live = aLiveRequest(Instant.parse("2026-12-21T10:15:30Z"),
                    clientIdentifierHelper.hashClientIdentifier("a-value-from-an-earlier-key"));
            when(deviceEnrollmentRequestRepository.findLiveEnrollRequests(eq(organizationId), eq(SERIAL),
                    any(Instant.class))).thenReturn(List.of(live));
            when(deviceEnrollmentRequestRepository.save(any(DeviceEnrollmentRequest.class)))
                    .thenAnswer(AdditionalAnswers.returnsFirstArg());

            // Act: the Mac enrolls.
            String clientIdentifier = service.openEnrollmentRequest(organizationId, SERIAL);

            // Assert: a new request with the new value's hash is written.
            ArgumentCaptor<DeviceEnrollmentRequest> saved = ArgumentCaptor.forClass(DeviceEnrollmentRequest.class);
            verify(deviceEnrollmentRequestRepository).save(saved.capture());
            assertThat(saved.getValue().getClientIdentifierSha256())
                    .isEqualTo(clientIdentifierHelper.hashClientIdentifier(clientIdentifier))
                    .isNotEqualTo(live.getClientIdentifierSha256());
        }
    }
}
