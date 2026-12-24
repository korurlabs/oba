package com.korur.oba.shrine.device.service.impl;

// 1. Framework-level
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.device.constant.service.DeviceFindingQueryServiceLogConstant;
import com.korur.oba.shrine.device.dto.request.DeviceFindingQueryRequest;
import com.korur.oba.shrine.device.dto.response.DeviceComplianceResponse;
import com.korur.oba.shrine.device.entity.Device;
import com.korur.oba.shrine.device.mapper.DeviceMapper;
import com.korur.oba.shrine.device.repository.DeviceRepository;
import com.korur.oba.shrine.device.service.DeviceFindingQueryService;
import com.korur.oba.shrine.device.validator.DeviceValidator;

/**
 * Purpose:
 * Reads the open Kazan findings of the organization's Macs; see {@link DeviceFindingQueryService}.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-24
 * @updated 2026-12-24
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class DeviceFindingQueryServiceImpl implements DeviceFindingQueryService {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(DeviceFindingQueryServiceImpl.class);

    private final DeviceRepository deviceRepository;
    private final DeviceValidator deviceValidator;
    private final DeviceMapper deviceMapper;
    private final LoggingService loggingService;

    @Override
    public DeviceComplianceResponse getDeviceFindings(UUID organizationId, UUID deviceId) {
        // Record which Mac's findings are asked for.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE,
                DeviceFindingQueryServiceLogConstant.DEVICE_FINDINGS_READING, deviceId);
        // A device of another organization answers like a missing one, so its id reveals nothing.
        Device device = deviceValidator.ensureDeviceExists(organizationId, deviceId);
        // Put together what the device page shows: the open findings Kazan holds and how many there are.
        DeviceComplianceResponse compliance = deviceMapper.toComplianceResponse(device);
        // Record how many open findings the Mac has.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE,
                DeviceFindingQueryServiceLogConstant.DEVICE_FINDINGS_READ, deviceId, compliance.openFindingCount());
        return compliance;
    }

    @Override
    public List<DeviceComplianceResponse> listDeviceFindings(UUID organizationId, DeviceFindingQueryRequest request) {
        // Record how many Macs the list asks about.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DeviceFindingQueryServiceLogConstant.FINDINGS_LISTING,
                request.getDeviceIds().size());
        // Only the organization's live Macs are answered; any other id is left out and reveals nothing.
        List<Device> organizationDevices = deviceRepository.findByOrganizationIdAndIdIn(organizationId,
                request.getDeviceIds());
        // Put together the compliance of each Mac, the summary its row shows, with one Kazan lookup for all.
        List<DeviceComplianceResponse> complianceRows = deviceMapper.toComplianceResponses(organizationDevices);
        // Record how many Macs were answered.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DeviceFindingQueryServiceLogConstant.FINDINGS_LISTED,
                request.getDeviceIds().size(), complianceRows.size());
        return complianceRows;
    }
}
