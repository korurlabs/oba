package com.korur.oba.shrine.device.service.impl;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.AdditionalAnswers;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.Mockito;
import org.mockito.invocation.Invocation;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

// 3. Java SDK
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.connect.apple.service.AppleConnectionQueryService;
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.dojo.security.service.AESEncryptionService;
import com.korur.oba.shrine.device.entity.Device;
import com.korur.oba.shrine.device.entity.DeviceFileVaultKey;
import com.korur.oba.shrine.device.exception.ExceptionDomainDeviceError;
import com.korur.oba.shrine.device.repository.DeviceEnrollmentRepository;
import com.korur.oba.shrine.device.repository.DeviceEnrollmentRequestRepository;
import com.korur.oba.shrine.device.repository.DeviceFileVaultKeyRepository;
import com.korur.oba.shrine.device.repository.DeviceProfileRepository;
import com.korur.oba.shrine.device.repository.DeviceRepository;
import com.korur.oba.shrine.device.validator.DeviceValidator;

/**
 * Purpose:
 * Pins how a Mac's escrowed FileVault recovery key is stored: as received, wrapped again, never
 * logged, one current key per device, a rotated key kept as history, a superseded key never
 * current again, and a key the escrow pair cannot open refused.
 *
 * Bigger picture:
 * The recovery key unlocks the Mac's disk. A key stored in clear, filed under another tenant's device
 * or lost on rotation would either leak the disk or lock its user out for good.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-20
 * @updated 2026-12-22
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("Escrowing FileVault recovery keys")
class DeviceFileVaultKeyServiceImplUnitTest {

    // Stands for the CMS a Mac sends; plain words, so a leak into a log or the store is easy to spot.
    private static final String REPORTED_CMS = "recovery-key-cms-that-must-never-be-printed";
    private static final String ROTATED_CMS = "rotated-recovery-key-cms-that-must-never-be-printed";
    private static final String NEXT_ROTATED_CMS = "next-rotated-recovery-key-cms-that-must-never-be-printed";

    // The moment the key arrives.
    private static final Instant NOW = Instant.parse("2026-12-20T10:00:00Z");

    // The organization the Mac belongs to.
    private final UUID organizationId = UUID.randomUUID();

    // The Mac that escrows its key.
    private final UUID deviceId = UUID.randomUUID();

    // Answers and locks the device.
    @Mock
    private DeviceRepository deviceRepository;

    // Not read by escrow; the validator needs it.
    @Mock
    private DeviceEnrollmentRepository deviceEnrollmentRepository;

    // Not read by escrow; the validator needs it.
    @Mock
    private DeviceEnrollmentRequestRepository deviceEnrollmentRequestRepository;

    // Holds the escrowed keys.
    @Mock
    private DeviceFileVaultKeyRepository deviceFileVaultKeyRepository;

    // Answers whether a reported key opens with the organization's escrow pair.
    @Mock
    private AppleConnectionQueryService appleConnectionQueryService;

    // Takes the logs; one test checks that the key never reaches them.
    @Mock
    private LoggingService loggingService;

    // Encrypts with a fixed test key, so a test can unwrap what was stored.
    private final AESEncryptionService aesEncryptionService =
            new AESEncryptionService("unit-test-encryption-secret-0123");

    // The service under test.
    private DeviceFileVaultKeyServiceImpl service;

    /**
     * Purpose:
     * Builds the service with the real validator over the mocked repositories and a fixed clock.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     */
    @BeforeEach
    void setUp() {
        DeviceValidator deviceValidator = new DeviceValidator(deviceRepository, deviceEnrollmentRepository,
                deviceEnrollmentRequestRepository, mock(DeviceProfileRepository.class), loggingService);
        service = new DeviceFileVaultKeyServiceImpl(deviceFileVaultKeyRepository, deviceValidator,
                aesEncryptionService, appleConnectionQueryService,
                loggingService, Clock.fixed(NOW, ZoneOffset.UTC));
    }

    /**
     * Purpose:
     * Arranges a live Mac of the organization whose current key is the given one, with the store
     * returning what it is given.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param currentKey the device's current key, if it has one
     */
    private void aMacWithCurrentKey(Optional<DeviceFileVaultKey> currentKey) {
        when(deviceRepository.findByIdAndOrganizationIdForUpdate(deviceId, organizationId))
                .thenReturn(Optional.of(Device.builder().id(deviceId).organizationId(organizationId)
                        .serialNumber("C02TEST0001").build()));
        when(deviceFileVaultKeyRepository.findByDeviceIdAndOrganizationIdAndSupersededAtIsNull(deviceId,
                organizationId)).thenReturn(currentKey);
    }

    /**
     * Purpose:
     * A stored current key of the device holding the given CMS.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param cms the CMS the Mac sent earlier
     * @return the stored key
     */
    private DeviceFileVaultKey aStoredKey(String cms) {
        return DeviceFileVaultKey.builder()
                .id(UUID.randomUUID())
                .organizationId(organizationId)
                .deviceId(deviceId)
                .recoveryKeyCmsEncrypted(aesEncryptionService.encrypt(cms))
                .escrowedAt(Instant.parse("2026-12-01T10:00:00Z"))
                .build();
    }

    /**
     * Purpose:
     * Arranges the keys of the device that newer keys replaced.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-22
     * @param supersededKeys the device's superseded keys
     */
    private void aMacWithSupersededKeys(List<DeviceFileVaultKey> supersededKeys) {
        when(deviceFileVaultKeyRepository.findByDeviceIdAndOrganizationIdAndSupersededAtIsNotNull(deviceId,
                organizationId)).thenReturn(supersededKeys);
    }

    /**
     * Purpose:
     * A stored key of the device that a newer key replaced, holding the given CMS.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-22
     * @param cms the CMS the Mac sent before a rotation
     * @return the superseded key
     */
    private DeviceFileVaultKey aSupersededKey(String cms) {
        DeviceFileVaultKey supersededKey = aStoredKey(cms);
        supersededKey.setSupersededAt(Instant.parse("2026-12-10T10:00:00Z"));
        return supersededKey;
    }

    /**
     * Purpose:
     * The new key the service stored.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     * @return the key passed to save
     */
    private DeviceFileVaultKey storedNewKey() {
        ArgumentCaptor<DeviceFileVaultKey> saved = ArgumentCaptor.forClass(DeviceFileVaultKey.class);
        verify(deviceFileVaultKeyRepository).save(saved.capture());
        return saved.getValue();
    }

    /**
     * Purpose:
     * Escrowing the key a Mac of the organization reported.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-22
     */
    @Nested
    @DisplayName("Escrowing a reported recovery key")
    class Escrow {

        /**
         * Purpose:
         * A Mac's first key is stored as its current key, as received and wrapped again.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-20
         * @updated 2026-12-20
         */
        @Test
        @DisplayName("A first key is stored current, wrapped, and unwraps to the CMS the Mac sent")
        void firstKey_isStoredCurrentAndWrapped() {
            // Arrange: the Mac has no key yet.
            aMacWithCurrentKey(Optional.empty());
            when(deviceFileVaultKeyRepository.save(any(DeviceFileVaultKey.class)))
                    .thenAnswer(AdditionalAnswers.returnsFirstArg());
            when(appleConnectionQueryService.canOpenFileVaultRecoveryKey(organizationId, REPORTED_CMS))
                    .thenReturn(true);

            // Act: the Mac reports its key.
            service.escrow(organizationId, deviceId, REPORTED_CMS);

            // Assert
            DeviceFileVaultKey stored = storedNewKey();
            // It is the current key of this device and organization, escrowed now.
            assertThat(stored.getOrganizationId()).isEqualTo(organizationId);
            assertThat(stored.getDeviceId()).isEqualTo(deviceId);
            assertThat(stored.getEscrowedAt()).isEqualTo(NOW);
            assertThat(stored.getSupersededAt()).isNull();
            // The stored value is not the CMS, and unwraps to exactly what the Mac sent.
            assertThat(stored.getRecoveryKeyCmsEncrypted()).doesNotContain(REPORTED_CMS);
            assertThat(aesEncryptionService.decrypt(stored.getRecoveryKeyCmsEncrypted())).isEqualTo(REPORTED_CMS);
            // Nothing was superseded.
            verify(deviceFileVaultKeyRepository, never()).saveAndFlush(any(DeviceFileVaultKey.class));
        }

        /**
         * Purpose:
         * A rotated key replaces the current one, which is kept with its superseded time.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-20
         * @updated 2026-12-20
         */
        @Test
        @DisplayName("A rotated key becomes current and the previous key is kept, superseded first")
        void rotatedKey_supersedesAndKeepsThePreviousKey() {
            // Arrange: the Mac escrowed a key before.
            DeviceFileVaultKey previousKey = aStoredKey(REPORTED_CMS);
            aMacWithCurrentKey(Optional.of(previousKey));
            when(deviceFileVaultKeyRepository.save(any(DeviceFileVaultKey.class)))
                    .thenAnswer(AdditionalAnswers.returnsFirstArg());
            when(appleConnectionQueryService.canOpenFileVaultRecoveryKey(organizationId, ROTATED_CMS))
                    .thenReturn(true);

            // Act: the Mac reports a rotated key.
            service.escrow(organizationId, deviceId, ROTATED_CMS);

            // Assert
            // The previous key is superseded now and written before the new key, never deleted.
            assertThat(previousKey.getSupersededAt()).isEqualTo(NOW);
            InOrder order = inOrder(deviceFileVaultKeyRepository);
            order.verify(deviceFileVaultKeyRepository).saveAndFlush(previousKey);
            order.verify(deviceFileVaultKeyRepository).save(any(DeviceFileVaultKey.class));
            verify(deviceFileVaultKeyRepository, never()).delete(any(DeviceFileVaultKey.class));
            // The new key is current and holds the rotated CMS.
            DeviceFileVaultKey stored = storedNewKey();
            assertThat(stored.getSupersededAt()).isNull();
            assertThat(aesEncryptionService.decrypt(stored.getRecoveryKeyCmsEncrypted())).isEqualTo(ROTATED_CMS);
        }

        /**
         * Purpose:
         * A Mac reports its key at every security check, so the same key stores nothing while it still counts
         * and needs no read of the device's superseded keys.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-20
         * @updated 2026-12-22
         */
        @Test
        @DisplayName("The same key reported again while it counts stores nothing and reads no superseded keys")
        void sameKeyReportedAgain_storesNothing() {
            // Arrange: the Mac escrowed this key under its latest enrollment chain.
            DeviceFileVaultKey currentKey = aStoredKey(REPORTED_CMS);
            aMacWithCurrentKey(Optional.of(currentKey));
            when(deviceFileVaultKeyRepository.findDevicesWithUsableKey(organizationId, List.of(deviceId)))
                    .thenReturn(List.of(deviceId));

            // Act: the Mac reports the same key.
            service.escrow(organizationId, deviceId, REPORTED_CMS);

            // Assert: the current key stays current, nothing is written and the history is not read.
            verifyNoInteractions(appleConnectionQueryService);
            assertThat(currentKey.getSupersededAt()).isNull();
            verify(deviceFileVaultKeyRepository, never()).save(any(DeviceFileVaultKey.class));
            verify(deviceFileVaultKeyRepository, never()).saveAndFlush(any(DeviceFileVaultKey.class));
            verify(deviceFileVaultKeyRepository, never())
                    .findByDeviceIdAndOrganizationIdAndSupersededAtIsNotNull(deviceId, organizationId);
        }

        /**
         * Purpose:
         * A Mac enrolled anew that still reports its old key gets it back: the key is stored again, so it
         * counts under the new enrollment.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-22
         * @updated 2026-12-22
         */
        @Test
        @DisplayName("The current key reported again after a fresh enrollment is stored again")
        void staleKeyReportedAgain_isStoredAgain() {
            // Arrange: the current key predates the Mac's latest enrollment chain, so it does not count.
            DeviceFileVaultKey staleKey = aStoredKey(REPORTED_CMS);
            aMacWithCurrentKey(Optional.of(staleKey));
            when(deviceFileVaultKeyRepository.findDevicesWithUsableKey(organizationId, List.of(deviceId)))
                    .thenReturn(List.of());
            when(deviceFileVaultKeyRepository.save(any(DeviceFileVaultKey.class)))
                    .thenAnswer(AdditionalAnswers.returnsFirstArg());
            when(appleConnectionQueryService.canOpenFileVaultRecoveryKey(organizationId, REPORTED_CMS))
                    .thenReturn(true);

            // Act: the Mac reports the same key.
            service.escrow(organizationId, deviceId, REPORTED_CMS);

            // Assert: the old row is superseded and the same CMS is current again, escrowed now.
            assertThat(staleKey.getSupersededAt()).isEqualTo(NOW);
            DeviceFileVaultKey stored = storedNewKey();
            assertThat(stored.getEscrowedAt()).isEqualTo(NOW);
            assertThat(aesEncryptionService.decrypt(stored.getRecoveryKeyCmsEncrypted())).isEqualTo(REPORTED_CMS);
        }

        /**
         * Purpose:
         * A Mac enrolled anew twice that still reports the same key gets it back both times: the row superseded by
         * the first re-store holds the same CMS, and that must not make the key read as a pre-rotation key.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-22
         * @updated 2026-12-22
         */
        @Test
        @DisplayName("The same key after a second fresh enrollment is stored again, though a superseded row holds it")
        void staleKeyAfterSecondFreshEnrollment_isStoredAgain() {
            // Arrange: the key was escrowed before the first fresh enrollment, so it does not count.
            DeviceFileVaultKey firstRow = aStoredKey(REPORTED_CMS);
            aMacWithCurrentKey(Optional.of(firstRow));
            when(deviceFileVaultKeyRepository.findDevicesWithUsableKey(organizationId, List.of(deviceId)))
                    .thenReturn(List.of());
            when(deviceFileVaultKeyRepository.save(any(DeviceFileVaultKey.class)))
                    .thenAnswer(AdditionalAnswers.returnsFirstArg());
            when(appleConnectionQueryService.canOpenFileVaultRecoveryKey(organizationId, REPORTED_CMS))
                    .thenReturn(true);
            // The history holds the first row once it is superseded; lenient, because the fixed service never reads
            // it for an unchanged key.
            Mockito.lenient().when(deviceFileVaultKeyRepository
                    .findByDeviceIdAndOrganizationIdAndSupersededAtIsNotNull(deviceId, organizationId))
                    .thenReturn(List.of(firstRow));

            // Act: the Mac reports the same key after the first fresh enrollment.
            service.escrow(organizationId, deviceId, REPORTED_CMS);
            DeviceFileVaultKey secondRow = storedNewKey();
            // Arrange: the re-stored row is current, and a second fresh enrollment makes it stale too.
            aMacWithCurrentKey(Optional.of(secondRow));
            // Act: the Mac reports the same key after the second fresh enrollment.
            service.escrow(organizationId, deviceId, REPORTED_CMS);

            // Assert: both earlier rows are superseded and a third row holds the same CMS as the current key.
            ArgumentCaptor<DeviceFileVaultKey> saved = ArgumentCaptor.forClass(DeviceFileVaultKey.class);
            verify(deviceFileVaultKeyRepository, Mockito.times(2)).save(saved.capture());
            DeviceFileVaultKey thirdRow = saved.getAllValues().get(1);
            assertThat(firstRow.getSupersededAt()).isEqualTo(NOW);
            assertThat(secondRow.getSupersededAt()).isEqualTo(NOW);
            assertThat(thirdRow.getSupersededAt()).isNull();
            assertThat(aesEncryptionService.decrypt(thirdRow.getRecoveryKeyCmsEncrypted())).isEqualTo(REPORTED_CMS);
        }

        /**
         * Purpose:
         * The device row is locked before the current key is read, so two reports of one Mac never
         * both become its current key.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-20
         * @updated 2026-12-20
         */
        @Test
        @DisplayName("The device is locked before its current key is read")
        void device_isLockedBeforeItsCurrentKeyIsRead() {
            // Arrange: the Mac has no key yet.
            aMacWithCurrentKey(Optional.empty());
            when(deviceFileVaultKeyRepository.save(any(DeviceFileVaultKey.class)))
                    .thenAnswer(AdditionalAnswers.returnsFirstArg());
            when(appleConnectionQueryService.canOpenFileVaultRecoveryKey(organizationId, REPORTED_CMS))
                    .thenReturn(true);

            // Act: the Mac reports its key.
            service.escrow(organizationId, deviceId, REPORTED_CMS);

            // Assert: the lock came first, then the key read.
            InOrder order = inOrder(deviceRepository, deviceFileVaultKeyRepository);
            order.verify(deviceRepository).findByIdAndOrganizationIdForUpdate(deviceId, organizationId);
            order.verify(deviceFileVaultKeyRepository).findByDeviceIdAndOrganizationIdAndSupersededAtIsNull(deviceId,
                    organizationId);
        }

        /**
         * Purpose:
         * A device of another organization reads as missing, so no key is filed under it.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-20
         * @updated 2026-12-20
         */
        @Test
        @DisplayName("A device of another organization is refused as not found and nothing is stored")
        void deviceOfAnotherOrganization_isRefusedAsNotFound() {
            // Arrange: the organization has no device with the id.
            when(deviceRepository.findByIdAndOrganizationIdForUpdate(deviceId, organizationId))
                    .thenReturn(Optional.empty());

            // Act and Assert: escrow is refused as a missing device.
            assertThatThrownBy(() -> service.escrow(organizationId, deviceId, REPORTED_CMS))
                    .isInstanceOf(NotFoundException.class)
                    .hasFieldOrPropertyWithValue("errorCode", ExceptionDomainDeviceError.NOT_DEVICE_FOUND.getCode());
            // Assert: no key was read or stored.
            verifyNoInteractions(deviceFileVaultKeyRepository);
        }

        /**
         * Purpose:
         * The recovery key never reaches a log line, not even encrypted.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-20
         * @updated 2026-12-20
         */
        @Test
        @DisplayName("Neither the reported nor the stored key reaches a log line")
        void key_isNeverLogged() {
            // Arrange: the Mac escrowed a key before.
            DeviceFileVaultKey previousKey = aStoredKey(REPORTED_CMS);
            aMacWithCurrentKey(Optional.of(previousKey));
            when(deviceFileVaultKeyRepository.save(any(DeviceFileVaultKey.class)))
                    .thenAnswer(AdditionalAnswers.returnsFirstArg());
            when(appleConnectionQueryService.canOpenFileVaultRecoveryKey(organizationId, ROTATED_CMS))
                    .thenReturn(true);

            // Act: the Mac reports a rotated key.
            service.escrow(organizationId, deviceId, ROTATED_CMS);

            // Assert: no argument of any log call holds either CMS or a stored value.
            String storedValue = storedNewKey().getRecoveryKeyCmsEncrypted();
            List<String> loggedArguments = loggedArguments();
            assertThat(loggedArguments).isNotEmpty();
            for (String loggedArgument : loggedArguments) {
                assertThat(loggedArgument).doesNotContain("must-never-be-printed")
                        .doesNotContain(storedValue)
                        .doesNotContain(previousKey.getRecoveryKeyCmsEncrypted());
            }
        }

        /**
         * Purpose:
         * The pre-rotation key reported again stores nothing and the rotated key stays current.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-22
         * @updated 2026-12-22
         */
        @Test
        @DisplayName("A superseded key reported again is ignored and the rotated key stays current")
        void supersededKeyReportedAgain_isIgnored() {
            // Arrange: the Mac rotated away from its first key.
            DeviceFileVaultKey rotatedKey = aStoredKey(ROTATED_CMS);
            aMacWithCurrentKey(Optional.of(rotatedKey));
            aMacWithSupersededKeys(List.of(aSupersededKey(REPORTED_CMS)));

            // Act: a late security check still carries the first key.
            service.escrow(organizationId, deviceId, REPORTED_CMS);

            // Assert: the rotated key stays current and nothing is written.
            verifyNoInteractions(appleConnectionQueryService);
            assertThat(rotatedKey.getSupersededAt()).isNull();
            verify(deviceFileVaultKeyRepository, never()).save(any(DeviceFileVaultKey.class));
            verify(deviceFileVaultKeyRepository, never()).saveAndFlush(any(DeviceFileVaultKey.class));
        }

        /**
         * Purpose:
         * A key the device never had still supersedes the current key when the device has history.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-22
         * @updated 2026-12-22
         */
        @Test
        @DisplayName("A new key still supersedes the current key when the device has superseded keys")
        void newKey_stillSupersedesTheCurrentKey() {
            // Arrange: the Mac rotated once before.
            DeviceFileVaultKey rotatedKey = aStoredKey(ROTATED_CMS);
            aMacWithCurrentKey(Optional.of(rotatedKey));
            aMacWithSupersededKeys(List.of(aSupersededKey(REPORTED_CMS)));
            when(deviceFileVaultKeyRepository.save(any(DeviceFileVaultKey.class)))
                    .thenAnswer(AdditionalAnswers.returnsFirstArg());
            when(appleConnectionQueryService.canOpenFileVaultRecoveryKey(organizationId, NEXT_ROTATED_CMS))
                    .thenReturn(true);

            // Act: the Mac reports a key from a second rotation.
            service.escrow(organizationId, deviceId, NEXT_ROTATED_CMS);

            // Assert: the rotated key is superseded and the new key is current.
            assertThat(rotatedKey.getSupersededAt()).isEqualTo(NOW);
            verify(deviceFileVaultKeyRepository).saveAndFlush(rotatedKey);
            DeviceFileVaultKey stored = storedNewKey();
            assertThat(stored.getSupersededAt()).isNull();
            assertThat(aesEncryptionService.decrypt(stored.getRecoveryKeyCmsEncrypted()))
                    .isEqualTo(NEXT_ROTATED_CMS);
        }

        /**
         * Purpose:
         * A changed key the escrow pair cannot open leaves the current key current.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-22
         * @updated 2026-12-22
         */
        @Test
        @DisplayName("A changed key the escrow pair cannot open is refused and the current key stays current")
        void changedKeyThatDoesNotOpen_keepsTheCurrentKey() {
            // Arrange: the Mac escrowed a key before and now reports one made for another server's certificate.
            DeviceFileVaultKey currentKey = aStoredKey(REPORTED_CMS);
            aMacWithCurrentKey(Optional.of(currentKey));
            when(appleConnectionQueryService.canOpenFileVaultRecoveryKey(organizationId, ROTATED_CMS))
                    .thenReturn(false);

            // Act: the Mac reports the other key.
            service.escrow(organizationId, deviceId, ROTATED_CMS);

            // Assert: the current key is not superseded and nothing is written.
            assertThat(currentKey.getSupersededAt()).isNull();
            verify(deviceFileVaultKeyRepository, never()).save(any(DeviceFileVaultKey.class));
            verify(deviceFileVaultKeyRepository, never()).saveAndFlush(any(DeviceFileVaultKey.class));
        }

        /**
         * Purpose:
         * A first key the escrow pair cannot open is not stored.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-22
         * @updated 2026-12-22
         */
        @Test
        @DisplayName("A first key the escrow pair cannot open is not stored")
        void firstKeyThatDoesNotOpen_isNotStored() {
            // Arrange: the Mac has no key yet and reports one made for another server's certificate.
            aMacWithCurrentKey(Optional.empty());
            when(appleConnectionQueryService.canOpenFileVaultRecoveryKey(organizationId, REPORTED_CMS))
                    .thenReturn(false);

            // Act: the Mac reports its key.
            service.escrow(organizationId, deviceId, REPORTED_CMS);

            // Assert: nothing is written, so no key that could never be revealed counts as escrowed.
            verify(deviceFileVaultKeyRepository, never()).save(any(DeviceFileVaultKey.class));
        }
    }

    /**
     * Purpose:
     * Every argument passed to the logging service, as text.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     * @return the arguments of every log call, the message constant included
     */
    private List<String> loggedArguments() {
        List<String> loggedArguments = new ArrayList<>();
        // Look at every call made to the logging service.
        for (Invocation invocation : Mockito.mockingDetails(loggingService).getInvocations()) {
            // Keep each argument, flattening the varargs the service receives.
            for (Object argument : invocation.getArguments()) {
                loggedArguments.add(String.valueOf(argument));
            }
        }
        return loggedArguments;
    }
}
