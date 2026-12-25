package com.korur.oba.shrine.device.service.impl;

// 1. Framework-level
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.device.constant.DevicePackageConstant;
import com.korur.oba.shrine.device.constant.service.DevicePackageServiceLogConstant;
import com.korur.oba.shrine.device.dto.projection.DevicePackageTargetProjection;
import com.korur.oba.shrine.device.dto.response.DevicePackageResponse;
import com.korur.oba.shrine.device.entity.DevicePackage;
import com.korur.oba.shrine.device.mapper.DevicePackageMapper;
import com.korur.oba.shrine.device.repository.DevicePackageInstallRepository;
import com.korur.oba.shrine.device.repository.DevicePackageRepository;
import com.korur.oba.shrine.device.service.DevicePackageQueryService;

/**
 * Purpose:
 * Reads the apps an organization requires on its Macs and the Macs that still miss one; see
 * {@link DevicePackageQueryService}.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-22
 * @updated 2026-12-24
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class DevicePackageQueryServiceImpl implements DevicePackageQueryService {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(DevicePackageQueryServiceImpl.class);

    private final DevicePackageRepository devicePackageRepository;
    private final DevicePackageInstallRepository devicePackageInstallRepository;
    private final DevicePackageMapper devicePackageMapper;
    private final LoggingService loggingService;

    @Override
    public List<DevicePackageResponse> listRequiredApps(UUID organizationId) {
        // Record the read; the organization is on every line of the request already.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DevicePackageServiceLogConstant.REQUIRED_LISTING);
        // An app no longer required keeps its row but is not listed.
        List<DevicePackage> requiredPackages = devicePackageRepository
                .findByOrganizationIdAndRequiredTrueOrderByDisplayNameAscIdAsc(organizationId);
        // Map each package to its response, in the order read.
        List<DevicePackageResponse> requiredApps = buildRequiredAppResponses(requiredPackages);
        // Record how many apps are required.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DevicePackageServiceLogConstant.REQUIRED_LISTED,
                requiredApps.size());
        return requiredApps;
    }

    @Override
    public List<DevicePackageTargetProjection> listMacsMissingRequiredApps(Instant retryBefore, int limit) {
        // Record the read of the rollout.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DevicePackageServiceLogConstant.MISSING_LISTING, limit);
        // One batch query over every organization; an install answered before the cutoff is looked at again.
        List<DevicePackageTargetProjection> missingInstalls = devicePackageInstallRepository
                .findMacsMissingRequiredApps(retryBefore, DevicePackageConstant.INSTALL_LANDING_GRACE.toSeconds(),
                        limit);
        // Record how many installs are missing.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DevicePackageServiceLogConstant.MISSING_LISTED,
                missingInstalls.size());
        return missingInstalls;
    }

    /**
     * Purpose:
     * Maps the packages of the required apps to their responses, keeping the order of the list.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-24
     * @updated 2026-12-24
     * @param requiredPackages the packages of the required apps, by name
     * @return one response per package, in the same order
     */
    private List<DevicePackageResponse> buildRequiredAppResponses(List<DevicePackage> requiredPackages) {
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DevicePackageServiceLogConstant.STEP_STARTING,
                "buildRequiredAppResponses");
        List<DevicePackageResponse> requiredApps = new ArrayList<>();
        // Map every package with the one mapper of the aggregate.
        for (DevicePackage requiredPackage : requiredPackages) {
            requiredApps.add(devicePackageMapper.toResponse(requiredPackage));
        }
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DevicePackageServiceLogConstant.STEP_FINISHED,
                "buildRequiredAppResponses");
        return requiredApps;
    }
}
