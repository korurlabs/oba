package com.korur.oba.shrine.device.validator;

// 1. Framework-level
import org.springframework.stereotype.Component;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.device.constant.validator.DeviceWarpProfileValidatorLogConstant;

/**
 * Purpose:
 * The rules of building the Cloudflare WARP profile of an organization's Macs.
 *
 * Bigger picture:
 * The profile is delivered while a Mac answers its profile list, so a missing rule is not refused with an
 * exception, which would roll the answer back; it is logged at warn for an admin to act on.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-24
 * @updated 2026-12-24
 */
@Component
@RequiredArgsConstructor
public class DeviceWarpProfileValidator {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(DeviceWarpProfileValidator.class);

    private final LoggingService loggingService;

    /**
     * Purpose:
     * Whether the organization connected Cloudflare, so its Macs have a team to enroll WARP in.
     *
     * Bigger picture:
     * Without a connection no WARP profile is built, and one a Mac still lists is removed. That is logged at
     * warn on each profile list answer, so an organization that runs Macs without a Cloudflare connection shows
     * up in the logs instead of silently leaving its Macs without WARP.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-24
     * @updated 2026-12-24
     * @param teamName the Zero Trust team name of the organization's Cloudflare connection, empty when it has none
     * @param deviceId the Mac that answered, named in the log
     * @return true when the organization has a connection; false otherwise, which is logged
     */
    public boolean isCloudflareConnected(Optional<String> teamName, UUID deviceId) {
        // A connection names the team the Macs enroll in.
        if (teamName.isPresent()) {
            return true;
        }
        // No connection: the Macs run without a WARP profile until an admin connects Cloudflare.
        loggingService.warn(LOG_PREFIX, LogLayer.VALIDATOR,
                DeviceWarpProfileValidatorLogConstant.NO_CLOUDFLARE_CONNECTION, deviceId);
        return false;
    }
}
