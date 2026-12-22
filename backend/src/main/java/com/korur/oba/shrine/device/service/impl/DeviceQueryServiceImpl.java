package com.korur.oba.shrine.device.service.impl;

// 1. Framework-level
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

// 4. Internal
import com.korur.oba.dojo.dto.SortResolver;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.device.constant.service.DeviceQueryServiceLogConstant;
import com.korur.oba.shrine.device.dto.DeviceAssetEntry;
import com.korur.oba.shrine.device.dto.DevicePostureEntry;
import com.korur.oba.shrine.device.dto.request.DeviceQueryRequest;
import com.korur.oba.shrine.device.dto.response.DeviceDetailResponse;
import com.korur.oba.shrine.device.dto.response.DeviceListResponse;
import com.korur.oba.shrine.device.entity.Device;
import com.korur.oba.shrine.device.entity.DeviceInventory;
import com.korur.oba.shrine.device.enums.DeviceInventoryKind;
import com.korur.oba.shrine.device.enums.DeviceStatus;
import com.korur.oba.shrine.device.mapper.DeviceMapper;
import com.korur.oba.shrine.device.repository.DeviceInventoryRepository;
import com.korur.oba.shrine.device.repository.DeviceRepository;
import com.korur.oba.shrine.device.service.DeviceQueryService;
import com.korur.oba.shrine.device.specification.DeviceSpecification;
import com.korur.oba.shrine.device.validator.DeviceValidator;

/**
 * Purpose:
 * Reads an organization's managed Macs; see {@link DeviceQueryService}.
 *
 * Bigger picture:
 * All methods run in one read-only transaction, so the mapper reads the owners in the same snapshot as the
 * devices.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-20
 * @updated 2026-12-21
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class DeviceQueryServiceImpl implements DeviceQueryService {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(DeviceQueryServiceImpl.class);

    private final DeviceRepository deviceRepository;
    private final DeviceInventoryRepository deviceInventoryRepository;
    private final DeviceMapper deviceMapper;
    private final DeviceValidator deviceValidator;
    private final SortResolver sortResolver;
    private final LoggingService loggingService;

    @Override
    public Page<DeviceListResponse> listDevices(UUID organizationId, DeviceQueryRequest request) {
        // Record which organization asks for which page of its Macs.
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, DeviceQueryServiceLogConstant.DEVICES_LISTING,
                organizationId, request.getPage(), request.getAmount());
        // Read one page of the organization's live Macs that match the filters, in the requested order.
        Page<Device> pageOfMatchingDevices = deviceRepository.findAll(
                DeviceSpecification.filterBy(organizationId, request), sortResolver.toPageable(request));
        // Put together what the list shows for each Mac, with the owners of the page read at once.
        List<DeviceListResponse> deviceRows = deviceMapper.toListResponses(pageOfMatchingDevices.getContent());
        // Keep the page position and the total that matched, so the screen can offer the other pages.
        Page<DeviceListResponse> devicePage = new PageImpl<>(deviceRows, pageOfMatchingDevices.getPageable(),
                pageOfMatchingDevices.getTotalElements());
        // Record how many Macs the page holds and how many matched.
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, DeviceQueryServiceLogConstant.DEVICES_LISTED,
                organizationId, deviceRows.size(), devicePage.getTotalElements());
        return devicePage;
    }

    @Override
    public DeviceDetailResponse getDevice(UUID organizationId, UUID deviceId) {
        // Record which Mac is asked for.
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, DeviceQueryServiceLogConstant.DEVICE_READING, deviceId);
        // A device of another organization answers like a missing one, so its id reveals nothing.
        Device device = deviceValidator.ensureDeviceExists(organizationId, deviceId);
        // Put together what the device page shows, with the owner and the identity the Mac answers under.
        DeviceDetailResponse deviceDetail = deviceMapper.toDetailResponse(device);
        // Record whether the Mac is under management now.
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, DeviceQueryServiceLogConstant.DEVICE_READ, deviceId,
                deviceDetail.activeEnrollment() != null);
        return deviceDetail;
    }

    @Override
    public List<DeviceAssetEntry> listEnrolledDevices(UUID organizationId) {
        // Record which organization's managed Macs are asked for.
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, DeviceQueryServiceLogConstant.ENROLLED_DEVICES_LISTING,
                organizationId);
        // Only an enrolled Mac is under management; pending, unenrolled and deleted ones are left out.
        List<Device> enrolledDevices = deviceRepository.findByOrganizationIdAndStatusOrderBySerialNumberAsc(
                organizationId, DeviceStatus.ENROLLED);
        // Keep only what another domain needs to know about each Mac.
        List<DeviceAssetEntry> entries = deviceMapper.toAssetEntries(enrolledDevices);
        // Record how many Macs are under management.
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, DeviceQueryServiceLogConstant.ENROLLED_DEVICES_LISTED,
                organizationId, entries.size());
        return entries;
    }

    @Override
    public List<DevicePostureEntry> listPostureDevices(UUID organizationId) {
        // Record which organization's Macs are asked for to be checked.
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, DeviceQueryServiceLogConstant.POSTURE_DEVICES_LISTING,
                organizationId);
        // Only an enrolled Mac is under management; pending, unenrolled and deleted ones are left out.
        List<Device> enrolledDevices = deviceRepository.findByOrganizationIdAndStatusOrderBySerialNumberAsc(
                organizationId, DeviceStatus.ENROLLED);
        // Read the protection state each Mac of the organization last reported, in one query for all of them.
        Map<UUID, DeviceInventory> securityInfoForEachMac = findSecurityInfoForEachMac(organizationId);
        // Keep only what the device rules read about each Mac.
        List<DevicePostureEntry> entries = deviceMapper.toPostureEntries(enrolledDevices, securityInfoForEachMac);
        // Record how many Macs are checked and how many have reported their protection state.
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, DeviceQueryServiceLogConstant.POSTURE_DEVICES_LISTED,
                organizationId, entries.size(), securityInfoForEachMac.size());
        return entries;
    }

    @Override
    public boolean hasEverHadDevices(UUID organizationId) {
        // Record which organization is asked about.
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, DeviceQueryServiceLogConstant.DEVICE_HISTORY_CHECKING,
                organizationId);
        // A deleted device counts, so the organization keeps syncing after its last Mac left.
        boolean anyDevice = deviceRepository.existsAnyDeviceIncludingDeleted(organizationId);
        // Record the answer.
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, DeviceQueryServiceLogConstant.DEVICE_HISTORY_CHECKED,
                organizationId, anyDevice);
        return anyDevice;
    }

    @Override
    public List<UUID> listOrganizationIdsThatEverHadDevices() {
        // Record that the organizations with devices are asked for.
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE,
                DeviceQueryServiceLogConstant.DEVICE_ORGANIZATIONS_LISTING);
        // A deleted device counts, for the same reason as for one organization.
        List<UUID> organizationIds = deviceRepository.findOrganizationIdsWithAnyDeviceIncludingDeleted();
        // Record how many organizations that is.
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, DeviceQueryServiceLogConstant.DEVICE_ORGANIZATIONS_LISTED,
                organizationIds.size());
        return organizationIds;
    }

    /**
     * Finds the SecurityInfo answer of every Mac of the organization, by device ID. The device rules check all
     * Macs at once, so the answers are read in one query rather than one per Mac.
     */
    private Map<UUID, DeviceInventory> findSecurityInfoForEachMac(UUID organizationId) {
        List<DeviceInventory> securityInfos = deviceInventoryRepository.findByOrganizationIdAndKind(organizationId,
                DeviceInventoryKind.SECURITY_INFO);
        Map<UUID, DeviceInventory> securityInfoForEachMac = new HashMap<>();
        // A Mac holds at most one SecurityInfo answer, so each answer is filed under its own device.
        for (DeviceInventory securityInfo : securityInfos) {
            securityInfoForEachMac.put(securityInfo.getDeviceId(), securityInfo);
        }
        return securityInfoForEachMac;
    }
}
