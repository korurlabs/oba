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
import java.util.Collection;
import java.util.UUID;

// 4. Internal
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.device.enums.DeviceEnrollmentStatus;
import com.korur.oba.shrine.device.repository.DeviceEnrollmentRepository;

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
    private LoggingService loggingService;

    private DeviceEnrollmentQueryServiceImpl service;

    @BeforeEach
    void setUp() {
        service = new DeviceEnrollmentQueryServiceImpl(deviceEnrollmentRepository, loggingService);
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
}
