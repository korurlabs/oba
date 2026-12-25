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
     * The rule is {@link com.korur.oba.shrine.device.constant.DevicePackageQueryConstant#MISSING_REQUIRED_APPS}. A
     * Mac whose app list, under its current enrollment or one it renews, already shows the app landed, in the
     * registered version or a newer numeric one, is not sent the file. Otherwise it gets the current file, and
     * again a day after an install that failed or did not land. The one-hour grace applies only to deciding an
     * acknowledged install is missing. A Mac whose command still waits is not listed again.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-24
     * @param retryBefore an install answered before this time is sent again when it failed or the app has not
     *                    landed in the registered version or a newer numeric one
     * @param limit       the most installs to return
     * @return the Macs with the package each still needs
     */
    List<DevicePackageTargetProjection> listMacsMissingRequiredApps(Instant retryBefore, int limit);
}
