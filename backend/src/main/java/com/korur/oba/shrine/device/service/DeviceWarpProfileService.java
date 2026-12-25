package com.korur.oba.shrine.device.service;

// 3. Java SDK
import java.util.List;
import java.util.UUID;

/**
 * Purpose:
 * Brings the Cloudflare WARP profile to every Mac Ulak manages for the organization, so its WARP client joins the
 * organization's own Zero Trust team.
 *
 * Bigger picture:
 * The profile is built from the team domain of the organization's Cloudflare connection and delivered when a Mac
 * answers its profile list: on its first inventory after enrollment, and again each day. The profile only
 * configures the WARP client; it does not install it.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-24
 * @updated 2026-12-24
 * @see com.korur.oba.shrine.device.service.impl.DeviceWarpProfileServiceImpl
 */
public interface DeviceWarpProfileService {

    /**
     * Purpose:
     * With a Cloudflare connection, saves the WARP profile from the team, cancels a waiting removal of it, sets
     * the record of a Mac that kept it through a removal back to installed, and queues InstallProfile when the Mac
     * does not list it or never confirmed its current version, unless a sent install of it is still open; a
     * waiting install is replaced. Without one, cancels every waiting install of it and queues RemoveProfile when
     * the Mac still lists it, unless a removal of it is still open; a Mac that does not list it and has no open
     * install of it gets its record closed as removed.
     *
     * Bigger picture:
     * Runs in the check-in transaction, after its device-row lock; the save then takes the organization's WARP
     * profile lock, which no path takes before a device-row lock, so parallel answers never save twice or
     * deadlock. An unchanged team keeps its version without a new signature; a changed team raises it, and each Mac
     * gets it with its next answer, as does a failed install. Without a Cloudflare connection nothing is built,
     * which is logged at warn. No push: the Mac fetches the command in this command session.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-24
     * @updated 2026-12-24
     * @param organizationId              the organization that manages the Mac
     * @param deviceId                    the device ID
     * @param enrollmentId                the Mac's ACTIVE enrollment
     * @param installedProfileIdentifiers the PayloadIdentifiers the Mac reported as installed
     * @return the number of commands queued, 0 or 1
     * @throws com.korur.oba.dojo.exception.internal.business.NotFoundException APL_NOT_001 when the profile
     *         changed and the organization has no Apple connection to sign it with
     * @throws com.korur.oba.dojo.exception.internal.infrastructure.InternalServerErrorException APL_INT_005
     *         when signing fails
     */
    int deliverWarpProfile(UUID organizationId, UUID deviceId, UUID enrollmentId,
            List<String> installedProfileIdentifiers);
}
