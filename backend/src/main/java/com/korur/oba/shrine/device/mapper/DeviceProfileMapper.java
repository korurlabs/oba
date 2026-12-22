package com.korur.oba.shrine.device.mapper;

// 1. Framework-level
import org.springframework.stereotype.Component;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.ArrayList;
import java.util.List;

// 4. Internal
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.device.constant.service.DeviceProfileStatusQueryServiceLogConstant;
import com.korur.oba.shrine.device.dto.DeviceProfileStatusEntry;
import com.korur.oba.shrine.device.dto.response.DeviceProfileStatusResponse;

/**
 * Purpose:
 * Builds the responses of the organization's device profiles.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-22
 * @updated 2026-12-22
 */
@Component
@RequiredArgsConstructor
public class DeviceProfileMapper {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(DeviceProfileMapper.class);

    private final LoggingService loggingService;

    /**
     * Purpose:
     * Maps where each expected profile stands on a Mac to the rows of its device page, in the given order.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-22
     * @param statuses where each expected profile stands on the Mac
     * @return one row per profile
     */
    public List<DeviceProfileStatusResponse> toStatusResponses(List<DeviceProfileStatusEntry> statuses) {
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER,
                DeviceProfileStatusQueryServiceLogConstant.MAPPING_PROFILE_STATUSES, statuses.size());
        // One row per profile with its current version, its state on the Mac and the Mac's install record.
        List<DeviceProfileStatusResponse> rows = buildStatusRows(statuses);
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER,
                DeviceProfileStatusQueryServiceLogConstant.PROFILE_STATUSES_MAPPED, rows.size());
        return rows;
    }

    /** One row per profile, in the order the statuses come; a profile never queued has no install values. */
    private List<DeviceProfileStatusResponse> buildStatusRows(List<DeviceProfileStatusEntry> statuses) {
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, DeviceProfileStatusQueryServiceLogConstant.STEP_STARTING,
                "buildStatusRows");
        List<DeviceProfileStatusResponse> rows = new ArrayList<>();
        // Describe every profile expected on the Mac.
        for (DeviceProfileStatusEntry status : statuses) {
            DeviceProfileStatusResponse.DeviceProfileStatusResponseBuilder row = DeviceProfileStatusResponse.builder()
                    .profileId(status.profile().getId())
                    .identifier(status.profile().getIdentifier())
                    .displayName(status.profile().getDisplayName())
                    .version(status.profile().getVersion())
                    .state(status.state())
                    .reportedAt(status.reportedAt());
            // Only a profile Ulak queued for the Mac has an install status and a confirmed version.
            if (status.install() != null) {
                row.installStatus(status.install().getStatus());
                row.installedVersion(status.install().getInstalledVersion());
            }
            rows.add(row.build());
        }
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, DeviceProfileStatusQueryServiceLogConstant.STEP_FINISHED,
                "buildStatusRows");
        return rows;
    }
}
