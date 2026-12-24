package com.korur.oba.shrine.device.service.impl;

// 1. Framework-level
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

// 4. Internal
import static com.korur.oba.shrine.device.constant.service.DevicePostureQueryServiceLogConstant.*;

import com.korur.oba.apps.kazan.compliance.dto.internal.ComplianceDeviceFindingInternal;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceDeviceRuleOutcome;
import com.korur.oba.apps.kazan.compliance.service.ComplianceDeviceFindingQueryService;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.device.dto.DevicePostureVerdict;
import com.korur.oba.shrine.device.dto.request.DevicePostureCheckRequest;
import com.korur.oba.shrine.device.dto.request.DevicePostureCheckRequest.DevicePostureCheckDevice;
import com.korur.oba.shrine.device.dto.response.DevicePostureCheckResponse;
import com.korur.oba.shrine.device.entity.Device;
import com.korur.oba.shrine.device.enums.DeviceStatus;
import com.korur.oba.shrine.device.mapper.DeviceMapper;
import com.korur.oba.shrine.device.repository.DeviceRepository;
import com.korur.oba.shrine.device.service.DevicePostureQueryService;

/**
 * Purpose:
 * Scores the devices Cloudflare asks about from Kazan's verdict; see {@link DevicePostureQueryService}.
 *
 * Bigger picture:
 * Kazan's verdict on a Mac is the outcomes of its latest check, read through
 * {@link ComplianceDeviceFindingQueryService#getLatestRuleOutcomesByDeviceId}, and its open findings, read through
 * {@link ComplianceDeviceFindingQueryService#getOpenFindingsBySerialNumber}. Open findings alone never prove a Mac
 * compliant: a Mac never checked, an UNKNOWN outcome and a FAIL whose ticket could not be reported all leave none, so
 * silence never passes. Serial numbers and emails never reach the log, only counts.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-24
 * @updated 2026-12-24
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class DevicePostureQueryServiceImpl implements DevicePostureQueryService {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(DevicePostureQueryServiceImpl.class);

    private final DeviceRepository deviceRepository;
    private final ComplianceDeviceFindingQueryService complianceDeviceFindingQueryService;
    private final DeviceMapper deviceMapper;
    private final LoggingService loggingService;

    @Override
    public DevicePostureCheckResponse checkDevices(UUID organizationId, DevicePostureCheckRequest request) {
        // Record how many devices Cloudflare asks about, never their serial numbers
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DEVICES_SCORING, request.devices().size());
        // The serial numbers Cloudflare reported; a device without one can match no Mac
        Set<String> reportedSerialNumbers = selectReportedSerialNumbers(request.devices());
        // The organization's live Macs among them, in one query; a Mac of another organization never matches
        List<Device> organizationMacs = deviceRepository.findByOrganizationIdAndSerialNumberIn(organizationId,
                reportedSerialNumbers);
        // Each matched Mac by its serial number, which Cloudflare's devices are matched by
        Map<String, Device> macsBySerialNumber = indexMacsBySerialNumber(organizationMacs);
        // The device ids of the matched Macs, which Kazan keys their checks by
        List<UUID> organizationMacIds = selectMacIds(organizationMacs);
        // Kazan's open findings of the matched Macs, in one query
        Map<String, List<ComplianceDeviceFindingInternal>> openFindingsBySerialNumber =
                complianceDeviceFindingQueryService.getOpenFindingsBySerialNumber(organizationId,
                        macsBySerialNumber.keySet());
        // The outcomes of each matched Mac's latest Kazan check, in one query; a Mac never checked has none
        Map<UUID, List<ComplianceDeviceRuleOutcome>> latestOutcomesByMacId =
                complianceDeviceFindingQueryService.getLatestRuleOutcomesByDeviceId(organizationId,
                        organizationMacIds);
        // The matched Macs that pass: enrolled, every rule of the latest check passed, no open finding
        Set<UUID> passingMacIds = selectPassingMacIds(organizationMacs, openFindingsBySerialNumber,
                latestOutcomesByMacId);
        // The verdict on every device Cloudflare listed, in the order listed
        List<DevicePostureVerdict> verdicts = buildVerdicts(request.devices(), macsBySerialNumber, passingMacIds);
        // Cloudflare's answer, one score per device
        DevicePostureCheckResponse response = deviceMapper.toPostureCheckResponse(verdicts);
        // Record how many devices were asked about and how many matched a Mac
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DEVICES_SCORED, request.devices().size(),
                organizationMacs.size());
        return response;
    }

    /**
     * Purpose:
     * Collects the serial numbers Cloudflare reported, leaving out blank ones.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-24
     * @updated 2026-12-24
     * @param devices the devices Cloudflare listed
     * @return the distinct non-blank serial numbers
     */
    private Set<String> selectReportedSerialNumbers(List<DevicePostureCheckDevice> devices) {
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, STEP_STARTING, "selectReportedSerialNumbers");
        Set<String> reportedSerialNumbers = new HashSet<>();
        // A blank serial number is Cloudflare's way of saying the device has none
        for (DevicePostureCheckDevice device : devices) {
            // Keep only a serial number a Mac could have
            if (device.serialNumber() != null && !device.serialNumber().isBlank()) {
                reportedSerialNumbers.add(device.serialNumber());
            }
        }
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, STEP_FINISHED, "selectReportedSerialNumbers");
        return reportedSerialNumbers;
    }

    /**
     * Purpose:
     * Indexes the matched Macs by serial number, which is unique among an organization's live Macs.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-24
     * @updated 2026-12-24
     * @param organizationMacs the matched Macs
     * @return each Mac by its serial number
     */
    private Map<String, Device> indexMacsBySerialNumber(List<Device> organizationMacs) {
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, STEP_STARTING, "indexMacsBySerialNumber");
        Map<String, Device> macsBySerialNumber = new HashMap<>();
        // One entry per Mac
        for (Device mac : organizationMacs) {
            macsBySerialNumber.put(mac.getSerialNumber(), mac);
        }
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, STEP_FINISHED, "indexMacsBySerialNumber");
        return macsBySerialNumber;
    }

    /**
     * Purpose:
     * Collects the device ids of the matched Macs.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-24
     * @updated 2026-12-24
     * @param organizationMacs the matched Macs
     * @return the device id of each Mac
     */
    private List<UUID> selectMacIds(List<Device> organizationMacs) {
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, STEP_STARTING, "selectMacIds");
        List<UUID> organizationMacIds = new ArrayList<>();
        // One id per Mac
        for (Device mac : organizationMacs) {
            organizationMacIds.add(mac.getId());
        }
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, STEP_FINISHED, "selectMacIds");
        return organizationMacIds;
    }

    /**
     * Purpose:
     * Selects the matched Macs that pass Cloudflare's posture rule.
     *
     * Bigger picture:
     * A Mac passes only when it is ENROLLED, Kazan has checked it, every outcome of its latest check is PASS and it
     * holds no open finding. A FAIL fails it even when its ticket was never opened, and an UNKNOWN fails it because a
     * rule that could not be judged has not been met: device rules have no outcome that may stay unjudged and pass.
     * A Mac missing from Kazan's findings answer fails as well, so nothing unread counts as clean.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-24
     * @updated 2026-12-24
     * @param organizationMacs           the matched Macs
     * @param openFindingsBySerialNumber the open findings of the matched Macs by serial number
     * @param latestOutcomesByMacId      the outcomes of each matched Mac's latest check by its device id
     * @return the device ids of the passing Macs
     */
    private Set<UUID> selectPassingMacIds(List<Device> organizationMacs,
            Map<String, List<ComplianceDeviceFindingInternal>> openFindingsBySerialNumber,
            Map<UUID, List<ComplianceDeviceRuleOutcome>> latestOutcomesByMacId) {
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, STEP_STARTING, "selectPassingMacIds");
        Set<UUID> passingMacIds = new HashSet<>();
        for (Device mac : organizationMacs) {
            List<ComplianceDeviceFindingInternal> openFindings = openFindingsBySerialNumber.get(mac.getSerialNumber());
            List<ComplianceDeviceRuleOutcome> latestOutcomes = latestOutcomesByMacId.get(mac.getId());
            // Only an enrolled Mac Kazan has checked and holds no open finding for can pass
            if (mac.getStatus() != DeviceStatus.ENROLLED || latestOutcomes == null || latestOutcomes.isEmpty()
                    || openFindings == null || !openFindings.isEmpty()) {
                continue;
            }
            // Every rule of the latest check must have passed: a FAIL or an UNKNOWN fails the Mac
            if (!latestOutcomes.contains(ComplianceDeviceRuleOutcome.FAIL)
                    && !latestOutcomes.contains(ComplianceDeviceRuleOutcome.UNKNOWN)) {
                passingMacIds.add(mac.getId());
            }
        }
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, STEP_FINISHED, "selectPassingMacIds");
        return passingMacIds;
    }

    /**
     * Purpose:
     * Gives every listed device its verdict and the Ulak device it matched.
     *
     * Bigger picture:
     * A device no Mac of the organization matches gets no Ulak device and fails, so Cloudflare's own rule sees a
     * failing, unknown device. A matched Mac passes only when it is among the passing Macs.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-24
     * @updated 2026-12-24
     * @param devices            the devices Cloudflare listed
     * @param macsBySerialNumber the matched Macs by serial number
     * @param passingMacIds      the device ids of the matched Macs that pass
     * @return the verdict on each device, in the order listed
     */
    private List<DevicePostureVerdict> buildVerdicts(List<DevicePostureCheckDevice> devices,
            Map<String, Device> macsBySerialNumber, Set<UUID> passingMacIds) {
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, STEP_STARTING, "buildVerdicts");
        List<DevicePostureVerdict> verdicts = new ArrayList<>();
        // One verdict per device Cloudflare listed
        for (DevicePostureCheckDevice device : devices) {
            Device mac = macsBySerialNumber.get(device.serialNumber());
            // A device no Mac of the organization matches is unknown to Ulak and fails
            if (mac == null) {
                verdicts.add(new DevicePostureVerdict(device.deviceId(), null, false));
                continue;
            }
            verdicts.add(new DevicePostureVerdict(device.deviceId(), mac.getId(), passingMacIds.contains(mac.getId())));
        }
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, STEP_FINISHED, "buildVerdicts");
        return verdicts;
    }
}
