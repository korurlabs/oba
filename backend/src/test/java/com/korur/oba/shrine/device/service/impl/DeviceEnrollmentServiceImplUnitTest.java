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
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

// 3. Java SDK
import java.time.Instant;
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
import com.korur.oba.shrine.device.repository.DeviceEnrollmentRepository;
import com.korur.oba.shrine.device.repository.DeviceEnrollmentRequestRepository;
import com.korur.oba.shrine.device.repository.DeviceRepository;
import com.korur.oba.shrine.device.validator.DeviceValidator;

@ExtendWith(MockitoExtension.class)
@DisplayName("Recording an issued Mac identity")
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

    private DeviceEnrollmentServiceImpl service;

    @BeforeEach
    void setUp() {
        DeviceValidator deviceValidator = new DeviceValidator(deviceRepository, deviceEnrollmentRepository,
                deviceEnrollmentRequestRepository, loggingService);
        service = new DeviceEnrollmentServiceImpl(deviceRepository, deviceEnrollmentRepository,
                deviceEnrollmentRequestRepository, deviceValidator, loggingService);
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
}
