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

// 2. Third-party
import com.dd.plist.NSDictionary;
import com.dd.plist.PropertyListParser;

// 3. Java SDK
import java.nio.charset.StandardCharsets;
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.dojo.exception.internal.business.ConflictException;
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.device.dto.DevicePackageDefinition;
import com.korur.oba.shrine.device.entity.DeviceCommand;
import com.korur.oba.shrine.device.entity.DevicePackage;
import com.korur.oba.shrine.device.entity.DevicePackageInstall;
import com.korur.oba.shrine.device.enums.DeviceCommandRequestType;
import com.korur.oba.shrine.device.exception.ExceptionDomainDeviceError;
import com.korur.oba.shrine.device.helper.DevicePackageHelper;
import com.korur.oba.shrine.device.repository.DevicePackageInstallRepository;
import com.korur.oba.shrine.device.repository.DevicePackageRepository;
import com.korur.oba.shrine.device.service.DeviceCommandService;
import com.korur.oba.shrine.device.validator.DevicePackageValidator;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Purpose:
 * Storing an installer package with its manifest and hash, and queueing InstallEnterpriseApplication of it
 * on a Mac.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-22
 * @updated 2026-12-22
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("Device packages")
class DevicePackageServiceImplUnitTest {

    private static final UUID ORGANIZATION_ID = UUID.randomUUID();
    private static final UUID DEVICE_ID = UUID.randomUUID();
    private static final String IDENTIFIER = "com.microsoft.CompanyPortalMac";
    private static final String OLD_SHA256 = "a".repeat(64);
    private static final String NEW_SHA256 = "b".repeat(64);
    private static final String NEW_URL = "https://downloads.example.com/CompanyPortal-5.2410.0-Installer.pkg";

    @Mock
    private DevicePackageRepository devicePackageRepository;

    @Mock
    private DevicePackageInstallRepository devicePackageInstallRepository;

    @Mock
    private DeviceCommandService deviceCommandService;

    @Mock
    private DevicePackageValidator devicePackageValidator;

    @Mock
    private LoggingService loggingService;

    private DevicePackageServiceImpl service;

    @BeforeEach
    void setUp() {
        service = new DevicePackageServiceImpl(devicePackageRepository, devicePackageInstallRepository,
                deviceCommandService, devicePackageValidator, new DevicePackageHelper(), loggingService);
    }

    private static DevicePackageDefinition aNewCompanyPortalFile() {
        return DevicePackageDefinition.builder()
                .identifier(IDENTIFIER)
                .displayName("Company Portal")
                .bundleVersion("5.2410.0")
                .packageUrl(NEW_URL)
                .packageSha256(NEW_SHA256)
                .packageSizeBytes(200L)
                .build();
    }

    private static DevicePackage aStoredCompanyPortal() {
        DevicePackage stored = DevicePackage.builder()
                .organizationId(ORGANIZATION_ID)
                .identifier(IDENTIFIER)
                .displayName("Company Portal")
                .bundleVersion("5.2409.1")
                .packageUrl("https://downloads.example.com/CompanyPortal-5.2409.1-Installer.pkg")
                .packageSha256(OLD_SHA256)
                .packageSizeBytes(100L)
                .manifestPlist("<plist/>")
                .build();
        stored.setId(UUID.randomUUID());
        return stored;
    }

    private static DeviceCommand aQueuedCommand() {
        DeviceCommand command = DeviceCommand.builder()
                .organizationId(ORGANIZATION_ID)
                .deviceId(DEVICE_ID)
                .requestType(DeviceCommandRequestType.INSTALL_ENTERPRISE_APPLICATION)
                .build();
        command.setId(UUID.randomUUID());
        return command;
    }

    private static NSDictionary readPlist(String xml) throws Exception {
        return (NSDictionary) PropertyListParser.parse(xml.getBytes(StandardCharsets.UTF_8));
    }

    @Nested
    @DisplayName("Registering a package of an app")
    class SavePackage {

        @Test
        @DisplayName("A first package of an app is stored with its hash, size and a manifest that pins them")
        void firstPackage_isStoredWithItsManifest() throws Exception {
            // Arrange: the organization has no package for the app yet.
            when(devicePackageRepository.findByOrganizationIdAndIdentifier(ORGANIZATION_ID, IDENTIFIER))
                    .thenReturn(Optional.empty());
            when(devicePackageRepository.save(any(DevicePackage.class))).thenAnswer(call -> call.getArgument(0));

            // Act: the Company Portal file is registered.
            DevicePackage saved = service.savePackage(ORGANIZATION_ID, aNewCompanyPortalFile());

            // Assert: the row holds the organization, the app, the file and a manifest naming the same file.
            assertThat(saved.getOrganizationId()).isEqualTo(ORGANIZATION_ID);
            assertThat(saved.getIdentifier()).isEqualTo(IDENTIFIER);
            assertThat(saved.getBundleVersion()).isEqualTo("5.2410.0");
            assertThat(saved.getPackageUrl()).isEqualTo(NEW_URL);
            assertThat(saved.getPackageSha256()).isEqualTo(NEW_SHA256);
            assertThat(saved.getPackageSizeBytes()).isEqualTo(200L);
            NSDictionary storedManifest = readPlist(saved.getManifestPlist());
            assertEquals(new DevicePackageHelper().buildManifest(saved), storedManifest);
            assertThat(saved.getManifestPlist()).contains(NEW_SHA256).contains(NEW_URL);
        }

        @Test
        @DisplayName("A new file for an app already stored replaces the file and manifest on the same row")
        void newFileForStoredApp_replacesTheFile() {
            // Arrange: the organization has an older Company Portal file.
            DevicePackage stored = aStoredCompanyPortal();
            UUID storedId = stored.getId();
            when(devicePackageRepository.findByOrganizationIdAndIdentifier(ORGANIZATION_ID, IDENTIFIER))
                    .thenReturn(Optional.of(stored));
            when(devicePackageRepository.save(any(DevicePackage.class))).thenAnswer(call -> call.getArgument(0));

            // Act: the newer file is registered.
            DevicePackage saved = service.savePackage(ORGANIZATION_ID, aNewCompanyPortalFile());

            // Assert: the same row now names the new version, address, hash and manifest.
            assertThat(saved).isSameAs(stored);
            assertThat(saved.getId()).isEqualTo(storedId);
            assertThat(saved.getBundleVersion()).isEqualTo("5.2410.0");
            assertThat(saved.getPackageSha256()).isEqualTo(NEW_SHA256);
            assertThat(saved.getManifestPlist()).contains(NEW_SHA256).doesNotContain(OLD_SHA256);
        }
    }

    @Nested
    @DisplayName("Installing a package on a Mac")
    class InstallPackage {

        @Test
        @DisplayName("InstallEnterpriseApplication is queued with the package's manifest inline")
        void install_queuesTheCommandWithTheManifest() throws Exception {
            // Arrange: the organization has Company Portal and the Mac can take commands.
            DevicePackage stored = aStoredCompanyPortal();
            when(devicePackageValidator.ensurePackageExists(ORGANIZATION_ID, stored.getId())).thenReturn(stored);
            DeviceCommand queued = aQueuedCommand();
            ArgumentCaptor<String> payload = ArgumentCaptor.forClass(String.class);
            when(deviceCommandService.enqueue(eq(ORGANIZATION_ID), eq(DEVICE_ID),
                    eq(DeviceCommandRequestType.INSTALL_ENTERPRISE_APPLICATION), payload.capture()))
                    .thenReturn(queued);
            when(devicePackageInstallRepository.findByDeviceIdAndPackageIdAndOrganizationId(DEVICE_ID,
                    stored.getId(), ORGANIZATION_ID)).thenReturn(Optional.empty());

            // Act: the package is installed on the Mac.
            DeviceCommand command = service.installPackage(ORGANIZATION_ID, DEVICE_ID, stored.getId());

            // Assert: the queued dictionary names the request type and carries the package's manifest.
            assertThat(command).isSameAs(queued);
            NSDictionary sent = readPlist(payload.getValue());
            assertThat(sent.objectForKey("RequestType").toJavaObject()).isEqualTo("InstallEnterpriseApplication");
            assertEquals(new DevicePackageHelper().buildManifest(stored), sent.objectForKey("Manifest"));
        }

        @Test
        @DisplayName("A first install starts the device's row for the package with the command and the hash it sends")
        void firstInstall_startsTheRow() {
            // Arrange: the package was never sent to the Mac.
            DevicePackage stored = aStoredCompanyPortal();
            when(devicePackageValidator.ensurePackageExists(ORGANIZATION_ID, stored.getId())).thenReturn(stored);
            DeviceCommand queued = aQueuedCommand();
            when(deviceCommandService.enqueue(eq(ORGANIZATION_ID), eq(DEVICE_ID),
                    eq(DeviceCommandRequestType.INSTALL_ENTERPRISE_APPLICATION), anyString())).thenReturn(queued);
            when(devicePackageInstallRepository.findByDeviceIdAndPackageIdAndOrganizationId(DEVICE_ID,
                    stored.getId(), ORGANIZATION_ID)).thenReturn(Optional.empty());

            // Act: the package is installed on the Mac.
            service.installPackage(ORGANIZATION_ID, DEVICE_ID, stored.getId());

            // Assert: a new row names the organization, the Mac, the package, the hash and the command.
            ArgumentCaptor<DevicePackageInstall> savedInstall = ArgumentCaptor.forClass(DevicePackageInstall.class);
            verify(devicePackageInstallRepository).save(savedInstall.capture());
            assertThat(savedInstall.getValue().getId()).isNull();
            assertThat(savedInstall.getValue().getOrganizationId()).isEqualTo(ORGANIZATION_ID);
            assertThat(savedInstall.getValue().getDeviceId()).isEqualTo(DEVICE_ID);
            assertThat(savedInstall.getValue().getPackageId()).isEqualTo(stored.getId());
            assertThat(savedInstall.getValue().getPackageSha256()).isEqualTo(OLD_SHA256);
            assertThat(savedInstall.getValue().getLastCommandId()).isEqualTo(queued.getId());
        }

        @Test
        @DisplayName("A later install moves the device's row to the new command and the current hash")
        void laterInstall_movesTheRow() {
            // Arrange: the Mac was sent an older file of the package before.
            DevicePackage stored = aStoredCompanyPortal();
            stored.setPackageSha256(NEW_SHA256);
            when(devicePackageValidator.ensurePackageExists(ORGANIZATION_ID, stored.getId())).thenReturn(stored);
            DeviceCommand queued = aQueuedCommand();
            when(deviceCommandService.enqueue(eq(ORGANIZATION_ID), eq(DEVICE_ID),
                    eq(DeviceCommandRequestType.INSTALL_ENTERPRISE_APPLICATION), anyString())).thenReturn(queued);
            DevicePackageInstall earlier = DevicePackageInstall.builder()
                    .organizationId(ORGANIZATION_ID)
                    .deviceId(DEVICE_ID)
                    .packageId(stored.getId())
                    .packageSha256(OLD_SHA256)
                    .lastCommandId(UUID.randomUUID())
                    .build();
            earlier.setId(UUID.randomUUID());
            when(devicePackageInstallRepository.findByDeviceIdAndPackageIdAndOrganizationId(DEVICE_ID,
                    stored.getId(), ORGANIZATION_ID)).thenReturn(Optional.of(earlier));

            // Act: the package is installed on the Mac again.
            service.installPackage(ORGANIZATION_ID, DEVICE_ID, stored.getId());

            // Assert: the same row now names the new command and the current hash.
            verify(devicePackageInstallRepository).save(earlier);
            assertThat(earlier.getPackageSha256()).isEqualTo(NEW_SHA256);
            assertThat(earlier.getLastCommandId()).isEqualTo(queued.getId());
        }

        @Test
        @DisplayName("A package the organization does not have is refused and nothing is queued")
        void unknownPackage_isRefused() {
            // Arrange: the validator refuses the package id.
            UUID unknownPackage = UUID.randomUUID();
            when(devicePackageValidator.ensurePackageExists(ORGANIZATION_ID, unknownPackage))
                    .thenThrow(new NotFoundException(ExceptionDomainDeviceError.NOT_DEVICE_PACKAGE_FOUND));

            // Act and Assert: the install answers 404 and neither a command nor a row is written.
            assertThatThrownBy(() -> service.installPackage(ORGANIZATION_ID, DEVICE_ID, unknownPackage))
                    .isInstanceOf(NotFoundException.class)
                    .hasFieldOrPropertyWithValue("errorCode",
                            ExceptionDomainDeviceError.NOT_DEVICE_PACKAGE_FOUND.getCode());
            verifyNoInteractions(deviceCommandService);
            verifyNoInteractions(devicePackageInstallRepository);
        }

        @Test
        @DisplayName("A Mac without an ACTIVE enrollment is refused and no row is written")
        void unenrolledMac_isRefused() {
            // Arrange: the command queue refuses the Mac.
            DevicePackage stored = aStoredCompanyPortal();
            when(devicePackageValidator.ensurePackageExists(ORGANIZATION_ID, stored.getId())).thenReturn(stored);
            when(deviceCommandService.enqueue(eq(ORGANIZATION_ID), eq(DEVICE_ID),
                    eq(DeviceCommandRequestType.INSTALL_ENTERPRISE_APPLICATION), anyString()))
                    .thenThrow(new ConflictException(ExceptionDomainDeviceError.STA_DEVICE_NOT_ENROLLED));

            // Act and Assert: the install answers 409 and the device's row is not touched.
            assertThatThrownBy(() -> service.installPackage(ORGANIZATION_ID, DEVICE_ID, stored.getId()))
                    .isInstanceOf(ConflictException.class)
                    .hasFieldOrPropertyWithValue("errorCode",
                            ExceptionDomainDeviceError.STA_DEVICE_NOT_ENROLLED.getCode());
            verify(devicePackageInstallRepository, never()).save(any());
        }
    }
}
