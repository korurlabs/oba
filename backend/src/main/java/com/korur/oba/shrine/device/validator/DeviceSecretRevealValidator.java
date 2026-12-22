package com.korur.oba.shrine.device.validator;

// 1. Framework-level
import org.springframework.stereotype.Component;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.List;
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.connect.apple.constant.FileVaultEscrowConstant;
import com.korur.oba.connect.apple.exception.ExceptionDomainAppleError;
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.dojo.exception.internal.business.TooManyRequestsException;
import com.korur.oba.dojo.exception.internal.infrastructure.InternalServerErrorException;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.device.constant.DeviceSecretRevealConstant;
import com.korur.oba.shrine.device.constant.validator.DeviceSecretRevealValidatorLogConstant;
import com.korur.oba.shrine.device.entity.DeviceFileVaultKey;
import com.korur.oba.shrine.device.exception.ExceptionDomainDeviceError;
import com.korur.oba.shrine.device.repository.DeviceFileVaultKeyRepository;

/**
 * Purpose:
 * The rules of revealing a Mac's secret: the organization has reveal budget left, the secret
 * exists, and the opened secret has its expected form. Each refusal is logged before the throw and
 * returns no secret.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-20
 * @updated 2026-12-22
 */
@Component
@RequiredArgsConstructor
public class DeviceSecretRevealValidator {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(DeviceSecretRevealValidator.class);

    private final DeviceFileVaultKeyRepository deviceFileVaultKeyRepository;
    private final LoggingService loggingService;

    /**
     * Ensures the organization revealed fewer secrets in the budget window than the budget allows.
     *
     * @param revealsInWindow the organization's reveals of every kind in the window, counted under the
     *                        reveal lock
     * @throws TooManyRequestsException GEN_API_004 when the budget is spent
     */
    public void ensureRevealBudgetLeft(long revealsInWindow) {
        if (revealsInWindow < DeviceSecretRevealConstant.REVEALS_PER_WINDOW) {
            return;
        }
        loggingService.info(LOG_PREFIX, LogLayer.VALIDATOR, DeviceSecretRevealValidatorLogConstant.REVEAL_BUDGET_SPENT,
                revealsInWindow, DeviceSecretRevealConstant.REVEALS_PER_WINDOW);
        throw new TooManyRequestsException();
    }

    /**
     * Returns the device's current escrowed FileVault key, or refuses with 404. A key escrowed before the
     * Mac's latest enrollment chain began counts as missing, whatever that enrollment's status now: the Mac
     * enrolled anew, maybe after a wipe, so the key may no longer unlock its disk, and the device page flags it
     * by the same rule. A Mac that checked out keeps the key escrowed under its last enrollment.
     *
     * @param organizationId the organization of the request
     * @param deviceId       the device ID
     * @return the current key, still encrypted
     * @throws NotFoundException DEV_NOT_003 when the device has no escrowed key that counts in the organization
     */
    public DeviceFileVaultKey ensureFileVaultKeyEscrowed(UUID organizationId, UUID deviceId) {
        // The key the Mac escrowed last, if any.
        Optional<DeviceFileVaultKey> currentKey = deviceFileVaultKeyRepository
                .findByDeviceIdAndOrganizationIdAndSupersededAtIsNull(deviceId, organizationId);
        // Only a key escrowed under the Mac's latest enrollment chain can be revealed.
        boolean keyCounts = isCurrentKeyUsable(currentKey.isPresent(), organizationId, deviceId);
        if (keyCounts) {
            return currentKey.get();
        }
        loggingService.info(LOG_PREFIX, LogLayer.VALIDATOR,
                DeviceSecretRevealValidatorLogConstant.FILEVAULT_KEY_NOT_ESCROWED, deviceId, currentKey.isPresent());
        throw new NotFoundException(ExceptionDomainDeviceError.NOT_FILEVAULT_KEY_FOUND);
    }

    /**
     * Ensures an opened recovery key is in the form the user types at the Mac, so an envelope that
     * opened to something else is never shown, audited or counted as a reveal.
     *
     * @param recoveryKey    the opened recovery key; never logged
     * @param deviceId       the device ID
     * @param fileVaultKeyId the ID of the escrowed key row the text was opened from
     * @throws InternalServerErrorException APL_INT_001 when the text is not a recovery key
     */
    public void ensureRecoveryKeyFormat(String recoveryKey, UUID deviceId, UUID fileVaultKeyId) {
        if (FileVaultEscrowConstant.RECOVERY_KEY_FORMAT.matcher(recoveryKey).matches()) {
            return;
        }
        loggingService.error(LOG_PREFIX, LogLayer.VALIDATOR,
                DeviceSecretRevealValidatorLogConstant.RECOVERY_KEY_MALFORMED, deviceId, fileVaultKeyId);
        throw new InternalServerErrorException(ExceptionDomainAppleError.INT_APPLE_STORED_CREDENTIAL_UNREADABLE);
    }

    /**
     * Answers whether the device's current key counts. Without a current key there is nothing to count, so the
     * enrollment chain is read only for a device that has one.
     */
    private boolean isCurrentKeyUsable(boolean currentKeyEscrowed, UUID organizationId, UUID deviceId) {
        loggingService.observe(LOG_PREFIX, LogLayer.VALIDATOR,
                DeviceSecretRevealValidatorLogConstant.CURRENT_KEY_USABLE_CHECKING, deviceId);
        boolean currentKeyUsable = false;
        // A device without a current key has none that counts; otherwise the key counts unless the Mac enrolled
        // anew after it was escrowed.
        if (currentKeyEscrowed) {
            currentKeyUsable = deviceFileVaultKeyRepository.findDevicesWithUsableKey(organizationId,
                    List.of(deviceId)).contains(deviceId);
        }
        loggingService.observe(LOG_PREFIX, LogLayer.VALIDATOR,
                DeviceSecretRevealValidatorLogConstant.CURRENT_KEY_USABLE_CHECKED, deviceId, currentKeyUsable);
        return currentKeyUsable;
    }
}
