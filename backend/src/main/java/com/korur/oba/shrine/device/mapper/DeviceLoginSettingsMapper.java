package com.korur.oba.shrine.device.mapper;

// 1. Framework-level
import org.springframework.stereotype.Component;

// 3. Java SDK
import java.util.LinkedHashMap;
import java.util.Map;

// 4. Internal
import com.korur.oba.shrine.device.constant.DeviceLoginSettingsConstant;
import com.korur.oba.shrine.device.dto.response.DeviceLoginSettingsResponse;
import com.korur.oba.shrine.device.entity.DeviceLoginSettings;

/**
 * Purpose:
 * Maps an organization's Mac login settings to the admin API and the audit log.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-22
 * @updated 2026-12-24
 */
@Component
public class DeviceLoginSettingsMapper {

    /**
     * Purpose:
     * Maps the settings to the admin API response, with the version a change must send back.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-24
     * @param settings the stored settings
     * @return the response
     */
    public DeviceLoginSettingsResponse toResponse(DeviceLoginSettings settings) {
        return DeviceLoginSettingsResponse.builder()
                .issuer(settings.getIssuer())
                .teamId(settings.getTeamId())
                .version(settings.getVersion())
                .build();
    }

    /**
     * Purpose:
     * Maps the settings to the values of their audit row.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-24
     * @param settings the settings
     * @return the audited values, in a fixed order
     */
    public Map<String, Object> toAuditValues(DeviceLoginSettings settings) {
        Map<String, Object> values = new LinkedHashMap<>();
        values.put(DeviceLoginSettingsConstant.AUDIT_FIELD_ISSUER, settings.getIssuer());
        values.put(DeviceLoginSettingsConstant.AUDIT_FIELD_TEAM_ID, settings.getTeamId());
        return values;
    }
}
