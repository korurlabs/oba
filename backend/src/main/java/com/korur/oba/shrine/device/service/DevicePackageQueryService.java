package com.korur.oba.shrine.device.service;

// 3. Java SDK
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.shrine.device.dto.response.DevicePackageResponse;

/**
 * Purpose:
 * Read side of the device packages: the apps an organization requires on its Macs.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-22
 * @updated 2026-12-22
 * @see com.korur.oba.shrine.device.service.impl.DevicePackageQueryServiceImpl
 */
public interface DevicePackageQueryService {

    /**
     * Purpose:
     * Lists the apps every Mac of the organization must have, by name.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-22
     * @param organizationId the organization of the request
     * @return the required apps; empty when there are none
     */
    List<DevicePackageResponse> listRequiredApps(UUID organizationId);
}
