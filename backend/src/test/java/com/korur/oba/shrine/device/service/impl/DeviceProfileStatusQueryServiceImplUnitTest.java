package com.korur.oba.shrine.device.service.impl;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

// 3. Java SDK
import java.util.List;
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.connect.cloudflare.service.CloudflareConnectionQueryService;
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.device.dto.DeviceProfileStatusEntry;
import com.korur.oba.shrine.device.dto.response.DeviceProfileStatusResponse;
import com.korur.oba.shrine.device.entity.Device;
import com.korur.oba.shrine.device.entity.DeviceInventory;
import com.korur.oba.shrine.device.entity.DeviceProfile;
import com.korur.oba.shrine.device.entity.DeviceProfileInstall;
import com.korur.oba.shrine.device.enums.DeviceInventoryKind;
import com.korur.oba.shrine.device.enums.DeviceProfileState;
import com.korur.oba.shrine.device.exception.ExceptionDomainDeviceError;
import com.korur.oba.shrine.device.helper.DeviceProfileStatusHelper;
import com.korur.oba.shrine.device.mapper.DeviceProfileMapper;
import com.korur.oba.shrine.device.repository.DeviceEnrollmentRepository;
import com.korur.oba.shrine.device.repository.DeviceEnrollmentRequestRepository;
import com.korur.oba.shrine.device.repository.DeviceInventoryRepository;
import com.korur.oba.shrine.device.repository.DeviceProfileInstallRepository;
import com.korur.oba.shrine.device.repository.DeviceProfileRepository;
import com.korur.oba.shrine.device.repository.DeviceRepository;
import com.korur.oba.shrine.device.validator.DeviceValidator;

/**
 * Purpose:
 * Pins what the profile status read answers: the organization's profiles compared with the Mac's
 * install records and latest ProfileList answer, WARP only with a Cloudflare connection, and nothing for a
 * device of another organization.
 *
 * Bigger picture:
 * The device page shows these rows; a foreign device id must never reveal another tenant's profiles.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-22
 * @updated 2026-12-24
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("Reading the profile status of a Mac")
class DeviceProfileStatusQueryServiceImplUnitTest {

    // The organization the request acts in.
    private final UUID organizationId = UUID.randomUUID();

    // The Mac whose profiles are read.
    private final UUID deviceId = UUID.randomUUID();

    // Answers the device.
    @Mock
    private DeviceRepository deviceRepository;

    // Answers the organization's profiles.
    @Mock
    private DeviceProfileRepository deviceProfileRepository;

    // Answers the Mac's install records.
    @Mock
    private DeviceProfileInstallRepository deviceProfileInstallRepository;

    // Answers the Mac's latest ProfileList answer.
    @Mock
    private DeviceInventoryRepository deviceInventoryRepository;

    // Tells whether the organization has a Cloudflare connection, so WARP is expected.
    @Mock
    private CloudflareConnectionQueryService cloudflareConnectionQueryService;

    // Compares the profiles with what the Mac has.
    @Mock
    private DeviceProfileStatusHelper deviceProfileStatusHelper;

    // Builds the rows.
    @Mock
    private DeviceProfileMapper deviceProfileMapper;

    // Takes the logs, which the tests do not check.
    @Mock
    private LoggingService loggingService;

    // The service under test.
    private DeviceProfileStatusQueryServiceImpl service;

    /**
     * Purpose:
     * Builds the service with the real validator over the mocked repositories.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-22
     */
    @BeforeEach
    void setUp() {
        DeviceValidator deviceValidator = new DeviceValidator(deviceRepository,
                mock(DeviceEnrollmentRepository.class), mock(DeviceEnrollmentRequestRepository.class),
                deviceProfileRepository, loggingService);
        service = new DeviceProfileStatusQueryServiceImpl(deviceProfileRepository, deviceProfileInstallRepository,
                deviceInventoryRepository, deviceValidator, cloudflareConnectionQueryService, deviceProfileStatusHelper,
                deviceProfileMapper, loggingService);
    }

    /**
     * Purpose:
     * Listing where each expected profile stands on a Mac.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-22
     */
    @Nested
    @DisplayName("Listing where each expected profile stands on a Mac")
    class ListProfileStatuses {

        @Test
        @DisplayName("A device of the organization compares its organization's profiles with its own records")
        void deviceOfTheOrganization_answersTheComparedRows() {
            // Arrange: the organization has a profile and a Cloudflare connection, the Mac an install record and a
            // ProfileList answer.
            when(deviceRepository.findByIdAndOrganizationId(deviceId, organizationId))
                    .thenReturn(Optional.of(Device.builder().organizationId(organizationId).build()));
            List<DeviceProfile> profiles = List.of(DeviceProfile.builder().organizationId(organizationId).build());
            when(deviceProfileRepository.findByOrganizationIdOrderByDisplayNameAscIdAsc(organizationId))
                    .thenReturn(profiles);
            List<DeviceProfileInstall> installs = List.of(DeviceProfileInstall.builder().build());
            when(deviceProfileInstallRepository.findByDeviceIdAndOrganizationId(deviceId, organizationId))
                    .thenReturn(installs);
            Optional<DeviceInventory> profileList = Optional.of(DeviceInventory.builder().build());
            when(deviceInventoryRepository.findByDeviceIdAndOrganizationIdAndKind(deviceId, organizationId,
                    DeviceInventoryKind.PROFILE_LIST)).thenReturn(profileList);
            List<DeviceProfileStatusEntry> statuses = List.of(DeviceProfileStatusEntry.builder()
                    .state(DeviceProfileState.CURRENT).build());
            when(cloudflareConnectionQueryService.findTeamName(organizationId)).thenReturn(Optional.of("korur"));
            when(deviceProfileStatusHelper.buildProfileStatuses(profiles, installs, profileList, true))
                    .thenReturn(statuses);
            List<DeviceProfileStatusResponse> rows = List.of(DeviceProfileStatusResponse.builder()
                    .state(DeviceProfileState.CURRENT).build());
            when(deviceProfileMapper.toStatusResponses(statuses)).thenReturn(rows);

            // Act: the statuses are listed.
            List<DeviceProfileStatusResponse> profileStatuses = service.listProfileStatuses(organizationId, deviceId);

            // Assert: the mapped rows of the comparison come back.
            assertThat(profileStatuses).isSameAs(rows);
        }

        @Test
        @DisplayName("An organization without a Cloudflare connection compares the profiles without expecting WARP")
        void noCloudflareConnection_comparesWithoutWarp() {
            // Arrange: the organization has a profile but no Cloudflare connection, and the Mac has no records.
            when(deviceRepository.findByIdAndOrganizationId(deviceId, organizationId))
                    .thenReturn(Optional.of(Device.builder().organizationId(organizationId).build()));
            List<DeviceProfile> profiles = List.of(DeviceProfile.builder().organizationId(organizationId).build());
            when(deviceProfileRepository.findByOrganizationIdOrderByDisplayNameAscIdAsc(organizationId))
                    .thenReturn(profiles);
            when(deviceProfileInstallRepository.findByDeviceIdAndOrganizationId(deviceId, organizationId))
                    .thenReturn(List.of());
            when(deviceInventoryRepository.findByDeviceIdAndOrganizationIdAndKind(deviceId, organizationId,
                    DeviceInventoryKind.PROFILE_LIST)).thenReturn(Optional.empty());
            when(cloudflareConnectionQueryService.findTeamName(organizationId)).thenReturn(Optional.empty());

            // Act: the statuses are listed.
            service.listProfileStatuses(organizationId, deviceId);

            // Assert: the comparison is told that the organization has no Cloudflare connection.
            verify(deviceProfileStatusHelper).buildProfileStatuses(profiles, List.of(), Optional.empty(), false);
        }

        @Test
        @DisplayName("A device of another organization is refused as not found, without reading any profile")
        void deviceOfAnotherOrganization_isNotFound() {
            // Arrange: the organization has no device with the id.
            when(deviceRepository.findByIdAndOrganizationId(deviceId, organizationId)).thenReturn(Optional.empty());

            // Act and Assert: the read is refused with DEV_NOT_001 and no profile is read.
            assertThatThrownBy(() -> service.listProfileStatuses(organizationId, deviceId))
                    .isInstanceOf(NotFoundException.class)
                    .hasFieldOrPropertyWithValue("errorCode", ExceptionDomainDeviceError.NOT_DEVICE_FOUND.getCode());
            verifyNoInteractions(deviceProfileRepository, deviceProfileInstallRepository, deviceInventoryRepository,
                    cloudflareConnectionQueryService, deviceProfileStatusHelper, deviceProfileMapper);
        }
    }
}
