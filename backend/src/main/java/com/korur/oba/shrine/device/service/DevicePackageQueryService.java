package com.korur.oba.shrine.device.service;

// 3. Java SDK
import java.time.Instant;
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.shrine.device.dto.projection.DevicePackageTargetProjection;
import com.korur.oba.shrine.device.dto.response.DevicePackageResponse;

/**
 * Purpose:
 * Read side of the device packages: the apps an organization requires on its Macs, and the Macs that
 * still miss one.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-22
 * @updated 2026-12-24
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

    /**
     * Purpose:
     * Lists, across every organization, each required app an enrolled Mac still misses, oldest enrollment
     * first.
     *
     * Bigger picture:
     * A Mac misses an app when it was never sent the app's current file since it enrolled, or when a day
     * passed since an install that failed or whose app the Mac does not list in the registered version. Only
     * an app list collected more than an hour after the Mac acknowledged the install counts, as the Mac
     * answers before the download and installation finish. A Mac whose command still waits is not listed
     * again.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-24
     * @param retryBefore an install answered before this time is sent again when it failed or the registered
     *                    version is not listed
     * @param limit       the most installs to return
     * @return the Macs with the package each still needs
     */
    List<DevicePackageTargetProjection> listMacsMissingRequiredApps(Instant retryBefore, int limit);
}
