package com.korur.oba.shrine.device.service.impl;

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
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

// 3. Java SDK
import org.springframework.data.domain.Limit;

import java.time.Duration;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.device.dto.DeviceSignerEnrollment;
import com.korur.oba.shrine.device.dto.LiveEnrollmentRequest;
import com.korur.oba.shrine.device.entity.DeviceEnrollment;
import com.korur.oba.shrine.device.entity.DeviceEnrollmentRequest;
import com.korur.oba.shrine.device.enums.DeviceCommandRequestType;
import com.korur.oba.shrine.device.enums.DeviceCommandStatus;
import com.korur.oba.shrine.device.enums.DeviceEnrollmentStatus;
import com.korur.oba.shrine.device.mapper.DeviceEnrollmentMapper;
import com.korur.oba.shrine.device.repository.DeviceEnrollmentRepository;
import com.korur.oba.shrine.device.repository.DeviceEnrollmentRequestRepository;

/**
 * Purpose:
 * Pins which enrollments count as open: every status but INACTIVE.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-20
 * @updated 2026-12-20
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("Reading device enrollments")
class DeviceEnrollmentQueryServiceImplUnitTest {

    private final UUID organizationId = UUID.randomUUID();

    @Mock
    private DeviceEnrollmentRepository deviceEnrollmentRepository;

    @Mock
    private DeviceEnrollmentRequestRepository deviceEnrollmentRequestRepository;

    @Mock
    private LoggingService loggingService;

    private DeviceEnrollmentQueryServiceImpl service;

    @BeforeEach
    void setUp() {
        service = new DeviceEnrollmentQueryServiceImpl(deviceEnrollmentRepository, new DeviceEnrollmentMapper(),
                deviceEnrollmentRequestRepository, loggingService);
    }

    @Nested
    @DisplayName("hasOpenEnrollment")
    class HasOpenEnrollment {

        @Test
        @DisplayName("PENDING, AUTHENTICATED and ACTIVE count as open, INACTIVE does not")
        void openStatuses_areEveryStatusButInactive() {
            // Arrange: the store reports an enrollment in one of the asked statuses.
            when(deviceEnrollmentRepository.existsByOrganizationIdAndStatusIn(eq(organizationId), any()))
                    .thenReturn(true);

            // Act: the organization is checked.
            boolean open = service.hasOpenEnrollment(organizationId);

            // Assert: the answer is the store's, asked with every status but INACTIVE.
            assertThat(open).isTrue();
            @SuppressWarnings("unchecked")
            ArgumentCaptor<Collection<DeviceEnrollmentStatus>> statuses = ArgumentCaptor.forClass(Collection.class);
            verify(deviceEnrollmentRepository).existsByOrganizationIdAndStatusIn(eq(organizationId),
                    statuses.capture());
            assertThat(statuses.getValue()).containsExactlyInAnyOrder(DeviceEnrollmentStatus.PENDING,
                    DeviceEnrollmentStatus.AUTHENTICATED, DeviceEnrollmentStatus.ACTIVE);
        }

        @Test
        @DisplayName("An organization without an open enrollment answers false")
        void noOpenEnrollment_answersFalse() {
            // Arrange: the store finds nothing open.
            when(deviceEnrollmentRepository.existsByOrganizationIdAndStatusIn(eq(organizationId), any()))
                    .thenReturn(false);

            // Act: the organization is checked.
            boolean open = service.hasOpenEnrollment(organizationId);

            // Assert: nothing is open.
            assertThat(open).isFalse();
        }
    }

    @Nested
    @DisplayName("findActiveEnrollment")
    class FindActiveEnrollment {

        @Test
        @DisplayName("Answers the device's ACTIVE enrollment in the organization")
        void activeEnrollment_isAnswered() {
            // Arrange: the store holds an ACTIVE enrollment of the device in the organization.
            UUID deviceId = UUID.randomUUID();
            DeviceEnrollment active = DeviceEnrollment.builder().id(UUID.randomUUID()).build();
            when(deviceEnrollmentRepository.findByDeviceIdAndOrganizationIdAndStatus(deviceId, organizationId,
                    DeviceEnrollmentStatus.ACTIVE)).thenReturn(Optional.of(active));

            // Act: the device's active enrollment is asked for.
            Optional<DeviceEnrollment> found = service.findActiveEnrollment(organizationId, deviceId);

            // Assert: the store's enrollment comes back.
            assertThat(found).containsSame(active);
        }
    }

    @Nested
    @DisplayName("listDueForInventory")
    class ListDueForInventory {

        @Test
        @DisplayName("Due enrollments are ACTIVE ones not asked for DeviceInformation since the cut-off, none waiting")
        void dueEnrollments_areAskedOfTheStoreWithTheRhythmCommand() {
            // Arrange: the store has one due enrollment.
            Instant askedBefore = Instant.parse("2026-12-19T10:00:00Z");
            DeviceEnrollment due = DeviceEnrollment.builder().id(UUID.randomUUID()).build();
            when(deviceEnrollmentRepository.findDueForInventory(eq(DeviceEnrollmentStatus.ACTIVE),
                    eq(DeviceCommandRequestType.DEVICE_INFORMATION), eq(askedBefore), any(), eq(Limit.of(200))))
                    .thenReturn(List.of(due));

            // Act
            List<DeviceEnrollment> dueEnrollments = service.listDueForInventory(askedBefore, 200);

            // Assert: the store's answer, asked with every status of a command still waiting.
            assertThat(dueEnrollments).containsExactly(due);
            @SuppressWarnings("unchecked")
            ArgumentCaptor<Collection<DeviceCommandStatus>> statuses = ArgumentCaptor.forClass(Collection.class);
            verify(deviceEnrollmentRepository).findDueForInventory(any(), any(), any(), statuses.capture(), any());
            assertThat(statuses.getValue()).containsExactlyInAnyOrder(DeviceCommandStatus.QUEUED,
                    DeviceCommandStatus.SENT, DeviceCommandStatus.NOT_NOW);
        }
    }

    @Nested
    @DisplayName("findSignerEnrollment")
    class FindSignerEnrollment {

        @Test
        @DisplayName("A certificate's fingerprint names its enrollment, its organization, device and status")
        void knownFingerprint_answersEnrollment() {
            // Arrange: an enrollment holds the fingerprint.
            UUID enrollmentId = UUID.randomUUID();
            UUID deviceId = UUID.randomUUID();
            DeviceEnrollment enrollment = DeviceEnrollment.builder().id(enrollmentId).organizationId(organizationId)
                    .deviceId(deviceId).status(DeviceEnrollmentStatus.AUTHENTICATED).build();
            when(deviceEnrollmentRepository.findByIdentityCertificateSha256("ab12")).thenReturn(Optional.of(enrollment));

            // Act: the signer is looked up.
            Optional<DeviceSignerEnrollment> found = service.findSignerEnrollment("ab12");

            // Assert: the enrollment's view comes back.
            assertThat(found).contains(new DeviceSignerEnrollment(enrollmentId, organizationId, deviceId,
                    DeviceEnrollmentStatus.AUTHENTICATED));
        }

        @Test
        @DisplayName("A certificate no enrollment was issued for answers nothing")
        void unknownFingerprint_answersEmpty() {
            // Arrange: no enrollment holds the fingerprint.
            when(deviceEnrollmentRepository.findByIdentityCertificateSha256("ab12")).thenReturn(Optional.empty());

            // Act: the signer is looked up.
            Optional<DeviceSignerEnrollment> found = service.findSignerEnrollment("ab12");

            // Assert: nothing is found.
            assertThat(found).isEmpty();
        }
    }

    @Nested
    @DisplayName("findLiveRequest")
    class FindLiveRequest {

        private static final String HASH = "a".repeat(64);

        private DeviceEnrollmentRequest aRequest(UUID owner, Instant expiresAt, Instant usedAt) {
            DeviceEnrollmentRequest request = DeviceEnrollmentRequest.builder()
                    .organizationId(owner)
                    .clientIdentifierSha256(HASH)
                    .serialNumber("C02TESTSERIAL")
                    .expiresAt(expiresAt)
                    .usedAt(usedAt)
                    .build();
            request.setId(UUID.randomUUID());
            return request;
        }

        @Test
        @DisplayName("An unused, unexpired request of the organization is live")
        void unusedRequestOfOrganization_isLive() {
            // Arrange
            DeviceEnrollmentRequest request = aRequest(organizationId, Instant.now().plus(Duration.ofHours(1)), null);
            when(deviceEnrollmentRequestRepository.findByClientIdentifierSha256(HASH)).thenReturn(Optional.of(request));

            // Act
            Optional<LiveEnrollmentRequest> live = service.findLiveRequest(organizationId, HASH);

            // Assert
            assertThat(live).contains(new LiveEnrollmentRequest(request.getId(), "C02TESTSERIAL"));
        }

        @Test
        @DisplayName("A request of another organization is not live")
        void requestOfOtherOrganization_isNotLive() {
            // Arrange
            DeviceEnrollmentRequest request =
                    aRequest(UUID.randomUUID(), Instant.now().plus(Duration.ofHours(1)), null);
            when(deviceEnrollmentRequestRepository.findByClientIdentifierSha256(HASH)).thenReturn(Optional.of(request));

            // Act & Assert
            assertThat(service.findLiveRequest(organizationId, HASH)).isEmpty();
        }

        @Test
        @DisplayName("A used or expired request is not live")
        void usedOrExpiredRequest_isNotLive() {
            // Arrange
            DeviceEnrollmentRequest used =
                    aRequest(organizationId, Instant.now().plus(Duration.ofHours(1)), Instant.now());
            DeviceEnrollmentRequest expired = aRequest(organizationId, Instant.now().minusSeconds(1), null);
            when(deviceEnrollmentRequestRepository.findByClientIdentifierSha256(HASH))
                    .thenReturn(Optional.of(used), Optional.of(expired), Optional.empty());

            // Act & Assert
            assertThat(service.findLiveRequest(organizationId, HASH)).isEmpty();
            assertThat(service.findLiveRequest(organizationId, HASH)).isEmpty();
            assertThat(service.findLiveRequest(organizationId, HASH)).isEmpty();
        }
    }

    @Nested
    @DisplayName("listEndingWithoutRenewal")
    class ListEndingWithoutRenewal {

        @Test
        @DisplayName("ACTIVE enrollments are read with PENDING and AUTHENTICATED as the renewal statuses")
        void readsActiveWithRenewalStatuses() {
            // Arrange: one ending enrollment in the window.
            Instant endsBefore = Instant.parse("2027-01-03T07:15:00Z");
            DeviceEnrollment ending = DeviceEnrollment.builder().id(UUID.randomUUID()).build();
            when(deviceEnrollmentRepository.findEndingWithoutRenewal(DeviceEnrollmentStatus.ACTIVE,
                    List.of(DeviceEnrollmentStatus.PENDING, DeviceEnrollmentStatus.AUTHENTICATED), endsBefore))
                    .thenReturn(List.of(ending));

            // Act: the ending enrollments are listed.
            List<DeviceEnrollment> listed = service.listEndingWithoutRenewal(endsBefore);

            // Assert: the repository's answer is handed on.
            assertThat(listed).containsExactly(ending);
        }
    }
}
