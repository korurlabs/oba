package com.korur.oba.shrine.device.service.impl;

// 1. Framework-level
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.dojo.dto.SortResolver;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.device.constant.service.DeviceInventoryServiceLogConstant;
import com.korur.oba.shrine.device.dto.request.DeviceInstalledAppQueryRequest;
import com.korur.oba.shrine.device.dto.response.DeviceInstalledAppResponse;
import com.korur.oba.shrine.device.entity.DeviceInstalledApp;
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
 * @updated 2026-12-21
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
}
