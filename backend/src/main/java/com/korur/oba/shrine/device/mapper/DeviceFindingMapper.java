package com.korur.oba.shrine.device.mapper;

// 1. Framework-level
import org.springframework.stereotype.Component;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.ArrayList;
import java.util.List;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.dto.internal.ComplianceDeviceFindingInternal;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.device.constant.service.DeviceFindingQueryServiceLogConstant;
import com.korur.oba.shrine.device.dto.DeviceFindingsEntry;
import com.korur.oba.shrine.device.dto.response.DeviceComplianceResponse;
import com.korur.oba.shrine.device.dto.response.embedded.DeviceFindingEmbeddedResponse;

/**
 * Purpose:
 * Maps a Mac with its open Kazan findings to the compliance the device list and the device page show.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-24
 * @updated 2026-12-24
 */
@Component
@RequiredArgsConstructor
public class DeviceFindingMapper {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(DeviceFindingMapper.class);

    private final LoggingService loggingService;

    /**
     * Purpose:
     * Maps a Mac with its open findings to its compliance, the findings in the given order.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-24
     * @updated 2026-12-24
     * @param entry the Mac with its open findings
     * @return the compliance of the Mac
     */
    public DeviceComplianceResponse toComplianceResponse(DeviceFindingsEntry entry) {
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, DeviceFindingQueryServiceLogConstant.MAPPING_COMPLIANCE,
                entry.device().getId());
        // One row per open finding, with what the page needs to link to its Kazan ticket.
        List<DeviceFindingEmbeddedResponse> openFindings = buildFindingRows(entry.openFindings());
        // Put the Mac, the summary and the rows together.
        DeviceComplianceResponse compliance = DeviceComplianceResponse.builder()
                .deviceId(entry.device().getId())
                // The count is the summary the device list shows for the Mac.
                .openFindingCount(openFindings.size())
                .openFindings(openFindings)
                .build();
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, DeviceFindingQueryServiceLogConstant.COMPLIANCE_MAPPED,
                entry.device().getId(), compliance.openFindingCount());
        return compliance;
    }

    /** One row per open finding, in the order the findings come. */
    private List<DeviceFindingEmbeddedResponse> buildFindingRows(List<ComplianceDeviceFindingInternal> findings) {
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, DeviceFindingQueryServiceLogConstant.STEP_STARTING,
                "buildFindingRows");
        List<DeviceFindingEmbeddedResponse> rows = new ArrayList<>();
        // Describe every open finding of the Mac.
        for (ComplianceDeviceFindingInternal finding : findings) {
            rows.add(DeviceFindingEmbeddedResponse.builder()
                    .ticketKey(finding.ticketKey())
                    .title(finding.title())
                    .ruleKey(finding.ruleKey())
                    .priority(finding.priority())
                    .openedAt(finding.openedAt())
                    .build());
        }
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, DeviceFindingQueryServiceLogConstant.STEP_FINISHED,
                "buildFindingRows");
        return rows;
    }
}
