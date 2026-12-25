package com.korur.oba.shrine.device.service;

// 3. Java SDK
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.shrine.device.dto.response.DeviceProfileStatusResponse;

/**
 * Purpose:
 * Read side of where the organization's device profiles stand on one of its Macs.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-22
 * @updated 2026-12-24
 */
public interface DeviceProfileStatusQueryService {

    /**
     * Purpose:
     * Lists each device profile of the organization expected on a Mac, with whether the Mac has its
     * current version, by display name.
     *
     * Bigger picture:
     * A profile is expected on every Mac of the organization unless Ulak asked to remove it from that Mac; the
     * WARP profile only while the organization has a Cloudflare connection.
     * The Mac's latest ProfileList answer tells whether it has the profile, and its acknowledged install
     * tells which version, so a profile is MISSING, OUTDATED or CURRENT, or NOT_REPORTED before the first
     * answer. A device of another organization answers like a missing one, so its id reveals nothing.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-24
     * @param organizationId the organization of the request
     * @param deviceId       the device ID
     * @return one row per expected profile
     * @throws com.korur.oba.dojo.exception.internal.business.NotFoundException DEV_NOT_001 when the
     *         organization has no live device with the ID
     */
    List<DeviceProfileStatusResponse> listProfileStatuses(UUID organizationId, UUID deviceId);
}
