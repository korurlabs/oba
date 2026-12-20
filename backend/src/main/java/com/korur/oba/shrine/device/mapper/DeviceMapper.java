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
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.device.constant.DeviceConstant;
import com.korur.oba.shrine.device.constant.service.DeviceServiceLogConstant;
import com.korur.oba.shrine.device.dto.response.DeviceOwnerResponse;
import com.korur.oba.shrine.device.dto.response.embedded.DeviceOwnerEmbeddedResponse;
import com.korur.oba.shrine.device.entity.Device;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.identity.entity.embedded.UserProfile;
import com.korur.oba.shrine.identity.service.UserQueryService;

/**
 * Builds the responses and audit values of a managed Mac. The owner is read through
 * {@link UserQueryService}, inside the caller's transaction, so it matches the device.
 */
@Component
@RequiredArgsConstructor
public class DeviceMapper {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(DeviceMapper.class);

    private final UserQueryService userQueryService;
    private final LoggingService loggingService;

    /**
     * Maps a device to who uses it: the assigned owner and the owner the Mac reports. An owner whose user
     * no longer exists keeps the id without names, so the admin sees an owner is set.
     */
    public DeviceOwnerResponse toOwnerResponse(Device device) {
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, DeviceServiceLogConstant.MAPPING_OWNER, device.getId());

        // The person an admin assigned, with the names their profile holds
        DeviceOwnerEmbeddedResponse owner = buildOwner(device.getOwnerUserId());

        DeviceOwnerResponse response = DeviceOwnerResponse.builder()
                .deviceId(device.getId())
                .serialNumber(device.getSerialNumber())
                .owner(owner)
                .suggestedOwnerEmail(device.getSuggestedOwnerEmail())
                .build();

        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, DeviceServiceLogConstant.OWNER_MAPPED, device.getId(),
                owner != null);
        return response;
    }

    /**
     * The facts an owner change records in the audit trail: the Mac's serial and its owner. The reported
     * email is left out: it is the Mac's claim, not the admin's decision the row records.
     */
    public Map<String, Object> toOwnerAuditValues(Device device) {
        Map<String, Object> values = new LinkedHashMap<>();
        values.put(DeviceConstant.AUDIT_FIELD_SERIAL_NUMBER, device.getSerialNumber());
        values.put(DeviceConstant.AUDIT_FIELD_OWNER_USER_ID, device.getOwnerUserId());
        return values;
    }

    /**
     * Builds the owner of a device from its user, or null when no owner is assigned.
     */
    private DeviceOwnerEmbeddedResponse buildOwner(UUID ownerUserId) {
        if (ownerUserId == null) {
            return null;
        }
        DeviceOwnerEmbeddedResponse.DeviceOwnerEmbeddedResponseBuilder owner =
                DeviceOwnerEmbeddedResponse.builder().id(ownerUserId);
        List<User> users = userQueryService.getUserEntitiesByIds(List.of(ownerUserId));
        if (users.isEmpty()) {
            return owner.build();
        }
        User user = users.getFirst();
        owner.email(user.getEmail());
        UserProfile profile = user.getProfile();
        if (profile != null) {
            owner.firstName(profile.getFirstName());
            owner.lastName(profile.getLastName());
        }
        return owner.build();
    }
}
