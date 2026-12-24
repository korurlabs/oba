package com.korur.oba.shrine.device.service.impl;

// 1. Framework-level
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.dto.internal.ComplianceDeviceFindingInternal;
import com.korur.oba.apps.kazan.compliance.service.ComplianceDeviceFindingQueryService;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.device.constant.service.DeviceFindingQueryServiceLogConstant;
import com.korur.oba.shrine.device.dto.DeviceFindingsEntry;
import com.korur.oba.shrine.device.dto.request.DeviceFindingQueryRequest;
import com.korur.oba.shrine.device.dto.response.DeviceComplianceResponse;
import com.korur.oba.shrine.device.entity.Device;
import com.korur.oba.shrine.device.mapper.DeviceFindingMapper;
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
    private final ComplianceDeviceFindingQueryService complianceDeviceFindingQueryService;
    private final DeviceFindingMapper deviceFindingMapper;
    private final LoggingService loggingService;

    @Override
    public DeviceComplianceResponse getDeviceFindings(UUID organizationId, UUID deviceId) {
        // Record which Mac's findings are asked for.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE,
                DeviceFindingQueryServiceLogConstant.DEVICE_FINDINGS_READING, deviceId);
        // A device of another organization answers like a missing one, so its id reveals nothing.
        Device device = deviceValidator.ensureDeviceExists(organizationId, deviceId);
        // Kazan knows a Mac by its serial number and keeps its findings as open tickets.
        Map<String, List<ComplianceDeviceFindingInternal>> findingsOfTheMac = complianceDeviceFindingQueryService
                .getOpenFindingsBySerialNumber(organizationId, List.of(device.getSerialNumber()));
        // Put together what the device page shows: the open findings and how many there are.
        DeviceComplianceResponse compliance = deviceFindingMapper.toComplianceResponse(
                new DeviceFindingsEntry(device, findingsOfTheMac.get(device.getSerialNumber())));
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
        // Kazan knows each Mac by its serial number.
        List<String> serialNumbers = selectSerialNumbers(organizationDevices);
        // Read the open findings of every Mac in one call, so the list costs one query however long the page is.
        Map<String, List<ComplianceDeviceFindingInternal>> findingsOfEachMac = complianceDeviceFindingQueryService
                .getOpenFindingsBySerialNumber(organizationId, serialNumbers);
        // Put together the compliance of each Mac, the summary its row shows.
        List<DeviceComplianceResponse> complianceRows = buildComplianceRows(organizationDevices, findingsOfEachMac);
        // Record how many Macs were answered.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DeviceFindingQueryServiceLogConstant.FINDINGS_LISTED,
                request.getDeviceIds().size(), complianceRows.size());
        return complianceRows;
    }

    /** The serial number of each Mac, which Kazan knows it by. */
    private List<String> selectSerialNumbers(List<Device> devices) {
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DeviceFindingQueryServiceLogConstant.STEP_STARTING,
                "selectSerialNumbers");
        List<String> serialNumbers = new ArrayList<>();
        // Take the serial number of every Mac.
        for (Device device : devices) {
            serialNumbers.add(device.getSerialNumber());
        }
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DeviceFindingQueryServiceLogConstant.STEP_FINISHED,
                "selectSerialNumbers");
        return serialNumbers;
    }

    /** The compliance of each Mac with the open findings Kazan holds for its serial number. */
    private List<DeviceComplianceResponse> buildComplianceRows(
            List<Device> devices, Map<String, List<ComplianceDeviceFindingInternal>> findingsOfEachMac) {
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DeviceFindingQueryServiceLogConstant.STEP_STARTING,
                "buildComplianceRows");
        List<DeviceComplianceResponse> rows = new ArrayList<>();
        // Describe every Mac; Kazan answers a list for every serial number, empty when the Mac has no finding.
        for (Device device : devices) {
            rows.add(deviceFindingMapper.toComplianceResponse(
                    new DeviceFindingsEntry(device, findingsOfEachMac.get(device.getSerialNumber()))));
        }
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DeviceFindingQueryServiceLogConstant.STEP_FINISHED,
                "buildComplianceRows");
        return rows;
    }
}
