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
 * @updated 2026-12-25
 * @see com.korur.oba.shrine.device.service.impl.DeviceLoginProfileDeliveryServiceImpl
 */
public interface DeviceLoginProfileDeliveryService {

    /**
     * Purpose:
     * Sends one Mac its login profile when it still needs one.
     *
     * Bigger picture:
     * Runs in no transaction of its own, so no database connection waits for the login server. The claim comes
     * right before the token is asked for, so the profile is queued well within the request interval, and a Mac
     * another run claimed gets no second token. When the login server or the queue fails, the failure reaches the
     * caller, the claim stays and the Mac is tried again after the request interval. The token is never logged
     * and never stored outside the encrypted command.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-25
     * @param organizationId the organization that manages the Mac
     * @param deviceId       the device ID
     * @return true when a profile was queued; false when the Mac needs none or another run claimed it
     * @throws com.korur.oba.dojo.exception.internal.infrastructure.ServiceUnavailableException KCK_UPS_001 or
     *         KCK_UPS_002 when this server is not set up to register the organization's Macs at the issuer
     * @throws com.korur.oba.dojo.exception.internal.infrastructure.BadGatewayException KCK_UPS_003 or KCK_UPS_004
     *         when the login server gives no token, KCK_UPS_005 when it refuses the token of this Mac
     * @throws com.korur.oba.dojo.exception.internal.infrastructure.InternalServerErrorException DEV_INT_002 when
     *         the claim is no longer within the request interval by the time the profile is queued
     */
    boolean deliverLoginProfile(UUID organizationId, UUID deviceId);
}
