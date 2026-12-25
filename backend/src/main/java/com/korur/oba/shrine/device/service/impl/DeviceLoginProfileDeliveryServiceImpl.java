package com.korur.oba.shrine.device.service.impl;

// 1. Framework-level
import org.springframework.stereotype.Service;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.connect.keycloak.client.KeycloakRegistrarClient;
import com.korur.oba.connect.keycloak.dto.MacRegistrationToken;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.device.constant.service.DeviceLoginProfileServiceLogConstant;
import com.korur.oba.shrine.device.dto.projection.DeviceLoginProfileTargetProjection;
import com.korur.oba.shrine.device.service.DeviceLoginProfileDeliveryService;
import com.korur.oba.shrine.device.service.DeviceLoginProfileService;

/**
 * Purpose:
 * Gets one Mac its login profile; see {@link DeviceLoginProfileDeliveryService}.
 *
 * Bigger picture:
 * The registration token passes through this class in memory only: it goes from the login server straight into
 * the profile, which the command queue stores encrypted, and is never logged.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-22
 * @updated 2026-12-25
 */
@Service
@RequiredArgsConstructor
public class DeviceLoginProfileDeliveryServiceImpl implements DeviceLoginProfileDeliveryService {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(DeviceLoginProfileDeliveryServiceImpl.class);

    private final DeviceLoginProfileService deviceLoginProfileService;
    private final KeycloakRegistrarClient keycloakRegistrarClient;
    private final LoggingService loggingService;

    @Override
    public boolean deliverLoginProfile(UUID organizationId, UUID deviceId) {
        // Record which Mac is delivered to.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DeviceLoginProfileServiceLogConstant.DELIVERING,
                deviceId);
        // Claim the Mac first, so only one run asks for its token.
        Optional<DeviceLoginProfileTargetProjection> claimedMac =
                deviceLoginProfileService.claimMac(organizationId, deviceId);
        // A claimed Mac gets its token and its profile right after the claim; any other Mac gets nothing.
        boolean queued = queueProfileWhenClaimed(claimedMac, organizationId, deviceId);
        // Record whether a profile was queued.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DeviceLoginProfileServiceLogConstant.DELIVERED,
                deviceId, queued);
        return queued;
    }

    /**
     * Asks the login server for the token of a claimed Mac and queues the profile that carries it; a Mac that was
     * not claimed causes no call to the login server.
     */
    private boolean queueProfileWhenClaimed(Optional<DeviceLoginProfileTargetProjection> claimedMac,
            UUID organizationId, UUID deviceId) {
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DeviceLoginProfileServiceLogConstant.STEP_STARTING,
                "queueProfileWhenClaimed", deviceId);
        // A Mac that needs nothing any more, or that another run claimed, gets no token.
        if (claimedMac.isEmpty()) {
            loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DeviceLoginProfileServiceLogConstant.STEP_FINISHED,
                    "queueProfileWhenClaimed", deviceId);
            return false;
        }
        DeviceLoginProfileTargetProjection target = claimedMac.get();
        // The organization of the claim decides whether this server may register the Mac at its issuer.
        MacRegistrationToken registrationToken = keycloakRegistrarClient.requestRegistrationToken(organizationId,
                target.getIssuer(), target.getSerialNumber(), target.getHardwareUuid());
        deviceLoginProfileService.queueLoginProfile(target, registrationToken);
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DeviceLoginProfileServiceLogConstant.STEP_FINISHED,
                "queueProfileWhenClaimed", deviceId);
        return true;
    }
}
