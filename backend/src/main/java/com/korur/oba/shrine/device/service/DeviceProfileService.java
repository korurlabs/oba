package com.korur.oba.shrine.device.service;

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.shrine.device.entity.DeviceCommand;
import com.korur.oba.shrine.device.entity.DeviceProfile;

/**
 * Purpose:
 * Stores the configuration profiles of the organization's Macs and installs and removes them.
 *
 * Bigger picture:
 * A profile is stored once, versioned by its content and signed by the profile signer of the
 * organization's Apple connection. The content of specific profiles, such as the baseline profiles, is
 * built by the features that own them.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-21
 * @updated 2026-12-22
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

    /**
     * Purpose:
     * Queues InstallProfile of the profile's current version on a device of the organization.
     *
     * Bigger picture:
     * Joins the caller's transaction. The device's row for the profile becomes INSTALL_PENDING with the
     * version the command carries; the version installed before stays until the Mac acknowledges. A caller
     * that queues several commands on one Mac passes {@code pushAfterCommit} false and wakes the Mac once
     * afterwards with {@link DeviceCommandService#requestPush(UUID, UUID)}.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-21
     * @updated 2026-12-22
     * @param organizationId  the organization that manages the Mac
     * @param deviceId        the device ID
     * @param profileId       the device profile ID
     * @param pushAfterCommit whether the command asks for its own push once the transaction commits
     * @return the queued command
     * @throws com.korur.oba.dojo.exception.internal.business.NotFoundException DEV_NOT_004 when the
     *         organization has no such profile, DEV_NOT_001 when it has no such device
     * @throws com.korur.oba.dojo.exception.internal.business.ConflictException DEV_STA_001 when the
     *         device has no ACTIVE enrollment
     */
    DeviceCommand installProfile(UUID organizationId, UUID deviceId, UUID profileId, boolean pushAfterCommit);

    /**
     * Purpose:
     * Queues RemoveProfile of the profile on a device of the organization.
     *
     * Bigger picture:
     * Joins the caller's transaction. The device's row for the profile becomes REMOVE_PENDING; the
     * installed version stays until the Mac acknowledges. A caller that runs inside the Mac's own check-in
     * passes {@code pushAfterCommit} false, as the Mac fetches the command in the same session.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-21
     * @updated 2026-12-24
     * @param organizationId  the organization that manages the Mac
     * @param deviceId        the device ID
     * @param profileId       the device profile ID
     * @param pushAfterCommit whether the command asks for its own push once the transaction commits
     * @return the queued command
     * @throws com.korur.oba.dojo.exception.internal.business.NotFoundException DEV_NOT_004 when the
     *         organization has no such profile, DEV_NOT_001 when it has no such device
     * @throws com.korur.oba.dojo.exception.internal.business.ConflictException DEV_STA_001 when the
     *         device has no ACTIVE enrollment
     */
    DeviceCommand removeProfile(UUID organizationId, UUID deviceId, UUID profileId, boolean pushAfterCommit);

    /**
     * Purpose:
     * Records how an InstallProfile or RemoveProfile ended on the device's row for the profile.
     *
     * Bigger picture:
     * Called in the check-in transaction in two cases: after the Mac's answer is stored on the command,
     * and when the check-in ended the command itself because its stored payload could not be delivered,
     * so the Mac never received it. Either way the row never disagrees with its command. Other commands,
     * open statuses and superseded answers change nothing.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-21
     * @updated 2026-12-22
     * @param command the ended command, answered by the Mac or ended by the check-in, with its new status
     */
    void recordCommandResult(DeviceCommand command);
}
