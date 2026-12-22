package com.korur.oba.shrine.device.service.impl;

// 1. Framework-level
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;

// 2. Third-party
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

// 3. Java SDK
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

// 4. Internal
import com.korur.oba.dojo.dto.SortResolver;
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.device.dto.DeviceAssetEntry;
import com.korur.oba.shrine.device.dto.DevicePostureEntry;
import com.korur.oba.shrine.device.dto.request.DeviceQueryRequest;
import com.korur.oba.shrine.device.dto.response.DeviceDetailResponse;
import com.korur.oba.shrine.device.dto.response.DeviceListResponse;
import com.korur.oba.shrine.device.entity.Device;
import com.korur.oba.shrine.device.entity.DeviceInventory;
import com.korur.oba.shrine.device.enums.DeviceInventoryKind;
import com.korur.oba.shrine.device.enums.DeviceStatus;
import com.korur.oba.shrine.device.mapper.DeviceMapper;
import com.korur.oba.shrine.device.repository.DeviceEnrollmentRepository;
import com.korur.oba.shrine.device.repository.DeviceEnrollmentRequestRepository;
import com.korur.oba.shrine.device.repository.DeviceFileVaultKeyRepository;
import com.korur.oba.shrine.device.repository.DeviceInventoryRepository;
import com.korur.oba.shrine.device.repository.DeviceProfileRepository;
import com.korur.oba.shrine.device.repository.DeviceRepository;
import com.korur.oba.shrine.device.validator.DeviceValidator;

/**
 * Purpose:
 * Unit tests of {@link DeviceQueryServiceImpl}: the page of the device list.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-20
 * @updated 2026-12-22
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("Reading an organization's managed Macs")
class DeviceQueryServiceImplUnitTest {

    // The organization the request reads.
    private final UUID organizationId = UUID.randomUUID();

    // Answers the page of devices.
    @Mock
    private DeviceRepository deviceRepository;

    // Answers enrollments for the validator; not read by these reads.
    @Mock
    private DeviceEnrollmentRepository deviceEnrollmentRepository;

    // Answers enrollment requests for the validator; not read by these reads.
    @Mock
    private DeviceEnrollmentRequestRepository deviceEnrollmentRequestRepository;

    // Answers the SecurityInfo rows of the organization.
    @Mock
    private DeviceInventoryRepository deviceInventoryRepository;

    // Answers which Macs have a current escrowed FileVault key.
    @Mock
    private DeviceFileVaultKeyRepository deviceFileVaultKeyRepository;

    // Builds the rows.
    @Mock
    private DeviceMapper deviceMapper;

    // Turns the request into a page.
    @Mock
    private SortResolver sortResolver;

    // Takes the logs.
    @Mock
    private LoggingService loggingService;

    // The service under test.
    private DeviceQueryServiceImpl service;

    /**
     * Purpose:
     * Builds the service over the mocks.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-22
     */
    @BeforeEach
    void setUp() {
        DeviceValidator deviceValidator = new DeviceValidator(deviceRepository, deviceEnrollmentRepository,
                deviceEnrollmentRequestRepository, mock(DeviceProfileRepository.class), loggingService);
        service = new DeviceQueryServiceImpl(deviceRepository, deviceInventoryRepository,
                deviceFileVaultKeyRepository, deviceMapper, deviceValidator, sortResolver, loggingService);
    }

    /**
     * Purpose:
     * The list of devices.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     */
    @Nested
    @DisplayName("listDevices")
    class ListDevices {

        /**
         * Purpose:
         * The page holds the mapped rows of the matching devices and keeps the page position and total.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-20
         * @updated 2026-12-20
         */
        @Test
        @DisplayName("Returns the mapped rows with the page position and the total that matched")
        @SuppressWarnings("unchecked")
        void matchingDevices_returnsMappedPage() {
            // Arrange
            DeviceQueryRequest request = new DeviceQueryRequest();
            request.setPage(2);
            request.setAmount(1);
            Pageable pageable = PageRequest.of(1, 1);
            Device device = Device.builder().id(UUID.randomUUID()).serialNumber("C02TEST0001").build();
            DeviceListResponse row = DeviceListResponse.builder().id(device.getId()).serialNumber("C02TEST0001")
                    .build();
            when(sortResolver.toPageable(request)).thenReturn(pageable);
            when(deviceRepository.findAll(any(Specification.class), eq(pageable)))
                    .thenReturn(new PageImpl<>(List.of(device), pageable, 3));
            DeviceInventory securityInfo = DeviceInventory.builder().deviceId(device.getId())
                    .kind(DeviceInventoryKind.SECURITY_INFO).data(Map.of("FDE_Enabled", true)).build();
            when(deviceInventoryRepository.findByOrganizationIdAndKindAndDeviceIdIn(organizationId,
                    DeviceInventoryKind.SECURITY_INFO, List.of(device.getId()))).thenReturn(List.of(securityInfo));
            when(deviceFileVaultKeyRepository.findDeviceIdsWithCurrentKey(organizationId))
                    .thenReturn(Set.of(device.getId()));
            when(deviceMapper.toListResponses(List.of(device), Map.of(device.getId(), securityInfo),
                    Set.of(device.getId()))).thenReturn(List.of(row));

            // Act
            Page<DeviceListResponse> page = service.listDevices(organizationId, request);

            // Assert
            assertThat(page.getContent()).containsExactly(row);
            assertThat(page.getNumber()).isEqualTo(1);
            assertThat(page.getSize()).isEqualTo(1);
            assertThat(page.getTotalElements()).isEqualTo(3);
        }

        /**
         * Purpose:
         * An empty page reads no SecurityInfo answer.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-22
         * @updated 2026-12-22
         */
        @Test
        @DisplayName("An empty page reads no security answer")
        @SuppressWarnings("unchecked")
        void emptyPage_readsNoSecurityInfo() {
            // Arrange: no device matches the filters.
            DeviceQueryRequest request = new DeviceQueryRequest();
            Pageable pageable = PageRequest.of(0, 20);
            when(sortResolver.toPageable(request)).thenReturn(pageable);
            when(deviceRepository.findAll(any(Specification.class), eq(pageable)))
                    .thenReturn(new PageImpl<>(List.of(), pageable, 0));
            when(deviceFileVaultKeyRepository.findDeviceIdsWithCurrentKey(organizationId)).thenReturn(Set.of());
            when(deviceMapper.toListResponses(List.of(), Map.of(), Set.of())).thenReturn(List.of());

            // Act: the empty page is asked for.
            Page<DeviceListResponse> page = service.listDevices(organizationId, request);

            // Assert: the page is empty and the inventory is not asked.
            assertThat(page.getContent()).isEmpty();
            verifyNoInteractions(deviceInventoryRepository);
        }
    }

    /**
     * Purpose:
     * One device of the organization.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     */
    @Nested
    @DisplayName("getDevice")
    class GetDevice {

        /**
         * Purpose:
         * A device of the organization is answered as the mapper builds it.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-20
         * @updated 2026-12-20
         */
        @Test
        @DisplayName("A device of the organization is answered as the mapper builds it")
        void deviceOfTheOrganization_returnsMappedDetail() {
            // Arrange
            UUID deviceId = UUID.randomUUID();
            Device device = Device.builder().id(deviceId).organizationId(organizationId).build();
            DeviceDetailResponse detail = DeviceDetailResponse.builder().id(deviceId).build();
            when(deviceRepository.findByIdAndOrganizationId(deviceId, organizationId)).thenReturn(Optional.of(device));
            when(deviceFileVaultKeyRepository.existsByDeviceIdAndOrganizationIdAndSupersededAtIsNull(deviceId,
                    organizationId)).thenReturn(true);
            when(deviceMapper.toDetailResponse(device, true)).thenReturn(detail);

            // Act
            DeviceDetailResponse response = service.getDevice(organizationId, deviceId);

            // Assert
            assertThat(response).isSameAs(detail);
        }

        /**
         * Purpose:
         * A device of another organization reads as missing and nothing is mapped.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-20
         * @updated 2026-12-20
         */
        @Test
        @DisplayName("A device of another organization is not found")
        void deviceOfAnotherOrganization_isNotFound() {
            // Arrange
            UUID deviceId = UUID.randomUUID();
            when(deviceRepository.findByIdAndOrganizationId(deviceId, organizationId)).thenReturn(Optional.empty());

            // Act and Assert
            assertThatThrownBy(() -> service.getDevice(organizationId, deviceId))
                    .isInstanceOf(NotFoundException.class);
            verifyNoInteractions(deviceMapper);
        }
    }

    @Nested
    @DisplayName("listEnrolledDevices")
    class ListEnrolledDevices {

        @Test
        @DisplayName("Only the organization's enrolled Macs are read and answered as the mapper builds them")
        void enrolledMacs_returnsMappedEntries() {
            // Arrange: the organization has one enrolled Mac.
            Device device = Device.builder().id(UUID.randomUUID()).serialNumber("C02TEST0001").build();
            DeviceAssetEntry entry = new DeviceAssetEntry("C02TEST0001", null, null, null);
            when(deviceRepository.findByOrganizationIdAndStatusOrderBySerialNumberAsc(organizationId,
                    DeviceStatus.ENROLLED)).thenReturn(List.of(device));
            when(deviceMapper.toAssetEntries(List.of(device))).thenReturn(List.of(entry));

            // Act: another domain asks for the managed Macs.
            List<DeviceAssetEntry> entries = service.listEnrolledDevices(organizationId);

            // Assert: the mapped entry is answered.
            assertThat(entries).containsExactly(entry);
        }
    }

    @Nested
    @DisplayName("hasEverHadDevices")
    class HasEverHadDevices {

        @Test
        @DisplayName("The answer counts deleted devices, as the repository reports")
        void deviceHistory_isAnsweredFromTheRepository() {
            // Arrange: the organization has only a deleted device.
            when(deviceRepository.existsAnyDeviceIncludingDeleted(organizationId)).thenReturn(true);

            // Act and Assert: the organization counts as having had devices.
            assertThat(service.hasEverHadDevices(organizationId)).isTrue();
        }
    }

    @Nested
    @DisplayName("listOrganizationIdsThatEverHadDevices")
    class ListOrganizationIdsThatEverHadDevices {

        @Test
        @DisplayName("Every organization the repository names is answered")
        void organizationsWithDevices_areAnswered() {
            // Arrange: one organization has devices.
            when(deviceRepository.findOrganizationIdsWithAnyDeviceIncludingDeleted())
                    .thenReturn(List.of(organizationId));

            // Act and Assert: that organization is answered.
            assertThat(service.listOrganizationIdsThatEverHadDevices()).containsExactly(organizationId);
        }
    }

    @Nested
    @DisplayName("listPostureDevices")
    class ListPostureDevices {

        @Test
        @DisplayName("The enrolled Macs are mapped with the SecurityInfo answer of each and the escrowed keys")
        void enrolledMacs_areMappedWithTheirSecurityInfo() {
            // Arrange: one enrolled Mac with a SecurityInfo answer.
            UUID deviceId = UUID.randomUUID();
            Device device = Device.builder().id(deviceId).serialNumber("C02TEST0001").build();
            DeviceInventory securityInfo = DeviceInventory.builder().deviceId(deviceId)
                    .kind(DeviceInventoryKind.SECURITY_INFO).data(Map.of("FDE_Enabled", true)).build();
            DevicePostureEntry entry = new DevicePostureEntry(deviceId, "C02TEST0001", null, null, true, null, null,
                    null, null, true);
            when(deviceRepository.findByOrganizationIdAndStatusOrderBySerialNumberAsc(organizationId,
                    DeviceStatus.ENROLLED)).thenReturn(List.of(device));
            when(deviceInventoryRepository.findByOrganizationIdAndKind(organizationId,
                    DeviceInventoryKind.SECURITY_INFO)).thenReturn(List.of(securityInfo));
            when(deviceFileVaultKeyRepository.findDeviceIdsWithCurrentKey(organizationId))
                    .thenReturn(Set.of(deviceId));
            when(deviceMapper.toPostureEntries(List.of(device), Map.of(deviceId, securityInfo), Set.of(deviceId)))
                    .thenReturn(List.of(entry));

            // Act: the compliance domain asks for the Macs to check.
            List<DevicePostureEntry> entries = service.listPostureDevices(organizationId);

            // Assert: the mapped entry is answered.
            assertThat(entries).containsExactly(entry);
        }
    }
}
