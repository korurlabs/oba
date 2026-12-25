package com.korur.oba.shrine.device.service.impl;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

// 3. Java SDK
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

// 4. Internal
import com.korur.oba.dojo.dto.SortResolver;
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.device.dto.DeviceInstalledAppEntry;
import com.korur.oba.shrine.device.dto.request.DeviceInstalledAppQueryRequest;
import com.korur.oba.shrine.device.dto.response.DeviceInstalledAppResponse;
import com.korur.oba.shrine.device.entity.Device;
import com.korur.oba.shrine.device.entity.DeviceInstalledApp;
import com.korur.oba.shrine.device.enums.DeviceStatus;
import com.korur.oba.shrine.device.exception.ExceptionDomainDeviceError;
import com.korur.oba.shrine.device.mapper.DeviceMapper;
import com.korur.oba.shrine.device.repository.DeviceEnrollmentRepository;
import com.korur.oba.shrine.device.repository.DeviceEnrollmentRequestRepository;
import com.korur.oba.shrine.device.repository.DeviceInstalledAppRepository;
import com.korur.oba.shrine.device.repository.DeviceProfileRepository;
import com.korur.oba.shrine.device.repository.DeviceRepository;
import com.korur.oba.shrine.device.validator.DeviceValidator;

/**
 * Purpose:
 * Pins what the installed-apps reads answer: one page of the device's apps with the page position and
 * the total, nothing for a device of another organization, and the app versions and listing Macs the
 * compliance check reads for the whole organization.
 *
 * Bigger picture:
 * The device page lists these apps; a foreign device id must never reveal another tenant's apps.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-21
 * @updated 2026-12-24
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("Reading the installed apps of a Mac")
class DeviceInstalledAppQueryServiceImplUnitTest {

    // The organization the request acts in.
    private final UUID organizationId = UUID.randomUUID();

    // The Mac whose apps are read.
    private final UUID deviceId = UUID.randomUUID();

    // Answers the device.
    @Mock
    private DeviceRepository deviceRepository;

    // Not read by the list; the validator needs it.
    @Mock
    private DeviceEnrollmentRepository deviceEnrollmentRepository;

    // Not read by the list; the validator needs it.
    @Mock
    private DeviceEnrollmentRequestRepository deviceEnrollmentRequestRepository;

    // Answers the apps.
    @Mock
    private DeviceInstalledAppRepository deviceInstalledAppRepository;

    // Builds the app rows.
    @Mock
    private DeviceMapper deviceMapper;

    // Turns the request into a page.
    @Mock
    private SortResolver sortResolver;

    // Takes the logs, which the tests do not check.
    @Mock
    private LoggingService loggingService;

    // The service under test.
    private DeviceInstalledAppQueryServiceImpl service;

    /**
     * Purpose:
     * Builds the service with the real validator over the mocked repositories.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-21
     * @updated 2026-12-21
     */
    @BeforeEach
    void setUp() {
        DeviceValidator deviceValidator = new DeviceValidator(deviceRepository, deviceEnrollmentRepository,
                deviceEnrollmentRequestRepository, mock(DeviceProfileRepository.class), loggingService);
        service = new DeviceInstalledAppQueryServiceImpl(deviceInstalledAppRepository, deviceValidator,
                deviceMapper, sortResolver, loggingService);
    }

    /**
     * Purpose:
     * Listing one page of a device's installed apps.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-21
     * @updated 2026-12-21
     */
    @Nested
    @DisplayName("listInstalledApps")
    class ListInstalledApps {

        /**
         * Purpose:
         * A device of the organization answers its page of apps as mapped rows, keeping the page and total.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-21
         * @updated 2026-12-21
         */
        @Test
        @DisplayName("A device of the organization answers its page of apps with the page position and total")
        void deviceOfTheOrganization_answersItsPageOfApps() {
            // Arrange: the device belongs to the organization and has 12 apps, of which the second page of 10
            // holds two.
            when(deviceRepository.findByIdAndOrganizationId(deviceId, organizationId))
                    .thenReturn(Optional.of(Device.builder().id(deviceId).organizationId(organizationId).build()));
            DeviceInstalledAppQueryRequest request = new DeviceInstalledAppQueryRequest();
            request.setPage(2);
            request.setAmount(10);
            Pageable pageable = PageRequest.of(1, 10, Sort.by(Sort.Order.asc("name"), Sort.Order.asc("id")));
            when(sortResolver.toPageable(request)).thenReturn(pageable);
            DeviceInstalledApp safari = DeviceInstalledApp.builder().id(UUID.randomUUID()).name("Safari").build();
            DeviceInstalledApp xcode = DeviceInstalledApp.builder().id(UUID.randomUUID()).name("Xcode").build();
            List<DeviceInstalledApp> storedApps = List.of(safari, xcode);
            when(deviceInstalledAppRepository.findByDeviceIdAndOrganizationId(deviceId, organizationId, pageable))
                    .thenReturn(new PageImpl<>(storedApps, pageable, 12));
            Instant collectedAt = Instant.parse("2026-12-21T08:00:00Z");
            List<DeviceInstalledAppResponse> rows = List.of(
                    DeviceInstalledAppResponse.builder().id(safari.getId()).name("Safari").collectedAt(collectedAt)
                            .build(),
                    DeviceInstalledAppResponse.builder().id(xcode.getId()).name("Xcode").collectedAt(collectedAt)
                            .build());
            when(deviceMapper.toInstalledAppResponses(storedApps)).thenReturn(rows);

            // Act: the page is read.
            Page<DeviceInstalledAppResponse> appPage = service.listInstalledApps(organizationId, deviceId, request);

            // Assert: the mapped rows come back in order, with the requested page and the device's total.
            assertThat(appPage.getContent()).containsExactlyElementsOf(rows);
            assertThat(appPage.getPageable()).isEqualTo(pageable);
            assertThat(appPage.getTotalElements()).isEqualTo(12);
        }

        /**
         * Purpose:
         * A device of another organization reads as missing and its apps are never read.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-21
         * @updated 2026-12-21
         */
        @Test
        @DisplayName("A device of another organization is refused as not found")
        void deviceOfAnotherOrganization_isRefusedAsNotFound() {
            // Arrange: the organization has no device with the id.
            when(deviceRepository.findByIdAndOrganizationId(deviceId, organizationId)).thenReturn(Optional.empty());
            DeviceInstalledAppQueryRequest request = new DeviceInstalledAppQueryRequest();

            // Act and Assert: the read is refused as a missing device.
            assertThatThrownBy(() -> service.listInstalledApps(organizationId, deviceId, request))
                    .isInstanceOf(NotFoundException.class)
                    .hasFieldOrPropertyWithValue("errorCode", ExceptionDomainDeviceError.NOT_DEVICE_FOUND.getCode());
            // Assert: no app was read and nothing was mapped.
            verifyNoInteractions(deviceInstalledAppRepository, deviceMapper);
        }
    }

    /**
     * Purpose:
     * Listing the versions of the given apps on every enrolled Mac of the organization.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-24
     * @updated 2026-12-24
     */
    @Nested
    @DisplayName("Reading the versions of the apps the CVE feed covers on every Mac")
    class ListInstalledAppVersions {

        @Test
        @DisplayName("The apps with the asked bundle ids are read in one query and handed on as entries")
        void askedBundles_areReadOnceAndMapped() {
            // Arrange: the organization's Macs have Chrome on one Mac.
            Set<String> bundleIds = Set.of("com.google.Chrome", "us.zoom.xos");
            DeviceInstalledApp chrome = DeviceInstalledApp.builder().deviceId(deviceId).bundleId("com.google.Chrome")
                    .version("120.0.6099.71").build();
            when(deviceInstalledAppRepository.findAllOfEnrolledDevicesByBundleIdIn(organizationId, bundleIds,
                    DeviceStatus.ENROLLED)).thenReturn(List.of(chrome));
            List<DeviceInstalledAppEntry> mapped = List.of(
                    new DeviceInstalledAppEntry(deviceId, "com.google.Chrome", "120.0.6099.71"));
            when(deviceMapper.toInstalledAppEntries(List.of(chrome))).thenReturn(mapped);

            // Act
            List<DeviceInstalledAppEntry> appVersions = service.listInstalledAppVersions(organizationId, bundleIds);

            // Assert: the enrolled Macs were read once and the mapped entries come back as they are.
            assertThat(appVersions).containsExactlyElementsOf(mapped);
            verify(deviceInstalledAppRepository).findAllOfEnrolledDevicesByBundleIdIn(organizationId, bundleIds,
                    DeviceStatus.ENROLLED);
            verifyNoMoreInteractions(deviceInstalledAppRepository);
        }

        @Test
        @DisplayName("No bundle id asked reads nothing")
        void noBundleAsked_readsNothing() {
            // Act
            List<DeviceInstalledAppEntry> appVersions = service.listInstalledAppVersions(organizationId, Set.of());

            // Assert: the database was not asked and nothing came back.
            assertThat(appVersions).isEmpty();
            verifyNoInteractions(deviceInstalledAppRepository);
            verify(deviceMapper).toInstalledAppEntries(List.of());
        }
    }

    /**
     * Purpose:
     * Listing the enrolled Macs of the organization that have listed their apps.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-24
     * @updated 2026-12-24
     */
    @Nested
    @DisplayName("Telling which Macs have listed their installed apps")
    class ListDevicesWithInstalledApps {

        @Test
        @DisplayName("Every Mac with a listed app is answered once")
        void macsWithListedApps_areAnsweredOnce() {
            // Arrange: two Macs of the organization have listed apps.
            UUID otherMac = UUID.randomUUID();
            when(deviceInstalledAppRepository.findDistinctEnrolledDeviceIds(organizationId, DeviceStatus.ENROLLED))
                    .thenReturn(List.of(deviceId, otherMac));

            // Act
            Set<UUID> reportingDevices = service.listDevicesWithInstalledApps(organizationId);

            // Assert
            assertThat(reportingDevices).containsExactlyInAnyOrder(deviceId, otherMac);
        }
    }
}
