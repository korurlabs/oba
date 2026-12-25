package com.korur.oba.shrine.device.mapper;

// 1. Framework-level
import org.springframework.stereotype.Component;

// 3. Java SDK
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

// 4. Internal
import com.korur.oba.shrine.device.constant.DeviceLoginSettingsConstant;
import com.korur.oba.shrine.device.dto.request.DeviceLoginSettingsUpdateRequest;
import com.korur.oba.shrine.device.dto.response.DeviceLoginSettingsResponse;
import com.korur.oba.shrine.device.entity.DeviceLoginSettings;

/**
 * Purpose:
 * Maps an organization's Mac login settings between the admin API, the stored row and the audit log.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-22
 * @updated 2026-12-25
 */
@Component
public class DeviceLoginSettingsMapper {

    /**
     * Purpose:
     * Maps an organization's first save to its new row, field by field. The version starts at 1 on its own.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-25
     * @updated 2026-12-25
     * @param organizationId the organization whose Macs sign in there
     * @param request        the settings the OWNER saved
     * @return the new row, not yet stored
     */
    public DeviceLoginSettings toEntity(UUID organizationId, DeviceLoginSettingsUpdateRequest request) {
        return DeviceLoginSettings.builder()
                .organizationId(organizationId)
                .issuer(request.issuer())
                .teamId(request.teamId())
                .build();
    }

    /**
     * Purpose:
     * Overwrites the organization's stored settings with the ones the OWNER saved, field by field. The version is
     * checked before and raised by Hibernate at the flush, never copied.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-25
     * @updated 2026-12-25
     * @param settings the organization's stored row
     * @param request  the settings the OWNER saved
     */
    public void updateEntity(DeviceLoginSettings settings, DeviceLoginSettingsUpdateRequest request) {
        settings.setIssuer(request.issuer());
        settings.setTeamId(request.teamId());
    }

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
