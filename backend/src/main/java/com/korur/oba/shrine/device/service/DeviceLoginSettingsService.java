package com.korur.oba.shrine.device.service;

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.shrine.device.dto.request.DeviceLoginSettingsUpdateRequest;
import com.korur.oba.shrine.device.dto.response.DeviceLoginSettingsResponse;
import com.korur.oba.shrine.identity.entity.User;

/**
 * Purpose:
 * Write side of an organization's Mac login settings: saving and removing them, each audited.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-22
 * @updated 2026-12-24
 * @see com.korur.oba.shrine.device.service.impl.DeviceLoginSettingsServiceImpl
 */
public interface DeviceLoginSettingsService {

    /**
     * Purpose:
     * Sets where the people of the organization sign in on their Macs, and audits the change.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-24
     * @param actor          the OWNER who saves
     * @param organizationId the organization of the request
     * @param request        the validated issuer and team id, with the version the OWNER read
     * @return the stored settings
     * @throws com.korur.oba.dojo.exception.internal.business.ConflictException DEV_STA_006 when this server is
     *         not set up to register the organization's Macs at the issuer, DEV_STA_007 when the settings changed
     *         since the OWNER read them
     */
    DeviceLoginSettingsResponse saveSettings(User actor, UUID organizationId,
            DeviceLoginSettingsUpdateRequest request);

    /**
     * Purpose:
     * Removes the settings, so no further Mac gets a login profile, and audits the change. A Mac that has the
     * profile keeps it.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-24
     * @param actor          the OWNER who removes
     * @param organizationId the organization of the request
     * @throws com.korur.oba.dojo.exception.internal.business.NotFoundException DEV_NOT_007 when there are none
     */
    void removeSettings(User actor, UUID organizationId);
}
