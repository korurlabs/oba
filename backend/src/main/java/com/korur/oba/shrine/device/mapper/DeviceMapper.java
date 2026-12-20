package com.korur.oba.shrine.device.mapper;

// 1. Framework-level
import org.springframework.stereotype.Component;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.UUID;

// 4. Internal
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.device.constant.DeviceConstant;
import com.korur.oba.shrine.device.constant.service.DeviceServiceLogConstant;
import com.korur.oba.shrine.device.dto.response.DeviceListResponse;
import com.korur.oba.shrine.device.dto.response.DeviceOwnerResponse;
import com.korur.oba.shrine.device.dto.response.embedded.DeviceOwnerEmbeddedResponse;
import com.korur.oba.shrine.device.entity.Device;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.identity.entity.embedded.UserProfile;
import com.korur.oba.shrine.identity.service.UserQueryService;

/**
 * Builds the responses and audit values of a managed Mac. Owners are read through
 * {@link UserQueryService} in one lookup per call, inside the caller's transaction, so they match the
 * devices and a page of the list costs one query for its owners however many it shows.
 */
@Component
@RequiredArgsConstructor
public class DeviceMapper {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(DeviceMapper.class);

    private final UserQueryService userQueryService;
    private final LoggingService loggingService;

    /**
     * Maps a page of devices to the rows of the device list, in the given order. An owner whose user no
     * longer exists keeps the id without names, so the admin sees an owner is set.
     */
    public List<DeviceListResponse> toListResponses(List<Device> devices) {
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, DeviceServiceLogConstant.MAPPING_LIST, devices.size());

        // The assigned owners of every Mac on the page, read in one lookup
        Map<UUID, DeviceOwnerEmbeddedResponse> ownersById = buildOwnersById(devices);

        // One row per Mac with its owner
        List<DeviceListResponse> rows = buildListRows(devices, ownersById);

        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, DeviceServiceLogConstant.LIST_MAPPED, rows.size(),
                ownersById.size());
        return rows;
    }

    /**
     * Maps a device to who uses it: the assigned owner and the owner the Mac reports. An owner whose user
     * no longer exists keeps the id without names, so the admin sees an owner is set.
     */
    public DeviceOwnerResponse toOwnerResponse(Device device) {
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, DeviceServiceLogConstant.MAPPING_OWNER, device.getId());

        // The person an admin assigned, with the names their profile holds
        DeviceOwnerEmbeddedResponse owner = buildOwnersById(List.of(device)).get(device.getOwnerUserId());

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
     * Builds the assigned owner of each device by user id, with one user lookup for all of them, or none
     * when no device has an owner. An owner whose user no longer exists keeps the id without names.
     */
    private Map<UUID, DeviceOwnerEmbeddedResponse> buildOwnersById(List<Device> devices) {
        Map<UUID, DeviceOwnerEmbeddedResponse> ownersById = new HashMap<>();
        LinkedHashSet<UUID> ownerUserIds = new LinkedHashSet<>();
        for (Device device : devices) {
            if (device.getOwnerUserId() != null) {
                ownerUserIds.add(device.getOwnerUserId());
            }
        }
        if (ownerUserIds.isEmpty()) {
            return ownersById;
        }
        Map<UUID, User> usersById = new HashMap<>();
        for (User user : userQueryService.getUserEntitiesByIds(new ArrayList<>(ownerUserIds))) {
            usersById.put(user.getId(), user);
        }
        for (UUID ownerUserId : ownerUserIds) {
            DeviceOwnerEmbeddedResponse.DeviceOwnerEmbeddedResponseBuilder owner =
                    DeviceOwnerEmbeddedResponse.builder().id(ownerUserId);
            User user = usersById.get(ownerUserId);
            if (user != null) {
                owner.email(user.getEmail());
                UserProfile profile = user.getProfile();
                if (profile != null) {
                    owner.firstName(profile.getFirstName());
                    owner.lastName(profile.getLastName());
                }
            }
            ownersById.put(ownerUserId, owner.build());
        }
        return ownersById;
    }

    /**
     * Builds one list row per device, in the given order, with the owner already read for it.
     */
    private List<DeviceListResponse> buildListRows(List<Device> devices,
                                                   Map<UUID, DeviceOwnerEmbeddedResponse> ownersById) {
        List<DeviceListResponse> rows = new ArrayList<>();
        for (Device device : devices) {
            rows.add(DeviceListResponse.builder()
                    .id(device.getId())
                    .serialNumber(device.getSerialNumber())
                    .name(device.getName())
                    .model(device.getModel())
                    .osVersion(device.getOsVersion())
                    .owner(ownersById.get(device.getOwnerUserId()))
                    .suggestedOwnerEmail(device.getSuggestedOwnerEmail())
                    .status(device.getStatus())
                    .lastCheckInAt(device.getLastCheckInAt())
                    .build());
        }
        return rows;
    }
}
