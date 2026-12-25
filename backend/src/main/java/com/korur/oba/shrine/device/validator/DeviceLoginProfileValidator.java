package com.korur.oba.shrine.device.validator;

// 1. Framework-level
import org.springframework.stereotype.Component;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.dojo.exception.internal.infrastructure.InternalServerErrorException;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.device.constant.validator.DeviceLoginProfileValidatorLogConstant;
import com.korur.oba.shrine.device.entity.DeviceLoginProfile;
import com.korur.oba.shrine.device.exception.ExceptionDomainDeviceError;
import com.korur.oba.shrine.device.repository.DeviceLoginProfileRepository;

/**
 * Purpose:
 * Checks the login profile row of a Mac before its profile is queued.
 *
 * Bigger picture:
 * A Mac is claimed before the login server is asked for its token, so the claim row is what keeps two runs from
 * sending one Mac two tokens. A profile queued without it would break that promise.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-25
 * @updated 2026-12-25
 */
@Component
@RequiredArgsConstructor
public class DeviceLoginProfileValidator {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(DeviceLoginProfileValidator.class);

    private final DeviceLoginProfileRepository deviceLoginProfileRepository;
    private final LoggingService loggingService;

    /**
     * Purpose:
     * Ensures the Mac of the organization was claimed for its login profile and returns its row.
     *
     * Bigger picture:
     * Only the delivery calls this, after it claimed the Mac, so a refusal is a fault of the server and not of a
     * person. It stops the profile before it is signed or queued.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-25
     * @updated 2026-12-25
     * @param organizationId the organization that manages the Mac
     * @param deviceId       the device ID
     * @return the Mac's login profile row
     * @throws InternalServerErrorException DEV_INT_002 when the Mac has no row
     */
    public DeviceLoginProfile ensureMacClaimed(UUID organizationId, UUID deviceId) {
        // The row of another organization's Mac is never found, so a profile is never queued across organizations.
        return deviceLoginProfileRepository.findByDeviceIdAndOrganizationId(deviceId, organizationId)
                .orElseThrow(() -> {
                    loggingService.error(LOG_PREFIX, LogLayer.VALIDATOR,
                            DeviceLoginProfileValidatorLogConstant.MAC_NOT_CLAIMED, deviceId);
                    return new InternalServerErrorException(
                            ExceptionDomainDeviceError.INT_DEVICE_LOGIN_PROFILE_NOT_CLAIMED);
                });
    }
}
