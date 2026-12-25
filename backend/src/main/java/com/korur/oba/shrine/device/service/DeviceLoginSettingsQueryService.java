package com.korur.oba.shrine.device.service;

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.shrine.device.dto.response.DeviceLoginSettingsResponse;

/**
 * Purpose:
 * Read side of an organization's Mac login settings.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-22
 * @updated 2026-12-25
 * @see com.korur.oba.shrine.device.service.impl.DeviceLoginSettingsQueryServiceImpl
 */
public interface DeviceLoginSettingsQueryService {

    /**
     * Purpose:
     * Returns where the people of the organization sign in on their Macs.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-25
     * @param organizationId the organization of the request
     * @return the settings, with the version a change must send back
     * @throws com.korur.oba.dojo.exception.internal.business.NotFoundException DEV_NOT_007 when there are none
     */
    DeviceLoginSettingsResponse getSettings(UUID organizationId);
}
