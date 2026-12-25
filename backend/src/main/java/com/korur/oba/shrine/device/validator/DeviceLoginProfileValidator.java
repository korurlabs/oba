package com.korur.oba.shrine.device.validator;

// 1. Framework-level
import org.springframework.stereotype.Component;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.dojo.exception.internal.infrastructure.InternalServerErrorException;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.device.constant.DeviceLoginProfileConstant;
import com.korur.oba.shrine.device.constant.validator.DeviceLoginProfileValidatorLogConstant;
import com.korur.oba.shrine.device.entity.DeviceLoginProfile;
import com.korur.oba.shrine.device.exception.ExceptionDomainDeviceError;
import com.korur.oba.shrine.device.repository.DeviceLoginProfileRepository;

/**
 * Purpose:
 * Checks the login profile row of a Mac before its profile is queued.
 *
 * Bigger picture:
 * A Mac is claimed before the login server is asked for its token, so the claim is what keeps two runs from
 * sending one Mac two tokens. The row stays after a profile was sent, so only a claim made within the request
 * interval counts: every renewal needs a new claim. A profile queued without one would break that promise.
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
     * Ensures the Mac of the organization was claimed for its login profile within the request interval and
     * returns its row.
     *
     * Bigger picture:
     * Only the delivery calls this, right after it claimed the Mac, so a refusal is a fault of the server and not
     * of a person. The row of an earlier profile stays, so an old claim time is refused just like a missing row:
     * a renewal must claim the Mac again. It stops the profile before it is signed or queued.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-25
     * @updated 2026-12-25
     * @param organizationId the organization that manages the Mac
     * @param deviceId       the device ID
     * @param now            the time the profile is queued
     * @return the Mac's login profile row
     * @throws InternalServerErrorException DEV_INT_002 when the Mac has no row or no claim within the request
     *         interval
     */
    public DeviceLoginProfile ensureMacClaimed(UUID organizationId, UUID deviceId, Instant now) {
        // The row of another organization's Mac is never found, so a profile is never queued across organizations.
        Optional<DeviceLoginProfile> claimRow =
                deviceLoginProfileRepository.findByDeviceIdAndOrganizationId(deviceId, organizationId);
        // Only a claim within the request interval counts, the same window in which no other run claims the Mac.
        return ensureClaimFresh(claimRow, deviceId, now.minus(DeviceLoginProfileConstant.REQUEST_INTERVAL));
    }

    /** Returns the row when its claim is newer than claimedAfter; a missing row or an old claim is refused. */
    private DeviceLoginProfile ensureClaimFresh(Optional<DeviceLoginProfile> claimRow, UUID deviceId,
            Instant claimedAfter) {
        loggingService.observe(LOG_PREFIX, LogLayer.VALIDATOR, DeviceLoginProfileValidatorLogConstant.STEP_STARTING,
                "ensureClaimFresh", deviceId);
        // A row without a claim time, or one claimed for an earlier profile, is not a claim for this one.
        if (claimRow.isEmpty() || claimRow.get().getRequestedAt() == null
                || !claimRow.get().getRequestedAt().isAfter(claimedAfter)) {
            loggingService.error(LOG_PREFIX, LogLayer.VALIDATOR,
                    DeviceLoginProfileValidatorLogConstant.MAC_NOT_CLAIMED, deviceId);
            throw new InternalServerErrorException(ExceptionDomainDeviceError.INT_DEVICE_LOGIN_PROFILE_NOT_CLAIMED);
        }
        loggingService.observe(LOG_PREFIX, LogLayer.VALIDATOR, DeviceLoginProfileValidatorLogConstant.STEP_FINISHED,
                "ensureClaimFresh", deviceId);
        return claimRow.get();
    }
}
