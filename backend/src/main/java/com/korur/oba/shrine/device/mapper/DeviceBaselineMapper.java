package com.korur.oba.shrine.device.mapper;

// 1. Framework-level
import org.springframework.stereotype.Component;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK

// 4. Internal
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.device.constant.DeviceBaselineConstant;
import com.korur.oba.shrine.device.constant.service.DeviceBaselineQueryServiceLogConstant;
import com.korur.oba.shrine.device.dto.DeviceBaselineEntry;
import com.korur.oba.shrine.device.dto.response.DeviceBaselineResponse;
import com.korur.oba.shrine.device.entity.DeviceBaseline;

/**
 * Purpose:
 * Builds the effective device baseline other domains read: from the organization's row, or from the defaults.
 * Also builds the admin API response.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-20
 * @updated 2026-12-22
 */
@Component
@RequiredArgsConstructor
public class DeviceBaselineMapper {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(DeviceBaselineMapper.class);

    private final LoggingService loggingService;

    /**
     * Purpose:
     * Builds the entry of the baseline the organization set, field by field.
     *
     * @param baseline the organization's baseline row
     * @return the entry, marked as not the defaults
     */
    public DeviceBaselineEntry toEntry(DeviceBaseline baseline) {
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, DeviceBaselineQueryServiceLogConstant.MAPPING_BASELINE,
                false);
        DeviceBaselineEntry entry = new DeviceBaselineEntry(baseline.isFileVaultRequired(),
                baseline.isFirewallEnabled(), baseline.getScreenLockSeconds(), baseline.getMinimumPasswordLength(),
                baseline.getUpdateDeadlineDays(), baseline.getMinimumMacosVersion(), false);
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, DeviceBaselineQueryServiceLogConstant.BASELINE_MAPPED);
        return entry;
    }

    /**
     * Purpose:
     * Builds the entry of the defaults, for an organization that has not set its own baseline.
     *
     * @return the defaults, marked as such
     */
    public DeviceBaselineEntry toDefaultEntry() {
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, DeviceBaselineQueryServiceLogConstant.MAPPING_BASELINE,
                true);
        DeviceBaselineEntry entry = new DeviceBaselineEntry(DeviceBaselineConstant.DEFAULT_FILEVAULT_REQUIRED,
                DeviceBaselineConstant.DEFAULT_FIREWALL_ENABLED, DeviceBaselineConstant.DEFAULT_SCREEN_LOCK_SECONDS,
                DeviceBaselineConstant.DEFAULT_MINIMUM_PASSWORD_LENGTH,
                DeviceBaselineConstant.DEFAULT_UPDATE_DEADLINE_DAYS,
                DeviceBaselineConstant.DEFAULT_MINIMUM_MACOS_VERSION, true);
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, DeviceBaselineQueryServiceLogConstant.BASELINE_MAPPED);
        return entry;
    }

    /**
     * Purpose:
     * Maps the organization's own baseline to the admin API response, field by field, with who changed it last
     * and when.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-22
     * @param baseline the organization's baseline row
     * @return the response
     */
    public DeviceBaselineResponse toResponse(DeviceBaseline baseline) {
        return DeviceBaselineResponse.builder()
                .fileVaultRequired(baseline.isFileVaultRequired())
                .firewallEnabled(baseline.isFirewallEnabled())
                .screenLockSeconds(baseline.getScreenLockSeconds())
                .minimumPasswordLength(baseline.getMinimumPasswordLength())
                .updateDeadlineDays(baseline.getUpdateDeadlineDays())
                .minimumMacosVersion(baseline.getMinimumMacosVersion())
                .updatedAt(baseline.getUpdatedAt())
                .updatedBy(baseline.getUpdatedByUserId())
                .build();
    }

    /**
     * Purpose:
     * Maps the defaults to the admin API response, for an organization that has not set its own baseline. The
     * defaults were never changed by anyone, so the change time and the editor stay null.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-22
     * @return the response of the defaults
     */
    public DeviceBaselineResponse toDefaultResponse() {
        return DeviceBaselineResponse.builder()
                .fileVaultRequired(DeviceBaselineConstant.DEFAULT_FILEVAULT_REQUIRED)
                .firewallEnabled(DeviceBaselineConstant.DEFAULT_FIREWALL_ENABLED)
                .screenLockSeconds(DeviceBaselineConstant.DEFAULT_SCREEN_LOCK_SECONDS)
                .minimumPasswordLength(DeviceBaselineConstant.DEFAULT_MINIMUM_PASSWORD_LENGTH)
                .updateDeadlineDays(DeviceBaselineConstant.DEFAULT_UPDATE_DEADLINE_DAYS)
                .minimumMacosVersion(DeviceBaselineConstant.DEFAULT_MINIMUM_MACOS_VERSION)
                .updatedAt(null)
                .updatedBy(null)
                .build();
    }
}
