package com.korur.oba.shrine.device.validator;

// 1. Framework-level
import org.springframework.stereotype.Component;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.dojo.exception.internal.business.ConflictException;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.device.constant.DeviceBaselineConstant;
import com.korur.oba.shrine.device.constant.validator.DeviceBaselineValidatorLogConstant;
import com.korur.oba.shrine.device.entity.DeviceBaseline;
import com.korur.oba.shrine.device.exception.ExceptionDomainDeviceError;

/**
 * Purpose:
 * The rules of changing an organization's device baseline. Each refusal is a client mistake, logged before the
 * throw, and stores nothing.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-22
 * @updated 2026-12-22
 */
@Component
@RequiredArgsConstructor
public class DeviceBaselineValidator {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(DeviceBaselineValidator.class);

    private final LoggingService loggingService;

    /**
     * Purpose:
     * Refuses a change based on another version than the stored one, with 409 and the stored version.
     *
     * Bigger picture:
     * A change sends all six settings, so one made from an older copy would silently undo another owner's newer
     * change. An organization without a row is on the defaults, whose version is 0; a stored row starts at 1, so a
     * change made from the defaults after another owner stored the first row is refused as well. Called under the
     * organization's baseline lock, so the stored version cannot change before the change is written.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-22
     * @param organizationId the organization whose baseline is changed
     * @param storedBaseline the organization's row, empty while it follows the defaults
     * @param version        the version the client read
     * @throws ConflictException DEV_STA_005 if the versions differ
     */
    public void ensureVersion(UUID organizationId, Optional<DeviceBaseline> storedBaseline, long version) {
        long storedVersion = DeviceBaselineConstant.DEFAULTS_VERSION;
        if (storedBaseline.isPresent()) {
            storedVersion = storedBaseline.get().getVersion();
        }
        // The client read the stored version, so its change may go through.
        if (version == storedVersion) {
            return;
        }
        loggingService.warn(LOG_PREFIX, LogLayer.VALIDATOR, DeviceBaselineValidatorLogConstant.VERSION_OUTDATED,
                organizationId, version, storedVersion);
        Map<String, Object> errorValues = new HashMap<>();
        errorValues.put(DeviceBaselineConstant.FIELD_VERSION, storedVersion);
        throw new ConflictException(ExceptionDomainDeviceError.STA_DEVICE_BASELINE_VERSION_OUTDATED, errorValues);
    }
}
