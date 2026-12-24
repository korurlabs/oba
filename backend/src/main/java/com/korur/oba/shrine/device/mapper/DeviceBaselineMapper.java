package com.korur.oba.shrine.device.mapper;

// 1. Framework-level
import org.springframework.stereotype.Component;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

// 4. Internal
import com.korur.oba.connect.notification.dto.EmailRequest;
import com.korur.oba.connect.notification.enums.EmailTemplateType;
import com.korur.oba.connect.outbox.dto.OutboxCreateDTO;
import com.korur.oba.connect.outbox.enums.ConnectOutboxSystem;
import com.korur.oba.connect.outbox.enums.OutboxEventType;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.device.constant.DeviceBaselineConstant;
import com.korur.oba.shrine.device.constant.service.DeviceBaselineQueryServiceLogConstant;
import com.korur.oba.shrine.device.dto.DeviceBaselineEntry;
import com.korur.oba.shrine.device.dto.request.DeviceBaselineUpdateRequest;
import com.korur.oba.shrine.device.dto.response.DeviceBaselineResponse;
import com.korur.oba.shrine.device.entity.DeviceBaseline;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.identity.entity.embedded.UserProfile;
import com.korur.oba.shrine.identity.service.UserQueryService;

/**
 * Purpose:
 * Builds the effective device baseline other domains read: from the organization's row, or from the defaults.
 * Also builds the admin API response, the audit values and the OWNER email of a baseline change, and the row an
 * OWNER's change writes.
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

    private final UserQueryService userQueryService;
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
     * and when. The editor is looked up with their name, a person who left included, so the Policy tab shows
     * who made the change without a second request.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-22
     * @param baseline the organization's baseline row
     * @return the response
     */
    public DeviceBaselineResponse toResponse(DeviceBaseline baseline) {
        // The person who changed the baseline last, kept after they left the organization
        UserProfile editorProfile = findEditorProfile(baseline);

        return DeviceBaselineResponse.builder()
                .fileVaultRequired(baseline.isFileVaultRequired())
                .firewallEnabled(baseline.isFirewallEnabled())
                .screenLockSeconds(baseline.getScreenLockSeconds())
                .minimumPasswordLength(baseline.getMinimumPasswordLength())
                .updateDeadlineDays(baseline.getUpdateDeadlineDays())
                .minimumMacosVersion(baseline.getMinimumMacosVersion())
                .updatedAt(baseline.getUpdatedAt())
                .updatedById(baseline.getUpdatedByUserId())
                .updatedByFirstName(editorProfile.getFirstName())
                .updatedByLastName(editorProfile.getLastName())
                .version(baseline.getVersion())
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
                .updatedById(null)
                .updatedByFirstName(null)
                .updatedByLastName(null)
                .version(DeviceBaselineConstant.DEFAULTS_VERSION)
                .build();
    }

    /**
     * Purpose:
     * Maps the baseline in force before a change to the old values of its audit row.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-22
     * @param baseline the effective baseline before the change, the defaults included
     * @return the audit values
     */
    public Map<String, Object> toAuditValues(DeviceBaselineEntry baseline) {
        Map<String, Object> values = new LinkedHashMap<>();
        values.put(DeviceBaselineConstant.AUDIT_FIELD_FILEVAULT_REQUIRED, baseline.fileVaultRequired());
        values.put(DeviceBaselineConstant.AUDIT_FIELD_FIREWALL_ENABLED, baseline.firewallEnabled());
        values.put(DeviceBaselineConstant.AUDIT_FIELD_SCREEN_LOCK_SECONDS, baseline.screenLockSeconds());
        values.put(DeviceBaselineConstant.AUDIT_FIELD_MINIMUM_PASSWORD_LENGTH, baseline.minimumPasswordLength());
        values.put(DeviceBaselineConstant.AUDIT_FIELD_UPDATE_DEADLINE_DAYS, baseline.updateDeadlineDays());
        values.put(DeviceBaselineConstant.AUDIT_FIELD_MINIMUM_MACOS_VERSION, baseline.minimumMacosVersion());
        return values;
    }

    /**
     * Purpose:
     * Maps the requested baseline to the new values of its audit row.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-22
     * @param request the baseline the OWNER set
     * @return the audit values
     */
    public Map<String, Object> toRequestedAuditValues(DeviceBaselineUpdateRequest request) {
        Map<String, Object> values = new LinkedHashMap<>();
        values.put(DeviceBaselineConstant.AUDIT_FIELD_FILEVAULT_REQUIRED, request.fileVaultRequired());
        values.put(DeviceBaselineConstant.AUDIT_FIELD_FIREWALL_ENABLED, request.firewallEnabled());
        values.put(DeviceBaselineConstant.AUDIT_FIELD_SCREEN_LOCK_SECONDS, request.screenLockSeconds());
        values.put(DeviceBaselineConstant.AUDIT_FIELD_MINIMUM_PASSWORD_LENGTH, request.minimumPasswordLength());
        values.put(DeviceBaselineConstant.AUDIT_FIELD_UPDATE_DEADLINE_DAYS, request.updateDeadlineDays());
        values.put(DeviceBaselineConstant.AUDIT_FIELD_MINIMUM_MACOS_VERSION, request.minimumMacosVersion());
        return values;
    }

    /**
     * Purpose:
     * Maps a baseline change to the outbox event of the email to one OWNER, naming who changed it.
     *
     * Bigger picture:
     * A change sets what every managed Mac must meet, so every OWNER learns of it, also of one made by a stolen
     * session. The Macs get it when they next connect; the minimum macOS version only sets their update target.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-22
     * @param ownerEmail the OWNER's email address
     * @param actor      the OWNER who changed the baseline
     * @return the outbox event
     */
    public OutboxCreateDTO toBaselineChangedEmail(String ownerEmail, User actor) {
        Map<String, String> variables = new LinkedHashMap<>();
        variables.put(DeviceBaselineConstant.EMAIL_VARIABLE_CHANGED_BY, actor.getEmail());
        EmailRequest emailRequest = new EmailRequest(null, List.of(ownerEmail),
                EmailTemplateType.DEVICE_BASELINE_CHANGED, variables, null);
        return new OutboxCreateDTO(emailRequest, OutboxEventType.ULAK_DEVICE_OWNER_EMAIL,
                ConnectOutboxSystem.NOTIFICATION);
    }

    /**
     * Purpose:
     * Maps an organization's first baseline change to its new row, field by field. The service sets who made the
     * change; the version starts at 1 on its own.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-22
     * @param organizationId the organization whose Macs follow the baseline
     * @param request        the baseline the OWNER set
     * @return the new row, not yet stored
     */
    public DeviceBaseline toEntity(UUID organizationId, DeviceBaselineUpdateRequest request) {
        return DeviceBaseline.builder()
                .organizationId(organizationId)
                .fileVaultRequired(request.fileVaultRequired())
                .firewallEnabled(request.firewallEnabled())
                .screenLockSeconds(request.screenLockSeconds())
                .minimumPasswordLength(request.minimumPasswordLength())
                .updateDeadlineDays(request.updateDeadlineDays())
                .minimumMacosVersion(request.minimumMacosVersion())
                .build();
    }

    /**
     * Purpose:
     * Overwrites the organization's stored baseline with the one the OWNER sent, field by field. The service sets
     * who made the change; the version is checked before and raised by Hibernate on save, never copied.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-22
     * @param baseline the organization's stored row
     * @param request  the baseline the OWNER set
     */
    public void updateEntity(DeviceBaseline baseline, DeviceBaselineUpdateRequest request) {
        baseline.setFileVaultRequired(request.fileVaultRequired());
        baseline.setFirewallEnabled(request.firewallEnabled());
        baseline.setScreenLockSeconds(request.screenLockSeconds());
        baseline.setMinimumPasswordLength(request.minimumPasswordLength());
        baseline.setUpdateDeadlineDays(request.updateDeadlineDays());
        baseline.setMinimumMacosVersion(request.minimumMacosVersion());
    }

    // Only a baseline with a recorded editor is looked up. With no editor recorded, an editor not found, or one
    // without a profile, an empty profile comes back, so the response carries null names.
    private UserProfile findEditorProfile(DeviceBaseline baseline) {
        UUID editorId = baseline.getUpdatedByUserId();
        if (editorId == null) {
            return new UserProfile();
        }
        List<User> editors = userQueryService.getUserEntitiesByIdsIncludingDeleted(baseline.getOrganizationId(),
                List.of(editorId));
        if (editors.isEmpty()) {
            return new UserProfile();
        }
        UserProfile profile = editors.get(0).getProfile();
        if (profile == null) {
            return new UserProfile();
        }
        return profile;
    }
}
