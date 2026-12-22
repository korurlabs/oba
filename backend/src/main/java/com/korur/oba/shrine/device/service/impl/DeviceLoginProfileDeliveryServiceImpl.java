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
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-22
 * @updated 2026-12-22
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
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DeviceLoginProfileServiceLogConstant.DELIVERING,
                deviceId);
        // Claim the Mac first, so only one run asks for its token.
        Optional<DeviceLoginProfileTargetProjection> claimedMac =
                deviceLoginProfileService.claimMac(organizationId, deviceId);
        // The token lives in memory only until the queue has encrypted the profile that carries it.
        if (claimedMac.isPresent()) {
            DeviceLoginProfileTargetProjection target = claimedMac.get();
            MacRegistrationToken registrationToken = keycloakRegistrarClient.requestRegistrationToken(organizationId,
                    target.getIssuer(), target.getSerialNumber(), target.getHardwareUuid());
            deviceLoginProfileService.queueLoginProfile(target, registrationToken);
        }
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DeviceLoginProfileServiceLogConstant.DELIVERED,
                deviceId, claimedMac.isPresent());
        return claimedMac.isPresent();
    }
}
