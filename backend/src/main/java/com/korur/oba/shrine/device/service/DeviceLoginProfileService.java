package com.korur.oba.shrine.device.service;

// 3. Java SDK
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.connect.keycloak.dto.MacRegistrationToken;
import com.korur.oba.shrine.device.dto.projection.DeviceLoginProfileTargetProjection;
import com.korur.oba.shrine.device.entity.DeviceCommand;
import com.korur.oba.shrine.identity.entity.User;

/**
 * Purpose:
 * Write side of the login profiles: claims a Mac before the login server is asked for its token, and queues
 * the profile that carries the token.
 *
 * Bigger picture:
 * The two steps are separate transactions, so no database lock is held while the login server answers.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-22
 * @updated 2026-12-25
 * @see com.korur.oba.shrine.device.service.impl.DeviceLoginProfileServiceImpl
 */
public interface DeviceLoginProfileService {

    /**
     * Purpose:
     * Claims a Mac that still needs a login profile, so no other run asks for its token at the same time.
     *
     * Bigger picture:
     * A second token could end the first one's validity while the first is on its way to the Mac.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-25
     * @param organizationId the organization that manages the Mac
     * @param deviceId       the device ID
     * @return the Mac as read under its lock; empty when it needs nothing any more or another run claimed it
     * @throws com.korur.oba.dojo.exception.internal.business.NotFoundException DEV_NOT_001 when the organization
     *         has no live device with the ID
     */
    Optional<DeviceLoginProfileTargetProjection> claimMac(UUID organizationId, UUID deviceId);

    /**
     * Purpose:
     * Builds, signs and queues the login profile of a claimed Mac.
     *
     * Bigger picture:
     * The token is kept only inside the command's encrypted payload and is never logged. The issuer and the
     * team id come from the target, which carries the organization's stored and validated settings, never from a
     * request. The login profiles still waiting for the Mac are cancelled first, so an offline Mac never installs a
     * superseded profile or an expired token before this one.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-25
     * @param target            the claimed Mac
     * @param registrationToken the token the login server issued for it
     * @return the queued InstallProfile command
     * @throws com.korur.oba.dojo.exception.internal.infrastructure.InternalServerErrorException DEV_INT_002 when
     *         the Mac has no claim within the request interval, so every renewal needs a new claim
     */
    DeviceCommand queueLoginProfile(DeviceLoginProfileTargetProjection target,
            MacRegistrationToken registrationToken);

    /**
     * Purpose:
     * Makes the next rollout send a Mac a new login profile with a new token, to repair its registration.
     *
     * Bigger picture:
     * A registration token works once, so a Mac that must register again needs another profile. Only the row
     * is reset here: the rollout stays the one place that asks the login server for tokens. A profile that still
     * waits for an offline Mac is canceled when the rollout queues the new one, so the Mac installs only the new
     * profile.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-25
     * @param actor          the admin who asks
     * @param organizationId the organization of the request
     * @param deviceId       the device ID
     * @throws com.korur.oba.dojo.exception.internal.business.NotFoundException DEV_NOT_001 when the organization
     *         has no live device with the ID, DEV_NOT_007 when it has no login settings
     * @throws com.korur.oba.dojo.exception.internal.business.ConflictException DEV_STA_001 when the device has no
     *         ACTIVE enrollment
     */
    void renewLoginProfile(User actor, UUID organizationId, UUID deviceId);
}
