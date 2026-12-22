package com.korur.oba.shrine.device.service;

// 3. Java SDK
import java.util.UUID;

/**
 * Purpose:
 * Gets one Mac its login profile: claims the Mac, asks the login server for its token and queues the profile.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-22
 * @updated 2026-12-22
 * @see com.korur.oba.shrine.device.service.impl.DeviceLoginProfileDeliveryServiceImpl
 */
public interface DeviceLoginProfileDeliveryService {

    /**
     * Purpose:
     * Sends one Mac its login profile when it still needs one.
     *
     * Bigger picture:
     * Runs in no transaction of its own, so no database connection waits for the login server. When the login
     * server or the queue fails, the claim stays and the Mac is tried again after its interval.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-22
     * @param organizationId the organization that manages the Mac
     * @param deviceId       the device ID
     * @return true when a profile was queued; false when the Mac needs none or another run claimed it
     * @throws com.korur.oba.dojo.exception.internal.infrastructure.ServiceUnavailableException KCK_UPS_003 or
     *         KCK_UPS_004 when this server is not set up to register the Mac
     * @throws com.korur.oba.dojo.exception.internal.infrastructure.BadGatewayException KCK_UPS_001 or KCK_UPS_002
     *         when the login server gives no token
     */
    boolean deliverLoginProfile(UUID organizationId, UUID deviceId);
}
