package com.korur.oba.shrine.device.service.impl;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

// 2. Third-party
import com.dd.plist.NSArray;
import com.dd.plist.NSDictionary;
import com.dd.plist.PropertyListParser;

// 3. Java SDK
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.dojo.audit.dto.request.AuditLogRequest;
import com.korur.oba.dojo.audit.mapper.AuditLogMapper;
import com.korur.oba.dojo.audit.service.AuditService;
import com.korur.oba.dojo.exception.internal.business.ConflictException;
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.dojo.exception.internal.infrastructure.InternalServerErrorException;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.device.dto.DevicePackageDefinition;
import com.korur.oba.shrine.device.dto.projection.DevicePackageTargetProjection;
import com.korur.oba.shrine.device.dto.request.DevicePackageUpdateRequest;
import com.korur.oba.shrine.device.dto.response.DevicePackageResponse;
import com.korur.oba.shrine.device.entity.DeviceCommand;
import com.korur.oba.shrine.device.entity.DevicePackage;
import com.korur.oba.shrine.device.entity.DevicePackageInstall;
import com.korur.oba.shrine.device.enums.DeviceCommandRequestType;
import com.korur.oba.shrine.device.exception.ExceptionDomainDeviceError;
import com.korur.oba.shrine.device.helper.DevicePackageHelper;
import com.korur.oba.shrine.device.mapper.DevicePackageMapper;
import com.korur.oba.shrine.device.repository.DevicePackageInstallRepository;
import com.korur.oba.shrine.device.repository.DevicePackageRepository;
import com.korur.oba.shrine.device.service.DeviceCommandService;
import com.korur.oba.shrine.device.validator.DevicePackageValidator;
import com.korur.oba.shrine.device.validator.DeviceValidator;
import com.korur.oba.shrine.identity.entity.User;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

/**
 * Purpose:
 * Storing an installer package with its manifest and hash, and queueing InstallEnterpriseApplication of it
 * on a Mac.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-22
 * @updated 2026-12-24
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("Device packages")
class DevicePackageServiceImplUnitTest {

    private static final UUID ORGANIZATION_ID = UUID.randomUUID();
    private static final UUID DEVICE_ID = UUID.randomUUID();
    private static final String IDENTIFIER = "com.korur.login";
    private static final String OLD_SHA256 = "a".repeat(64);
    private static final String NEW_SHA256 = "b".repeat(64);
    private static final String NEW_URL = "https://downloads.example.com/KorurLogin-5.2410.0-Installer.pkg";

    @Mock
    private DevicePackageRepository devicePackageRepository;

    @Mock
    private DevicePackageInstallRepository devicePackageInstallRepository;

    @Mock
    private DeviceCommandService deviceCommandService;

    @Mock
    private DevicePackageValidator devicePackageValidator;

    @Mock
    private DeviceValidator deviceValidator;

    @Mock
    private AuditService auditService;

    @Mock
    private AuditLogMapper auditLogMapper;

    @Mock
    private LoggingService loggingService;

    private DevicePackageServiceImpl service;

    @BeforeEach
    void setUp() {
        service = new DevicePackageServiceImpl(devicePackageRepository, devicePackageInstallRepository,
                deviceCommandService, devicePackageValidator, deviceValidator, new DevicePackageHelper(),
                new DevicePackageMapper(), auditService, auditLogMapper, loggingService);
    }

    private static DevicePackageDefinition aNewFile() {
        return DevicePackageDefinition.builder()
                .identifier(IDENTIFIER)
                .displayName("Korur Login")
                .bundleVersion("5.2410.0")
                .packageUrl(NEW_URL)
                .packageSha256(NEW_SHA256)
                .packageSizeBytes(200L)
                .build();
    }

    private static DevicePackage aStoredPackage() {
        DevicePackage stored = DevicePackage.builder()
                .organizationId(ORGANIZATION_ID)
                .identifier(IDENTIFIER)
                .displayName("Korur Login")
                .bundleVersion("5.2409.1")
                .packageUrl("https://downloads.example.com/KorurLogin-5.2409.1-Installer.pkg")
                .packageSha256(OLD_SHA256)
                .packageSizeBytes(100L)
                .build();
        stored.setManifestPlist(aStoredManifest().toXMLPropertyList());
        stored.setId(UUID.randomUUID());
        return stored;
    }

    /**
     * A manifest as an earlier build stored it, with a title the current builder would not write, so a test
     * can tell the stored manifest from one built again.
     */
    private static NSDictionary aStoredManifest() {
        NSDictionary metadata = new NSDictionary();
        metadata.put("bundle-identifier", IDENTIFIER);
        metadata.put("bundle-version", "5.2409.1");
        metadata.put("kind", "software");
        metadata.put("title", "Korur Login as stored");
        NSDictionary item = new NSDictionary();
        item.put("metadata", metadata);
        NSDictionary manifest = new NSDictionary();
        manifest.put("items", new NSArray(item));
        return manifest;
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

            // Act: the file is registered.
            DevicePackage saved = service.savePackage(ORGANIZATION_ID, aNewFile());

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
            // Arrange: the organization has an older file of the app.
            DevicePackage stored = aStoredPackage();
            UUID storedId = stored.getId();
            when(devicePackageRepository.findByOrganizationIdAndIdentifier(ORGANIZATION_ID, IDENTIFIER))
                    .thenReturn(Optional.of(stored));
            when(devicePackageRepository.save(any(DevicePackage.class))).thenAnswer(call -> call.getArgument(0));

            // Act: the newer file is registered.
            DevicePackage saved = service.savePackage(ORGANIZATION_ID, aNewFile());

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
        @DisplayName("InstallEnterpriseApplication is queued with the stored manifest inline, not one built again")
        void install_queuesTheCommandWithTheManifest() throws Exception {
            // Arrange: the organization has the package and the Mac can take commands.
            DevicePackage stored = aStoredPackage();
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

            // Assert: the queued dictionary names the request type and carries the stored manifest unchanged.
            assertThat(command).isSameAs(queued);
            NSDictionary sent = readPlist(payload.getValue());
            assertThat(sent.objectForKey("RequestType").toJavaObject()).isEqualTo("InstallEnterpriseApplication");
            assertEquals(readPlist(stored.getManifestPlist()), sent.objectForKey("Manifest"));
            assertThat(sent.objectForKey("Manifest")).isNotEqualTo(new DevicePackageHelper().buildManifest(stored));
        }

        @Test
        @DisplayName("A stored manifest that does not read back fails with DEV_INT_001 and nothing is queued")
        void unreadableManifest_failsWithoutQueueing() {
            // Arrange: the package row holds a manifest that is not a property list.
            DevicePackage stored = aStoredPackage();
            stored.setManifestPlist("not a property list");
            when(devicePackageValidator.ensurePackageExists(ORGANIZATION_ID, stored.getId())).thenReturn(stored);

            // Act and Assert: the install answers 500 and neither a command nor a row is written.
            assertThatThrownBy(() -> service.installPackage(ORGANIZATION_ID, DEVICE_ID, stored.getId()))
                    .isInstanceOf(InternalServerErrorException.class)
                    .hasFieldOrPropertyWithValue("errorCode",
                            ExceptionDomainDeviceError.INT_DEVICE_PACKAGE_MANIFEST_UNREADABLE.getCode());
            verifyNoInteractions(deviceCommandService);
            verifyNoInteractions(devicePackageInstallRepository);
        }

        @Test
        @DisplayName("A stored manifest that is not a dictionary fails with DEV_INT_001 and nothing is queued")
        void manifestNotADictionary_failsWithoutQueueing() {
            // Arrange: the package row holds a property list whose top value is an array.
            DevicePackage stored = aStoredPackage();
            stored.setManifestPlist(new NSArray(aStoredManifest()).toXMLPropertyList());
            when(devicePackageValidator.ensurePackageExists(ORGANIZATION_ID, stored.getId())).thenReturn(stored);

            // Act and Assert: the install answers 500 and neither a command nor a row is written.
            assertThatThrownBy(() -> service.installPackage(ORGANIZATION_ID, DEVICE_ID, stored.getId()))
                    .isInstanceOf(InternalServerErrorException.class)
                    .hasFieldOrPropertyWithValue("errorCode",
                            ExceptionDomainDeviceError.INT_DEVICE_PACKAGE_MANIFEST_UNREADABLE.getCode());
            verifyNoInteractions(deviceCommandService);
            verifyNoInteractions(devicePackageInstallRepository);
        }

        @Test
        @DisplayName("A first install starts the device's row for the package with the command and the hash it sends")
        void firstInstall_startsTheRow() {
            // Arrange: the package was never sent to the Mac.
            DevicePackage stored = aStoredPackage();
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
            DevicePackage stored = aStoredPackage();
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
            DevicePackage stored = aStoredPackage();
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

    @Nested
    @DisplayName("Installing a required app on a Mac that misses it")
    class InstallMissingRequiredApp {

        private static final Instant ONE_DAY_AGO = Instant.parse("2026-12-21T10:00:00Z");

        @Test
        @DisplayName("A Mac that misses the app is locked, checked and then queued")
        void macMissingTheApp_isLockedCheckedAndQueued() {
            // Arrange: under the lock the Mac still misses the app.
            DevicePackage stored = aStoredPackage();
            when(devicePackageInstallRepository.findMissingRequiredApp(ORGANIZATION_ID, DEVICE_ID, stored.getId(),
                    ONE_DAY_AGO, 3600L)).thenReturn(Optional.of(mock(DevicePackageTargetProjection.class)));
            when(devicePackageValidator.ensurePackageExists(ORGANIZATION_ID, stored.getId())).thenReturn(stored);
            DeviceCommand queuedCommand = DeviceCommand.builder().build();
            queuedCommand.setId(UUID.randomUUID());
            when(deviceCommandService.enqueue(eq(ORGANIZATION_ID), eq(DEVICE_ID),
                    eq(DeviceCommandRequestType.INSTALL_ENTERPRISE_APPLICATION), anyString()))
                    .thenReturn(queuedCommand);

            // Act: the rollout asks for the Mac.
            boolean queued = service.installMissingRequiredApp(ORGANIZATION_ID, DEVICE_ID, stored.getId(), ONE_DAY_AGO);

            // Assert: the lock comes before the check and the command after it.
            assertThat(queued).isTrue();
            InOrder order = inOrder(deviceValidator, devicePackageInstallRepository, deviceCommandService);
            order.verify(deviceValidator).ensureDeviceExistsForUpdate(ORGANIZATION_ID, DEVICE_ID);
            order.verify(devicePackageInstallRepository).findMissingRequiredApp(ORGANIZATION_ID, DEVICE_ID,
                    stored.getId(), ONE_DAY_AGO, 3600L);
            order.verify(deviceCommandService).enqueue(any(), any(), any(), anyString());
        }

        @Test
        @DisplayName("A Mac that no longer misses the app is sent nothing")
        void macWithTheApp_isSentNothing() {
            // Arrange: another run queued the file since the Mac was listed.
            UUID packageId = UUID.randomUUID();
            when(devicePackageInstallRepository.findMissingRequiredApp(ORGANIZATION_ID, DEVICE_ID, packageId,
                    ONE_DAY_AGO, 3600L)).thenReturn(Optional.empty());

            // Act: the rollout asks for the Mac.
            boolean queued = service.installMissingRequiredApp(ORGANIZATION_ID, DEVICE_ID, packageId, ONE_DAY_AGO);

            // Assert: nothing is queued.
            assertThat(queued).isFalse();
            verifyNoInteractions(deviceCommandService);
        }
    }

    @Nested
    @DisplayName("Registering a required app")
    class RegisterRequiredApp {

        private final User actor = anActor();

        private static User anActor() {
            User user = User.builder().build();
            user.setId(UUID.randomUUID());
            return user;
        }

        private static DevicePackageUpdateRequest aRegistration() {
            return DevicePackageUpdateRequest.builder()
                    .identifier(IDENTIFIER)
                    .displayName("Korur Login")
                    .bundleVersion("5.2410.0")
                    .packageUrl(NEW_URL)
                    .packageSha256(NEW_SHA256)
                    .packageSizeBytes(200L)
                    .build();
        }

        // A stand-in for the request the audit mapper builds.
        private static AuditLogRequest anAuditRequest() {
            return new AuditLogRequest(UUID.randomUUID(), UUID.randomUUID(), "ACTION", "DevicePackage",
                    UUID.randomUUID(), null, null);
        }

        @Test
        @DisplayName("A first registration stores the app as required and audits it without old values")
        void firstRegistration_isStoredAndAudited() {
            // Arrange: no package for the app yet, and the audit mapper answers a request.
            when(devicePackageRepository.findByOrganizationIdAndIdentifier(ORGANIZATION_ID, IDENTIFIER))
                    .thenReturn(Optional.empty());
            when(devicePackageRepository.save(any(DevicePackage.class))).thenAnswer(call -> {
                DevicePackage saved = call.getArgument(0);
                saved.setId(UUID.randomUUID());
                return saved;
            });
            AuditLogRequest auditRequest = anAuditRequest();
            when(auditLogMapper.toRequest(eq(ORGANIZATION_ID), eq(actor.getId()), eq("DEVICE_PACKAGE_SAVED"),
                    eq("DevicePackage"), any(UUID.class), isNull(), any())).thenReturn(auditRequest);

            // Act: the owner registers the file.
            DevicePackageResponse response = service.registerRequiredApp(actor, ORGANIZATION_ID, aRegistration());

            // Assert: the package is the app's with the registered file, and one audit row is written.
            assertThat(response.identifier()).isEqualTo(IDENTIFIER);
            assertThat(response.displayName()).isEqualTo("Korur Login");
            assertThat(response.packageSha256()).isEqualTo(NEW_SHA256);
            assertThat(response.packageSizeBytes()).isEqualTo(200L);
            verify(auditService).logInCurrentTransaction(auditRequest);
        }

        @Test
        @DisplayName("A new file replaces the stored one and the audit row shows the file it replaced")
        void newFile_replacesAndAuditsTheOldFile() {
            // Arrange: an OWNER stopped requiring the app, whose older file is stored.
            DevicePackage stored = aStoredPackage();
            when(devicePackageRepository.findByOrganizationIdAndIdentifier(ORGANIZATION_ID, IDENTIFIER))
                    .thenReturn(Optional.of(stored));
            when(devicePackageRepository.save(any(DevicePackage.class))).thenAnswer(call -> call.getArgument(0));
            ArgumentCaptor<Map<String, Object>> valuesBefore = mapCaptor();
            ArgumentCaptor<Map<String, Object>> valuesAfter = mapCaptor();
            when(auditLogMapper.toRequest(eq(ORGANIZATION_ID), eq(actor.getId()), eq("DEVICE_PACKAGE_SAVED"),
                    eq("DevicePackage"), eq(stored.getId()), valuesBefore.capture(), valuesAfter.capture()))
                    .thenReturn(anAuditRequest());

            // Act: the owner registers a newer file.
            DevicePackageResponse response = service.registerRequiredApp(actor, ORGANIZATION_ID, aRegistration());

            // Assert: the same row holds the new file and is required again, and the audit row names both hashes.
            assertThat(stored.isRequired()).isTrue();
            assertThat(response.id()).isEqualTo(stored.getId());
            assertThat(response.bundleVersion()).isEqualTo("5.2410.0");
            assertThat(valuesBefore.getValue().get("packageSha256")).isEqualTo(OLD_SHA256);
            assertThat(valuesAfter.getValue().get("packageSha256")).isEqualTo(NEW_SHA256);
        }

        @Test
        @DisplayName("The registration takes the app's lock before it reads the stored package")
        void registration_locksBeforeReadingTheStoredPackage() {
            // Arrange: no package for the app yet, and the audit mapper answers a request.
            when(devicePackageRepository.findByOrganizationIdAndIdentifier(ORGANIZATION_ID, IDENTIFIER))
                    .thenReturn(Optional.empty());
            when(devicePackageRepository.save(any(DevicePackage.class))).thenAnswer(call -> call.getArgument(0));
            when(auditLogMapper.toRequest(any(), any(), anyString(), anyString(), any(), any(), any()))
                    .thenReturn(anAuditRequest());

            // Act: the owner registers the file.
            service.registerRequiredApp(actor, ORGANIZATION_ID, aRegistration());

            // Assert: the lock for this organization and app comes first, then both reads of the stored package
            // (for the audit row and for the save).
            InOrder order = inOrder(devicePackageRepository);
            order.verify(devicePackageRepository).lockPackage("ulak-package:" + ORGANIZATION_ID + ":" + IDENTIFIER);
            order.verify(devicePackageRepository, times(2))
                    .findByOrganizationIdAndIdentifier(ORGANIZATION_ID, IDENTIFIER);
        }

        @SuppressWarnings("unchecked")
        private ArgumentCaptor<Map<String, Object>> mapCaptor() {
            return ArgumentCaptor.forClass(Map.class);
        }
    }

    @Nested
    @DisplayName("Stopping to require an app")
    class StopRequiringApp {

        private final User actor = User.builder().build();

        @Test
        @DisplayName("The row stays, is no longer required, and the change is audited")
        void requiredApp_isKeptAndNoLongerRequired() {
            // Arrange: the organization requires the app.
            actor.setId(UUID.randomUUID());
            DevicePackage stored = aStoredPackage();
            stored.setRequired(true);
            when(devicePackageValidator.ensureRequiredPackageExistsForUpdate(ORGANIZATION_ID, stored.getId()))
                    .thenReturn(stored);
            AuditLogRequest auditRequest = new AuditLogRequest(ORGANIZATION_ID, actor.getId(), "ACTION",
                    "DevicePackage", stored.getId(), null, null);
            when(auditLogMapper.toRequest(eq(ORGANIZATION_ID), eq(actor.getId()), eq("DEVICE_PACKAGE_NOT_REQUIRED"),
                    eq("DevicePackage"), eq(stored.getId()),
                    argThat((Map<String, Object> before) -> Boolean.TRUE.equals(before.get("required"))),
                    argThat((Map<String, Object> after) -> Boolean.FALSE.equals(after.get("required")))))
                    .thenReturn(auditRequest);

            // Act: the owner stops requiring the app.
            service.stopRequiringApp(actor, ORGANIZATION_ID, stored.getId());

            // Assert: the row is stored without the flag and never deleted, with one audit row.
            assertThat(stored.isRequired()).isFalse();
            verify(devicePackageRepository).save(stored);
            verifyNoMoreInteractions(devicePackageRepository);
            verify(auditService).logInCurrentTransaction(auditRequest);
        }

        @Test
        @DisplayName("An app the organization does not require is refused without a change")
        void unknownApp_isRefused() {
            // Arrange: the organization requires no such app.
            UUID packageId = UUID.randomUUID();
            when(devicePackageValidator.ensureRequiredPackageExistsForUpdate(ORGANIZATION_ID, packageId))
                    .thenThrow(new NotFoundException(ExceptionDomainDeviceError.NOT_DEVICE_PACKAGE_FOUND));

            // Act and Assert: the refusal reaches the caller and nothing is stored or audited.
            assertThatThrownBy(() -> service.stopRequiringApp(actor, ORGANIZATION_ID, packageId))
                    .isInstanceOf(NotFoundException.class);
            verifyNoInteractions(devicePackageRepository, auditService);
        }
    }
}
