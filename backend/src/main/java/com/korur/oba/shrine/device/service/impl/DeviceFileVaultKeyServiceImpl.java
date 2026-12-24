package com.korur.oba.shrine.device.service.impl;

// 1. Framework-level
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.connect.apple.service.AppleConnectionQueryService;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.dojo.security.service.AESEncryptionService;
import com.korur.oba.shrine.device.constant.service.DeviceFileVaultKeyServiceLogConstant;
import com.korur.oba.shrine.device.entity.DeviceFileVaultKey;
import com.korur.oba.shrine.device.repository.DeviceFileVaultKeyRepository;
import com.korur.oba.shrine.device.service.DeviceFileVaultKeyService;
import com.korur.oba.shrine.device.validator.DeviceValidator;

/**
 * Purpose:
 * Stores the FileVault recovery keys the organization's Macs escrow; see
 * {@link DeviceFileVaultKeyService}. A changed key, or the current key reported again after it stopped
 * counting because the Mac enrolled anew, becomes the current one under the device-row lock and the previous
 * row is kept as history; a key a rotation superseded never becomes current again.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-20
 * @updated 2026-12-22
 */
@Service
@RequiredArgsConstructor
public class DeviceFileVaultKeyServiceImpl implements DeviceFileVaultKeyService {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(DeviceFileVaultKeyServiceImpl.class);

    private final DeviceFileVaultKeyRepository deviceFileVaultKeyRepository;
    private final DeviceValidator deviceValidator;
    private final AESEncryptionService aesEncryptionService;
    private final AppleConnectionQueryService appleConnectionQueryService;
    private final LoggingService loggingService;
    private final Clock clock;

    @Override
    @Transactional
    public void escrow(UUID organizationId, UUID deviceId, String recoveryKeyCms) {
        // Record what was asked; the key is never logged.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE,
                DeviceFileVaultKeyServiceLogConstant.RECOVERY_KEY_ESCROWING, deviceId);
        // Lock the device first, so two reports of one Mac never both become its current key.
        deviceValidator.ensureDeviceExistsForUpdate(organizationId, deviceId);
        // The key the Mac escrowed before, if it has one.
        Optional<DeviceFileVaultKey> currentKey = deviceFileVaultKeyRepository
                .findByDeviceIdAndOrganizationIdAndSupersededAtIsNull(deviceId, organizationId);
        // The Mac reports its key at every security check; a different key is a candidate to store.
        boolean recoveryKeyChanged = isRecoveryKeyChanged(currentKey, recoveryKeyCms);
        // An unchanged key is stored only when it no longer counts, after the Mac enrolled anew: stored again, it
        // counts under the new enrollment, as the Mac still holds it and its disk was not encrypted again since.
        boolean recoveryKeyToStore = isRecoveryKeyToStore(recoveryKeyChanged, organizationId, deviceId);
        // A late report of a key the Mac had before a rotation must not replace the rotated key. Only a changed key
        // can be one: the current key reported again may also sit in a superseded row after an earlier re-store.
        boolean supersededKeyReported = isSupersededKeyReported(recoveryKeyChanged, organizationId, deviceId,
                recoveryKeyCms);
        // Only a key the organization's escrow pair opens can ever be revealed, so no other key replaces it.
        boolean recoveryKeyOpens = isNewRecoveryKeyOpenable(recoveryKeyToStore, supersededKeyReported,
                organizationId, deviceId, recoveryKeyCms);
        // A new key that opens becomes the current one, and the previous key is kept as history.
        storeChangedRecoveryKey(recoveryKeyToStore, supersededKeyReported, recoveryKeyOpens, currentKey,
                organizationId, deviceId, recoveryKeyCms);
    }

    /**
     * Purpose:
     * Answers whether the reported key differs from the device's current key.
     *
     * Bigger picture:
     * Only the storage wrapping of the current key is removed for the comparison; the recovery key
     * inside stays encrypted to the escrow certificate, so this never sees the key itself. The bytes
     * are compared in constant time.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param currentKey     the device's current key, if it has one
     * @param recoveryKeyCms the CMS the Mac reported
     * @return true when the device has no key yet or the reported CMS differs from the stored one
     */
    private boolean isRecoveryKeyChanged(Optional<DeviceFileVaultKey> currentKey, String recoveryKeyCms) {
        // A Mac escrowing its first key always has a new key.
        if (currentKey.isEmpty()) {
            return true;
        }
        // Compare the reported CMS with the stored one, as received from the Mac.
        String storedCms = aesEncryptionService.decrypt(currentKey.get().getRecoveryKeyCmsEncrypted());
        boolean sameCms = MessageDigest.isEqual(storedCms.getBytes(StandardCharsets.UTF_8),
                recoveryKeyCms.getBytes(StandardCharsets.UTF_8));
        return !sameCms;
    }

    /**
     * Purpose:
     * Answers whether the reported key is to be stored: a changed key always is, and so is the current key
     * reported again unchanged when it was escrowed before the Mac's latest enrollment chain began, since it
     * does not count until it is stored again.
     *
     * Bigger picture:
     * The device page, the device rules and the reveal judge a key by the same query, so a Mac enrolled anew
     * that still reports its old key gets it back as soon as it reports it.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-22
     * @param recoveryKeyChanged whether the reported key differs from the current one
     * @param organizationId     the organization that manages the Mac
     * @param deviceId           the device ID
     * @return true when the reported key changed, or is the current one and it does not count
     */
    private boolean isRecoveryKeyToStore(boolean recoveryKeyChanged, UUID organizationId, UUID deviceId) {
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE,
                DeviceFileVaultKeyServiceLogConstant.CURRENT_KEY_STALE_CHECKING, deviceId);
        boolean recoveryKeyToStore = true;
        // A changed key is stored anyway, so only an unchanged one needs the check: it is stored again when it
        // does not count under the Mac's latest enrollment chain.
        if (!recoveryKeyChanged) {
            recoveryKeyToStore = !deviceFileVaultKeyRepository.findDevicesWithUsableKey(organizationId,
                    List.of(deviceId)).contains(deviceId);
        }
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE,
                DeviceFileVaultKeyServiceLogConstant.CURRENT_KEY_STALE_CHECKED, deviceId, recoveryKeyToStore);
        return recoveryKeyToStore;
    }

    /**
     * Purpose:
     * Answers whether a changed key is one the device escrowed before and a newer key replaced.
     *
     * Bigger picture:
     * After a rotation the Mac may still send its pre-rotation key; taken as new, it would supersede
     * the rotated key. Compared like the current key: storage wrapping removed, constant time. The current key
     * reported again is never checked: once stored again after a fresh enrollment, its earlier row is superseded
     * with the same CMS, and a match there would ignore the key for good.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-22
     * @param recoveryKeyChanged whether the reported key differs from the current one
     * @param organizationId     the organization that manages the Mac
     * @param deviceId           the device ID
     * @param recoveryKeyCms     the CMS the Mac reported
     * @return true when the reported CMS equals one of the device's superseded keys
     */
    private boolean isSupersededKeyReported(boolean recoveryKeyChanged, UUID organizationId, UUID deviceId,
            String recoveryKeyCms) {
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE,
                DeviceFileVaultKeyServiceLogConstant.SUPERSEDED_KEY_CHECKING, deviceId);
        boolean supersededKeyReported = false;
        // The current key reported again is no superseded key, and needs no history read.
        if (recoveryKeyChanged) {
            byte[] reportedCms = recoveryKeyCms.getBytes(StandardCharsets.UTF_8);
            List<DeviceFileVaultKey> supersededKeys = deviceFileVaultKeyRepository
                    .findByDeviceIdAndOrganizationIdAndSupersededAtIsNotNull(deviceId, organizationId);
            // Compare the reported CMS with every key the device had before, as received from the Mac.
            for (DeviceFileVaultKey supersededKey : supersededKeys) {
                String storedCms = aesEncryptionService.decrypt(supersededKey.getRecoveryKeyCmsEncrypted());
                // One match is enough to know the Mac sent a key it had before, so the rest are not compared.
                if (MessageDigest.isEqual(storedCms.getBytes(StandardCharsets.UTF_8), reportedCms)) {
                    supersededKeyReported = true;
                    break;
                }
            }
        }
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE,
                DeviceFileVaultKeyServiceLogConstant.SUPERSEDED_KEY_CHECKED, deviceId, supersededKeyReported);
        return supersededKeyReported;
    }

    /**
     * Purpose:
     * Answers whether a new key opens with the organization's escrow pair and holds a key a reveal shows.
     *
     * Bigger picture:
     * A Mac that escrowed its key to another server's certificate before it enrolled reports a key Ulak can
     * never open; storing it would replace a key that opens with one that does not. The opened key is
     * dropped at once. A superseded key is not stored, so it is not opened. The current key is opened again
     * only when it is to be stored again after the Mac enrolled anew; at every other security report it was
     * checked when it arrived and stays as it is.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-22
     * @param recoveryKeyChanged    whether the reported key differs from the current one, or is the current
     *                              key reported again after the Mac enrolled anew
     * @param supersededKeyReported whether the reported key is one a newer key already replaced
     * @param organizationId        the organization that manages the Mac
     * @param deviceId              the device ID
     * @param recoveryKeyCms        the CMS the Mac reported
     * @return true when the key is new and opens with the escrow pair to a well-formed key
     */
    private boolean isNewRecoveryKeyOpenable(boolean recoveryKeyChanged, boolean supersededKeyReported,
            UUID organizationId, UUID deviceId, String recoveryKeyCms) {
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE,
                DeviceFileVaultKeyServiceLogConstant.RECOVERY_KEY_OPENING_CHECKING, deviceId);
        boolean recoveryKeyOpens = false;
        // A key that is not to be stored, the counting current one or a superseded one, needs no check.
        if (recoveryKeyChanged && !supersededKeyReported) {
            recoveryKeyOpens = appleConnectionQueryService.canOpenFileVaultRecoveryKey(organizationId,
                    recoveryKeyCms);
        }
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE,
                DeviceFileVaultKeyServiceLogConstant.RECOVERY_KEY_OPENING_CHECKED, deviceId, recoveryKeyOpens);
        return recoveryKeyOpens;
    }

    /**
     * Purpose:
     * Stores the reported key as the device's current key and marks the previous key superseded.
     *
     * Bigger picture:
     * The previous key is written first, because one device may have only one current key at a time
     * and the database holds that rule. The new CMS is stored only wrapped with the application
     * encryption key. A key the device had before a rotation is ignored, and so is a key the escrow pair
     * cannot open, which is logged as a warning so the Mac can be looked at.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-22
     * @param recoveryKeyChanged    whether the reported key differs from the current one, or is the current
     *                              key reported again after the Mac enrolled anew
     * @param supersededKeyReported whether the reported key is one a newer key already replaced
     * @param recoveryKeyOpens      whether a new key opens with the organization's escrow pair
     * @param currentKey            the device's current key, if it has one
     * @param organizationId        the organization that manages the Mac
     * @param deviceId              the device ID
     * @param recoveryKeyCms        the CMS the Mac reported
     */
    private void storeChangedRecoveryKey(boolean recoveryKeyChanged, boolean supersededKeyReported,
            boolean recoveryKeyOpens, Optional<DeviceFileVaultKey> currentKey, UUID organizationId, UUID deviceId,
            String recoveryKeyCms) {
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DeviceFileVaultKeyServiceLogConstant.RECOVERY_KEY_STORING,
                deviceId, recoveryKeyChanged);
        // The current key reported again while it still counts changes nothing.
        if (!recoveryKeyChanged) {
            loggingService.observe(LOG_PREFIX, LogLayer.SERVICE,
                    DeviceFileVaultKeyServiceLogConstant.RECOVERY_KEY_UNCHANGED, deviceId, currentKey.get().getId());
            return;
        }
        // A key the Mac had before a rotation changes nothing; the rotated key stays current.
        if (supersededKeyReported) {
            loggingService.info(LOG_PREFIX, LogLayer.SERVICE,
                    DeviceFileVaultKeyServiceLogConstant.SUPERSEDED_RECOVERY_KEY_IGNORED, deviceId);
            return;
        }
        // A key Ulak could never reveal changes nothing; the key it holds stays current.
        if (!recoveryKeyOpens) {
            loggingService.warn(LOG_PREFIX, LogLayer.SERVICE,
                    DeviceFileVaultKeyServiceLogConstant.RECOVERY_KEY_NOT_OPENABLE, deviceId);
            return;
        }
        Instant escrowedAt = Instant.now(clock);
        // The previous key stops being current but stays as history.
        UUID supersededKeyId = null;
        if (currentKey.isPresent()) {
            DeviceFileVaultKey previousKey = currentKey.get();
            previousKey.setSupersededAt(escrowedAt);
            deviceFileVaultKeyRepository.saveAndFlush(previousKey);
            supersededKeyId = previousKey.getId();
        }
        // The new key is stored as received, wrapped again for storage.
        DeviceFileVaultKey escrowedKey = deviceFileVaultKeyRepository.save(DeviceFileVaultKey.builder()
                .organizationId(organizationId)
                .deviceId(deviceId)
                .recoveryKeyCmsEncrypted(aesEncryptionService.encrypt(recoveryKeyCms))
                .escrowedAt(escrowedAt)
                .build());
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, DeviceFileVaultKeyServiceLogConstant.RECOVERY_KEY_ESCROWED,
                deviceId, escrowedKey.getId(), supersededKeyId);
    }
}
