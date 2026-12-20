package com.korur.oba.shrine.device.service;

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.shrine.device.dto.request.DeviceOwnerUpdateRequest;
import com.korur.oba.shrine.device.dto.response.DeviceOwnerResponse;
import com.korur.oba.shrine.identity.entity.User;

/**
 * Purpose:
 * Write side of a managed Mac itself: who owns it.
 *
 * Bigger picture:
 * The owner is a person of the organization an admin assigns. The owner the Mac reports through
 * Platform SSO is kept apart as a suggestion and never applied by itself, because the Mac controls what
 * it reports. Every change takes the device-row lock first, like every other change to a Mac.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-20
 * @updated 2026-12-20
 * @see com.korur.oba.shrine.device.service.impl.DeviceServiceImpl
 */
public interface DeviceService {

    /**
     * Purpose:
     * Sets or changes the owner of a device of the organization and records the change in the audit trail.
     *
     * Bigger picture:
     * The audit row is written in the same transaction, so a refused change leaves none.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param actor          the admin making the change
     * @param organizationId the organization of the request
     * @param deviceId       the device ID
     * @param request        the new owner
     * @return the device's owner and the owner the Mac reports
     * @throws com.korur.oba.dojo.exception.internal.business.NotFoundException DEV_NOT_001 when the
     *         organization has no live device with the ID; DEV_NOT_002 when the owner is not an active
     *         person of the organization
     */
    DeviceOwnerResponse assignOwner(User actor, UUID organizationId, UUID deviceId, DeviceOwnerUpdateRequest request);

    /**
     * Purpose:
     * Stores the owner a Mac reports, the user signed in with Platform SSO, as a suggestion for an admin.
     *
     * Bigger picture:
     * Called by the check-in path when a Mac reports its console user. The email is stored trimmed and in
     * lower case; a blank or over-long report clears the suggestion. It never changes the owner and writes
     * no audit row, because it is the Mac's claim and not a decision.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param organizationId the organization that manages the Mac
     * @param deviceId       the device ID
     * @param reportedEmail  the email the Mac reports, or null when it reports none
     * @throws com.korur.oba.dojo.exception.internal.business.NotFoundException DEV_NOT_001 when the
     *         organization has no live device with the ID
     */
    void recordSuggestedOwner(UUID organizationId, UUID deviceId, String reportedEmail);
}
