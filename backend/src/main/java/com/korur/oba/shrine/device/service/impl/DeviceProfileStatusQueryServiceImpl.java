package com.korur.oba.shrine.device.service.impl;

// 1. Framework-level
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.List;
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.connect.cloudflare.service.CloudflareConnectionQueryService;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.device.constant.service.DeviceProfileStatusQueryServiceLogConstant;
import com.korur.oba.shrine.device.dto.DeviceProfileStatusEntry;
import com.korur.oba.shrine.device.dto.response.DeviceProfileStatusResponse;
import com.korur.oba.shrine.device.entity.DeviceInventory;
import com.korur.oba.shrine.device.entity.DeviceProfile;
import com.korur.oba.shrine.device.entity.DeviceProfileInstall;
import com.korur.oba.shrine.device.enums.DeviceInventoryKind;
import com.korur.oba.shrine.device.helper.DeviceProfileStatusHelper;
import com.korur.oba.shrine.device.mapper.DeviceProfileMapper;
import com.korur.oba.shrine.device.repository.DeviceInventoryRepository;
import com.korur.oba.shrine.device.repository.DeviceProfileInstallRepository;
import com.korur.oba.shrine.device.repository.DeviceProfileRepository;
import com.korur.oba.shrine.device.service.DeviceProfileStatusQueryService;
import com.korur.oba.shrine.device.validator.DeviceValidator;

/**
 * Purpose:
 * Reads where the organization's device profiles stand on one of its Macs; see
 * {@link DeviceProfileStatusQueryService}.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-22
 * @updated 2026-12-24
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class DeviceProfileStatusQueryServiceImpl implements DeviceProfileStatusQueryService {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(DeviceProfileStatusQueryServiceImpl.class);

    private final DeviceProfileRepository deviceProfileRepository;
    private final DeviceProfileInstallRepository deviceProfileInstallRepository;
    private final DeviceInventoryRepository deviceInventoryRepository;
    private final DeviceValidator deviceValidator;
    private final CloudflareConnectionQueryService cloudflareConnectionQueryService;
    private final DeviceProfileStatusHelper deviceProfileStatusHelper;
    private final DeviceProfileMapper deviceProfileMapper;
    private final LoggingService loggingService;

    @Override
    public List<DeviceProfileStatusResponse> listProfileStatuses(UUID organizationId, UUID deviceId) {
        // Record which Mac's profiles are asked for.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE,
                DeviceProfileStatusQueryServiceLogConstant.PROFILE_STATUSES_LISTING, deviceId);
        // A device of another organization answers like a missing one, so its id reveals nothing.
        deviceValidator.ensureDeviceExists(organizationId, deviceId);
        // Every profile of the organization is expected on its Macs, listed by the name it is shown under.
        List<DeviceProfile> organizationProfiles =
                deviceProfileRepository.findByOrganizationIdOrderByDisplayNameAscIdAsc(organizationId);
        // The Mac's install records tell which version it confirmed and which profiles Ulak took off it.
        List<DeviceProfileInstall> deviceInstalls =
                deviceProfileInstallRepository.findByDeviceIdAndOrganizationId(deviceId, organizationId);
        // The Mac's latest ProfileList answer tells which profiles it has now.
        Optional<DeviceInventory> profileList = deviceInventoryRepository
                .findByDeviceIdAndOrganizationIdAndKind(deviceId, organizationId, DeviceInventoryKind.PROFILE_LIST);
        // Without a Cloudflare connection nothing installs the WARP profile, so the Mac is not expected to run it.
        boolean cloudflareConnected = cloudflareConnectionQueryService.findTeamName(organizationId).isPresent();
        // Compare them, so each expected profile reads as current, outdated, missing or not reported yet.
        List<DeviceProfileStatusEntry> statuses = deviceProfileStatusHelper.buildProfileStatuses(
                organizationProfiles, deviceInstalls, profileList, cloudflareConnected);
        // Put together what the device page shows for each profile.
        List<DeviceProfileStatusResponse> statusRows = deviceProfileMapper.toStatusResponses(statuses);
        // Record how many profiles the Mac is expected to have.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE,
                DeviceProfileStatusQueryServiceLogConstant.PROFILE_STATUSES_LISTED, deviceId, statusRows.size());
        return statusRows;
    }
}
