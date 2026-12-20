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
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

// 4. Internal
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.device.constant.DeviceConstant;
import com.korur.oba.shrine.device.constant.service.DeviceServiceLogConstant;
import com.korur.oba.shrine.device.dto.DeviceAssetEntry;
import com.korur.oba.shrine.device.dto.response.DeviceCommandResponse;
import com.korur.oba.shrine.device.dto.response.DeviceDetailResponse;
import com.korur.oba.shrine.device.dto.response.DeviceListResponse;
import com.korur.oba.shrine.device.dto.response.DeviceOwnerResponse;
import com.korur.oba.shrine.device.dto.response.embedded.DeviceEnrollmentEmbeddedResponse;
import com.korur.oba.shrine.device.dto.response.embedded.DeviceOwnerEmbeddedResponse;
import com.korur.oba.shrine.device.entity.Device;
import com.korur.oba.shrine.device.entity.DeviceCommand;
import com.korur.oba.shrine.device.entity.DeviceEnrollment;
import com.korur.oba.shrine.device.service.DeviceEnrollmentQueryService;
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
    private final DeviceEnrollmentQueryService deviceEnrollmentQueryService;
    private final LoggingService loggingService;

    /**
     * Maps a page of devices to the rows of the device list, in the given order. An owner whose user no
     * longer exists keeps the id without names, so the admin sees an owner is set.
     */
    public List<DeviceListResponse> toListResponses(List<Device> devices) {
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, DeviceServiceLogConstant.MAPPING_LIST, devices.size());

        // The assigned owners of every Mac on the page, read in one lookup
        Set<UUID> ownerUserIds = selectOwnerUserIds(devices);
        Map<UUID, DeviceOwnerEmbeddedResponse> ownersById = buildPeopleById(ownerUserIds);

        // One row per Mac with its owner
        List<DeviceListResponse> rows = buildListRows(devices, ownersById);

        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, DeviceServiceLogConstant.LIST_MAPPED, rows.size(),
                ownersById.size());
        return rows;
    }

    /**
     * Purpose:
     * Builds the entries another domain reads about the organization's enrolled Macs.
     *
     * Bigger picture:
     * Only the serial, name, model and owner id leave the device domain; no owner is looked up, since
     * the reader keeps the id.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param devices the Macs, in the order to keep
     * @return one entry per Mac, in the same order
     */
    public List<DeviceAssetEntry> toAssetEntries(List<Device> devices) {
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, DeviceServiceLogConstant.MAPPING_ASSET_ENTRIES,
                devices.size());
        List<DeviceAssetEntry> entries = new ArrayList<>();
        // One entry per Mac, field by field.
        for (Device device : devices) {
            entries.add(new DeviceAssetEntry(device.getSerialNumber(), device.getName(), device.getModel(),
                    device.getOwnerUserId()));
        }
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, DeviceServiceLogConstant.ASSET_ENTRIES_MAPPED,
                entries.size());
        return entries;
    }

    /**
     * Maps a device to who uses it: the assigned owner and the owner the Mac reports. An owner whose user
     * no longer exists keeps the id without names, so the admin sees an owner is set.
     */
    public DeviceOwnerResponse toOwnerResponse(Device device) {
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, DeviceServiceLogConstant.MAPPING_OWNER, device.getId());

        // The person an admin assigned, with the names their profile holds
        Set<UUID> ownerUserIds = selectOwnerUserIds(List.of(device));
        DeviceOwnerEmbeddedResponse owner = buildPeopleById(ownerUserIds).get(device.getOwnerUserId());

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
     * Maps a device to its device page: what the Mac reports, who uses it and the identity it answers
     * under now. The enrollment's push and bootstrap secrets are left out.
     */
    public DeviceDetailResponse toDetailResponse(Device device) {
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, DeviceServiceLogConstant.MAPPING_DETAIL, device.getId());

        // The person an admin assigned, with the names their profile holds
        Set<UUID> ownerUserIds = selectOwnerUserIds(List.of(device));
        DeviceOwnerEmbeddedResponse owner = buildPeopleById(ownerUserIds).get(device.getOwnerUserId());

        // The identity the Mac answers under now, without its secrets; none while it is not enrolled
        Optional<DeviceEnrollment> activeEnrollment = deviceEnrollmentQueryService.findActiveEnrollment(
                device.getOrganizationId(), device.getId());
        DeviceEnrollmentEmbeddedResponse enrollment = buildEnrollment(activeEnrollment);

        DeviceDetailResponse response = DeviceDetailResponse.builder()
                .id(device.getId())
                .serialNumber(device.getSerialNumber())
                .udid(device.getUdid())
                .name(device.getName())
                .model(device.getModel())
                .osVersion(device.getOsVersion())
                .osBuild(device.getOsBuild())
                .owner(owner)
                .suggestedOwnerEmail(device.getSuggestedOwnerEmail())
                .status(device.getStatus())
                .lastCheckInAt(device.getLastCheckInAt())
                .createdAt(device.getCreatedAt())
                .activeEnrollment(enrollment)
                .build();

        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, DeviceServiceLogConstant.DETAIL_MAPPED, device.getId(),
                enrollment != null);
        return response;
    }

    /**
     * Maps a page of a Mac's commands to the rows of its command history, in the given order. A requester
     * whose user no longer exists keeps the id without names.
     */
    public List<DeviceCommandResponse> toCommandResponses(List<DeviceCommand> commands) {
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, DeviceServiceLogConstant.MAPPING_COMMANDS,
                commands.size());

        // The people who asked for the commands on the page, read in one lookup
        Set<UUID> requesterUserIds = selectRequesterUserIds(commands);
        Map<UUID, DeviceOwnerEmbeddedResponse> requestersById = buildPeopleById(requesterUserIds);

        // One row per command with its requester, without payload, result, PIN or ErrorChain
        List<DeviceCommandResponse> rows = buildCommandRows(commands, requestersById);

        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, DeviceServiceLogConstant.COMMANDS_MAPPED, rows.size(),
                requestersById.size());
        return rows;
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

    /** Selects the assigned owner of each device, once each, in the order the devices come. */
    private Set<UUID> selectOwnerUserIds(List<Device> devices) {
        Set<UUID> ownerUserIds = new LinkedHashSet<>();
        for (Device device : devices) {
            if (device.getOwnerUserId() != null) {
                ownerUserIds.add(device.getOwnerUserId());
            }
        }
        return ownerUserIds;
    }

    /** Selects who asked for each command, once each, leaving out the commands Ulak queued on its own. */
    private Set<UUID> selectRequesterUserIds(List<DeviceCommand> commands) {
        Set<UUID> requesterUserIds = new LinkedHashSet<>();
        for (DeviceCommand command : commands) {
            if (command.getRequestedByUserId() != null) {
                requesterUserIds.add(command.getRequestedByUserId());
            }
        }
        return requesterUserIds;
    }

    /**
     * Builds each person by user id, with one user lookup for all of them, or none when there is nobody.
     * A person whose user no longer exists keeps the id without names.
     */
    private Map<UUID, DeviceOwnerEmbeddedResponse> buildPeopleById(Set<UUID> userIds) {
        Map<UUID, DeviceOwnerEmbeddedResponse> peopleById = new HashMap<>();
        if (userIds.isEmpty()) {
            return peopleById;
        }
        Map<UUID, User> usersById = new HashMap<>();
        for (User user : userQueryService.getUserEntitiesByIds(new ArrayList<>(userIds))) {
            usersById.put(user.getId(), user);
        }
        for (UUID userId : userIds) {
            DeviceOwnerEmbeddedResponse.DeviceOwnerEmbeddedResponseBuilder person =
                    DeviceOwnerEmbeddedResponse.builder().id(userId);
            User user = usersById.get(userId);
            if (user != null) {
                person.email(user.getEmail());
                UserProfile profile = user.getProfile();
                if (profile != null) {
                    person.firstName(profile.getFirstName());
                    person.lastName(profile.getLastName());
                }
            }
            peopleById.put(userId, person.build());
        }
        return peopleById;
    }

    /** Builds the active identity of the Mac without its push and bootstrap secrets; null when none. */
    private DeviceEnrollmentEmbeddedResponse buildEnrollment(Optional<DeviceEnrollment> activeEnrollment) {
        if (activeEnrollment.isEmpty()) {
            return null;
        }
        DeviceEnrollment enrollment = activeEnrollment.get();
        return DeviceEnrollmentEmbeddedResponse.builder()
                .id(enrollment.getId())
                .enrolledAt(enrollment.getEnrolledAt())
                .certificateNotAfter(enrollment.getIdentityCertificateNotAfter())
                .awaitingConfiguration(enrollment.isAwaitingConfiguration())
                .build();
    }

    /**
     * Builds one history row per command, in the given order. Only whether the Mac reported an error is
     * shown: the ErrorChain is the Mac's own text and stays stored.
     */
    private List<DeviceCommandResponse> buildCommandRows(List<DeviceCommand> commands,
                                                         Map<UUID, DeviceOwnerEmbeddedResponse> requestersById) {
        List<DeviceCommandResponse> rows = new ArrayList<>();
        for (DeviceCommand command : commands) {
            rows.add(DeviceCommandResponse.builder()
                    .id(command.getId())
                    .requestType(command.getRequestType())
                    .status(command.getStatus())
                    .requestedBy(requestersById.get(command.getRequestedByUserId()))
                    .createdAt(command.getCreatedAt())
                    .sentAt(command.getSentAt())
                    .completedAt(command.getCompletedAt())
                    .errorReported(command.getErrorChain() != null)
                    .build());
        }
        return rows;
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
