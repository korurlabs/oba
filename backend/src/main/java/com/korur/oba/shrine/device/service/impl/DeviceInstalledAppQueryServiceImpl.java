package com.korur.oba.shrine.device.service.impl;

// 1. Framework-level
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

// 4. Internal
import com.korur.oba.dojo.dto.SortResolver;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.device.constant.service.DeviceInventoryServiceLogConstant;
import com.korur.oba.shrine.device.dto.DeviceInstalledAppEntry;
import com.korur.oba.shrine.device.dto.request.DeviceInstalledAppQueryRequest;
import com.korur.oba.shrine.device.dto.response.DeviceInstalledAppResponse;
import com.korur.oba.shrine.device.entity.DeviceInstalledApp;
import com.korur.oba.shrine.device.enums.DeviceStatus;
import com.korur.oba.shrine.device.mapper.DeviceMapper;
import com.korur.oba.shrine.device.repository.DeviceInstalledAppRepository;
import com.korur.oba.shrine.device.service.DeviceInstalledAppQueryService;
import com.korur.oba.shrine.device.validator.DeviceValidator;

/**
 * Purpose:
 * Reads the installed apps of an organization's Macs; see {@link DeviceInstalledAppQueryService}.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-21
 * @updated 2026-12-24
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class DeviceInstalledAppQueryServiceImpl implements DeviceInstalledAppQueryService {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(DeviceInstalledAppQueryServiceImpl.class);

    private final DeviceInstalledAppRepository deviceInstalledAppRepository;
    private final DeviceValidator deviceValidator;
    private final DeviceMapper deviceMapper;
    private final SortResolver sortResolver;
    private final LoggingService loggingService;

    @Override
    public Page<DeviceInstalledAppResponse> listInstalledApps(UUID organizationId, UUID deviceId,
            DeviceInstalledAppQueryRequest request) {
        // Record which page of which Mac's apps is asked for.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DeviceInventoryServiceLogConstant.INSTALLED_APPS_LISTING,
                deviceId, request.getPage(), request.getAmount());
        // A device of another organization answers like a missing one, so its id reveals nothing.
        deviceValidator.ensureDeviceExists(organizationId, deviceId);
        // Read one page of the device's apps in the organization, in the requested order.
        Page<DeviceInstalledApp> pageOfApps = deviceInstalledAppRepository.findByDeviceIdAndOrganizationId(deviceId,
                organizationId, sortResolver.toPageable(request));
        // Put together what the list shows for each app.
        List<DeviceInstalledAppResponse> appRows = deviceMapper.toInstalledAppResponses(pageOfApps.getContent());
        // Keep the page position and the total, so the screen can offer the other pages.
        Page<DeviceInstalledAppResponse> appPage = new PageImpl<>(appRows, pageOfApps.getPageable(),
                pageOfApps.getTotalElements());
        // Record how many apps the page holds and how many the device has.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DeviceInventoryServiceLogConstant.INSTALLED_APPS_LISTED,
                deviceId, appRows.size(), appPage.getTotalElements());
        return appPage;
    }

    @Override
    public List<DeviceInstalledAppEntry> listInstalledAppVersions(UUID organizationId, Set<String> bundleIds) {
        // Record how many apps are asked for; the caller logs which organization is checked.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DeviceInventoryServiceLogConstant.APP_VERSIONS_LISTING,
                bundleIds.size());
        // Read the apps with those bundle ids on every enrolled Mac of the organization in one query.
        List<DeviceInstalledApp> listedApps = findListedApps(organizationId, bundleIds);
        // Keep the Mac, the bundle id and the version of each.
        List<DeviceInstalledAppEntry> appVersions = deviceMapper.toInstalledAppEntries(listedApps);
        // Record how many apps were found.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DeviceInventoryServiceLogConstant.APP_VERSIONS_LISTED,
                bundleIds.size(), appVersions.size());
        return appVersions;
    }

    @Override
    public Set<UUID> listDevicesWithInstalledApps(UUID organizationId) {
        // Record that the Macs with a listed app are asked for.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE,
                DeviceInventoryServiceLogConstant.REPORTING_DEVICES_LISTING);
        // Every enrolled Mac of the organization with at least one listed app, in one query.
        Set<UUID> reportingDevices = new HashSet<>(
                deviceInstalledAppRepository.findDistinctEnrolledDeviceIds(organizationId, DeviceStatus.ENROLLED));
        // Record how many Macs have listed their apps.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DeviceInventoryServiceLogConstant.REPORTING_DEVICES_LISTED,
                reportingDevices.size());
        return reportingDevices;
    }

    /**
     * Purpose:
     * Finds the apps with the given bundle ids on the organization's enrolled Macs.
     *
     * Bigger picture:
     * No bundle id asks for no app, so the database is not queried with an empty list.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-24
     * @updated 2026-12-24
     * @param organizationId the organization whose Macs are read
     * @param bundleIds      the bundle ids asked for, possibly empty
     * @return the stored apps with those bundle ids
     */
    private List<DeviceInstalledApp> findListedApps(UUID organizationId, Set<String> bundleIds) {
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DeviceInventoryServiceLogConstant.STEP_STARTING,
                "findListedApps");
        List<DeviceInstalledApp> listedApps = List.of();
        // Only a non-empty ask queries the apps.
        if (!bundleIds.isEmpty()) {
            listedApps = deviceInstalledAppRepository.findAllOfEnrolledDevicesByBundleIdIn(organizationId, bundleIds,
                    DeviceStatus.ENROLLED);
        }
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DeviceInventoryServiceLogConstant.STEP_FINISHED,
                "findListedApps");
        return listedApps;
    }
}
