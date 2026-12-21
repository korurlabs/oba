package com.korur.oba.shrine.device.service;

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.shrine.device.entity.DeviceProfile;

/**
 * Purpose:
 * Stores the configuration profiles of the organization's Macs.
 *
 * Bigger picture:
 * A profile is stored once, versioned by its content and signed by the profile signer of the
 * organization's Apple connection. The content of specific profiles, such as the baseline profiles, is
 * built by the features that own them.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-21
 * @updated 2026-12-21
 */
public interface DeviceProfileService {

    /**
     * Purpose:
     * Stores a profile of the organization under its identifier, signed, as a new version when its
     * content changed.
     *
     * Bigger picture:
     * The same payload and name keep the version, so only a real change reaches the Macs. The identifier
     * must be the payload's PayloadIdentifier, which RemoveProfile uses; a caller saving one identifier
     * from parallel requests serialises them itself.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-21
     * @updated 2026-12-21
     * @param organizationId the organization whose Macs receive the profile
     * @param identifier     the profile's PayloadIdentifier
     * @param displayName    the name the profile is shown under
     * @param payloadPlist   the profile as an XML property list, unsigned
     * @return the stored profile with its current version
     * @throws com.korur.oba.dojo.exception.internal.business.NotFoundException APL_NOT_001 when the
     *         organization has no Apple connection to sign with
     * @throws com.korur.oba.dojo.exception.internal.infrastructure.InternalServerErrorException APL_INT_005
     *         when signing fails
     */
    DeviceProfile saveProfile(UUID organizationId, String identifier, String displayName, String payloadPlist);
}
