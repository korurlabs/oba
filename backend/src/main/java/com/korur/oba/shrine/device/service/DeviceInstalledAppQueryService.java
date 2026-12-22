package com.korur.oba.shrine.device.service;

// 1. Framework-level
import org.springframework.data.domain.Page;

// 2. Third-party

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.shrine.device.dto.request.DeviceInstalledAppQueryRequest;
import com.korur.oba.shrine.device.dto.response.DeviceInstalledAppResponse;

/**
 * Purpose:
 * Read side of the apps installed on an organization's Macs, as their latest InstalledApplicationList
 * answers listed them.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-21
 * @updated 2026-12-21
 * @see com.korur.oba.shrine.device.service.impl.DeviceInstalledAppQueryServiceImpl
 */
public interface DeviceInstalledAppQueryService {

    /**
     * Purpose:
     * Lists one page of the apps a device of the organization listed in its latest answer.
     *
     * Bigger picture:
     * A device of another organization answers like a missing one, so its id reveals nothing. A Mac that
     * has not answered yet has an empty list.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-21
     * @updated 2026-12-21
     * @param organizationId the organization of the request
     * @param deviceId       the device ID
     * @param request        the paging and sort
     * @return the page of apps
     * @throws com.korur.oba.dojo.exception.internal.business.NotFoundException DEV_NOT_001 when the
     *         organization has no live device with the ID
     */
    Page<DeviceInstalledAppResponse> listInstalledApps(UUID organizationId, UUID deviceId,
            DeviceInstalledAppQueryRequest request);
}
