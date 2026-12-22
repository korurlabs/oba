package com.korur.oba.shrine.device.service;

// 3. Java SDK
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.shrine.device.entity.DeviceProfile;

/**
 * Purpose:
 * Stores the firewall and passcode profiles that enforce an organization's device baseline on its Macs.
 *
 * Bigger picture:
 * The profiles are built from the effective baseline: the organization's own row, or the defaults when it
 * never set one. Installing them on the Macs is left to the caller, which compares the returned versions
 * with the ones it knew to tell a changed profile from an unchanged one.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-22
 * @updated 2026-12-22
 * @see com.korur.oba.shrine.device.service.impl.DeviceBaselineProfileServiceImpl
 */
public interface DeviceBaselineProfileService {

    /**
     * Purpose:
     * Builds the baseline profiles from the organization's effective baseline and stores each under its
     * fixed identifier, signed, as a new version when its content changed.
     *
     * Bigger picture:
     * Joins the caller's transaction. An unchanged baseline keeps both versions, so nothing new reaches the
     * Macs. A caller saving for one organization from parallel requests serialises them itself.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-22
     * @param organizationId the organization whose Macs receive the profiles
     * @return the stored firewall profile, then the stored passcode profile, each with its current version
     * @throws com.korur.oba.dojo.exception.internal.business.NotFoundException APL_NOT_001 when the
     *         organization has no Apple connection to sign with
     * @throws com.korur.oba.dojo.exception.internal.infrastructure.InternalServerErrorException APL_INT_005
     *         when signing fails
     */
    List<DeviceProfile> saveBaselineProfiles(UUID organizationId);
}
