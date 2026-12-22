package com.korur.oba.shrine.device.service.impl;

// 1. Framework-level
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

// 4. Internal
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.device.constant.DeviceConstant;
import com.korur.oba.shrine.device.constant.DeviceInventoryConstant;
import com.korur.oba.shrine.device.constant.service.DeviceInventoryServiceLogConstant;
import com.korur.oba.shrine.device.dto.DeviceInformationReport;
import com.korur.oba.shrine.device.dto.DeviceInstalledAppReport;
import com.korur.oba.shrine.device.dto.DeviceSecurityReport;
import com.korur.oba.shrine.device.dto.response.DeviceCommandResponse;
import com.korur.oba.shrine.device.entity.Device;
import com.korur.oba.shrine.device.entity.DeviceCommand;
import com.korur.oba.shrine.device.entity.DeviceEnrollment;
import com.korur.oba.shrine.device.entity.DeviceInstalledApp;
import com.korur.oba.shrine.device.entity.DeviceInventory;
import com.korur.oba.shrine.device.enums.DeviceCommandRequestType;
import com.korur.oba.shrine.device.enums.DeviceEnrollmentStatus;
import com.korur.oba.shrine.device.enums.DeviceInventoryKind;
import com.korur.oba.shrine.device.mapper.DeviceMapper;
import com.korur.oba.shrine.device.repository.DeviceCommandRepository;
import com.korur.oba.shrine.device.repository.DeviceEnrollmentRepository;
import com.korur.oba.shrine.device.repository.DeviceInstalledAppRepository;
import com.korur.oba.shrine.device.repository.DeviceInventoryRepository;
import com.korur.oba.shrine.device.repository.DeviceRepository;
import com.korur.oba.shrine.device.service.DeviceCommandService;
import com.korur.oba.shrine.device.service.DeviceFileVaultKeyService;
import com.korur.oba.shrine.device.service.DeviceInventoryService;
import com.korur.oba.shrine.device.validator.DeviceValidator;
import com.korur.oba.shrine.identity.entity.User;

/**
 * Purpose:
 * Queues the inventory commands of the organization's Macs and stores their answers; see
 * {@link DeviceInventoryService}. One row per device and kind holds the latest allowlisted answer and
 * the time it was read.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-20
 * @updated 2026-12-22
 */
@Service
@RequiredArgsConstructor
public class DeviceInventoryServiceImpl implements DeviceInventoryService {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(DeviceInventoryServiceImpl.class);

    private final DeviceRepository deviceRepository;
    private final DeviceEnrollmentRepository deviceEnrollmentRepository;
    private final DeviceCommandRepository deviceCommandRepository;
    private final DeviceCommandService deviceCommandService;
    private final DeviceInventoryRepository deviceInventoryRepository;
    private final DeviceInstalledAppRepository deviceInstalledAppRepository;
    private final DeviceValidator deviceValidator;
    private final DeviceFileVaultKeyService deviceFileVaultKeyService;
    private final DeviceMapper deviceMapper;
    private final LoggingService loggingService;
    private final Clock clock;

    @Override
    @Transactional
    public int queueInventory(UUID organizationId, UUID deviceId) {
        // Record what was asked.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DeviceInventoryServiceLogConstant.INVENTORY_QUEUEING,
                deviceId);
        // Lock the device first, so two runs never both queue the same command.
        Optional<Device> lockedDevice = deviceRepository.findByIdAndOrganizationIdForUpdate(deviceId, organizationId);
        // A Mac deleted or out of management since it was listed has no enrollment to ask.
        Optional<DeviceEnrollment> activeEnrollment = findActiveEnrollment(lockedDevice, organizationId, deviceId);
        // Each inventory command is queued unless one of its kind is still waiting for the Mac; Ulak asks on
        // its own, so no one is named as the requester.
        List<DeviceCommand> queuedCommands = queueMissingCommands(activeEnrollment, organizationId, deviceId, null);
        return queuedCommands.size();
    }

    @Override
    @Transactional
    public List<DeviceCommandResponse> refreshInventory(User user, UUID organizationId, UUID deviceId) {
        // Record what was asked by the device id only.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DeviceInventoryServiceLogConstant.INVENTORY_REFRESHING,
                deviceId);
        // Lock the device first, so a refresh and a scheduler run never both queue the same command; a device of
        // another organization answers like a missing one.
        deviceValidator.ensureDeviceExistsForUpdate(organizationId, deviceId);
        // Only the Mac's current management identity can be asked; without one the admin is told why.
        DeviceEnrollment activeEnrollment = deviceValidator.ensureActiveEnrollment(organizationId, deviceId);
        // Each inventory command is queued unless one of its kind is still waiting, with the admin as requester.
        List<DeviceCommand> queuedCommands = queueMissingCommands(Optional.of(activeEnrollment), organizationId,
                deviceId, user.getId());
        // Answer with what was queued, as the command history shows it.
        List<DeviceCommandResponse> response = deviceMapper.toCommandResponses(queuedCommands);
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DeviceInventoryServiceLogConstant.INVENTORY_REFRESHED,
                deviceId, queuedCommands.size());
        return response;
    }

    @Override
    @Transactional
    public void recordDeviceInformation(UUID organizationId, UUID deviceId, DeviceInformationReport report) {
        // Record what was asked by ids only; the reported values stay out of the log.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DeviceInventoryServiceLogConstant.INVENTORY_RECORDING,
                deviceId, DeviceInventoryKind.DEVICE_INFORMATION);
        // Lock the device first, so two answers of one Mac are stored one after the other.
        Device device = deviceValidator.ensureDeviceExistsForUpdate(organizationId, deviceId);
        Instant collectedAt = Instant.now(clock);
        // What the Mac reports about itself is shown on its device page; its enrolled serial stays.
        applyReportedDetails(device, report);
        // The inventory keeps the device's details as of this answer, with the time they were read.
        Map<String, Object> deviceFields = buildDeviceInformationFields(device);
        storeInventory(organizationId, deviceId, DeviceInventoryKind.DEVICE_INFORMATION, deviceFields, collectedAt);
        // Record the outcome by ids and a count only.
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, DeviceInventoryServiceLogConstant.INVENTORY_RECORDED,
                deviceId, DeviceInventoryKind.DEVICE_INFORMATION, deviceFields.size());
    }

    @Override
    @Transactional
    public void recordSecurityInfo(UUID organizationId, UUID deviceId, DeviceSecurityReport report) {
        // Record what was asked by ids only; the answer carries the recovery key.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DeviceInventoryServiceLogConstant.INVENTORY_RECORDING,
                deviceId, DeviceInventoryKind.SECURITY_INFO);
        // Lock the device first, so two answers of one Mac are stored one after the other.
        deviceValidator.ensureDeviceExistsForUpdate(organizationId, deviceId);
        Instant collectedAt = Instant.now(clock);
        // Only the allowlisted state is kept; the recovery key and the Mac's tokens never reach the inventory.
        Map<String, Object> securityFields = selectAllowedSecurityFields(report.fields());
        storeInventory(organizationId, deviceId, DeviceInventoryKind.SECURITY_INFO, securityFields, collectedAt);
        // The recovery key goes to FileVault escrow, the only place it is kept.
        escrowReportedRecoveryKey(organizationId, deviceId, report.recoveryKeyCms());
        // Record the outcome by ids and a count only.
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, DeviceInventoryServiceLogConstant.INVENTORY_RECORDED,
                deviceId, DeviceInventoryKind.SECURITY_INFO, securityFields.size());
    }

    @Override
    @Transactional
    public void recordInstalledApplications(UUID organizationId, UUID deviceId, List<DeviceInstalledAppReport> apps) {
        // Record what was asked by ids and a count only.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DeviceInventoryServiceLogConstant.INSTALLED_APPS_RECORDING,
                deviceId, apps.size());
        // Lock the device first, so two answers of one Mac never interleave their apps.
        deviceValidator.ensureDeviceExistsForUpdate(organizationId, deviceId);
        Instant collectedAt = Instant.now(clock);
        // The newer answer replaces the whole list, so an app removed from the Mac leaves the page.
        int removedApps = deviceInstalledAppRepository.deleteByDeviceIdAndOrganizationId(deviceId, organizationId);
        // The Mac controls every value, so an app with a value longer than its column is left out rather than
        // stored cut or failing the acknowledgement.
        List<DeviceInstalledAppReport> appsThatFit = selectAppsThatFitTheColumns(apps);
        List<DeviceInstalledApp> storedApps = buildInstalledApps(organizationId, deviceId, appsThatFit, collectedAt);
        deviceInstalledAppRepository.saveAll(storedApps);
        // Record the outcome by counts only; a large left-out count points at a crafted or unusual answer.
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, DeviceInventoryServiceLogConstant.INSTALLED_APPS_RECORDED,
                deviceId, removedApps, storedApps.size(), apps.size() - storedApps.size());
    }

    @Override
    @Transactional
    public void recordProfileList(UUID organizationId, UUID deviceId, List<String> profileIdentifiers) {
        // Record what was asked by ids and a count only.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DeviceInventoryServiceLogConstant.INVENTORY_RECORDING,
                deviceId, DeviceInventoryKind.PROFILE_LIST);
        // Lock the device first, so two answers of one Mac are stored one after the other.
        deviceValidator.ensureDeviceExistsForUpdate(organizationId, deviceId);
        Instant collectedAt = Instant.now(clock);
        // The Mac controls every identifier, so only ones that can name a profile are kept, each once and up
        // to the cap.
        List<String> profilesToKeep = selectProfileIdentifiersToKeep(profileIdentifiers);
        // The inventory keeps the identifiers as of this answer, with the time they were read.
        Map<String, Object> profileFields = Map.of(DeviceInventoryConstant.FIELD_PROFILE_IDENTIFIERS, profilesToKeep);
        storeInventory(organizationId, deviceId, DeviceInventoryKind.PROFILE_LIST, profileFields, collectedAt);
        // Record the outcome by counts only; a large left-out count points at a crafted or unusual answer.
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, DeviceInventoryServiceLogConstant.PROFILE_LIST_RECORDED,
                deviceId, profilesToKeep.size(), profileIdentifiers.size() - profilesToKeep.size());
    }

    /**
     * The listed identifiers that fit a profile identifier, each once, in the Mac's order and up to the cap,
     * so a crafted answer cannot fill the inventory.
     */
    private List<String> selectProfileIdentifiersToKeep(List<String> profileIdentifiers) {
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DeviceInventoryServiceLogConstant.STEP_STARTING,
                "selectProfileIdentifiersToKeep");
        Set<String> profilesToKeep = new LinkedHashSet<>();
        // Look at every listed identifier, in the Mac's order.
        for (String identifier : profileIdentifiers) {
            // Stop at the cap; the identifiers past it are left out.
            if (profilesToKeep.size() >= DeviceInventoryConstant.PROFILES_MAX_COUNT) {
                break;
            }
            // An identifier longer than the column cannot name a profile of the organization.
            if (identifier.length() <= DeviceInventoryConstant.PROFILE_IDENTIFIER_MAX_LENGTH) {
                profilesToKeep.add(identifier);
            }
        }
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DeviceInventoryServiceLogConstant.STEP_FINISHED,
                "selectProfileIdentifiersToKeep");
        return new ArrayList<>(profilesToKeep);
    }

    @Override
    @Transactional
    public void recordSoftwareUpdateState(UUID organizationId, UUID deviceId, Map<String, Object> reportedState) {
        // Record what was asked by ids only; the reported values stay out of the log.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DeviceInventoryServiceLogConstant.INVENTORY_RECORDING,
                deviceId, DeviceInventoryKind.SOFTWARE_UPDATE);
        // Lock the device first, so two reports of one Mac are stored one after the other.
        deviceValidator.ensureDeviceExistsForUpdate(organizationId, deviceId);
        Instant collectedAt = Instant.now(clock);
        // The reported values replace the stored ones; the values the report leaves out stay.
        Map<String, Object> updateFields = buildCurrentUpdateState(organizationId, deviceId, reportedState);
        storeInventory(organizationId, deviceId, DeviceInventoryKind.SOFTWARE_UPDATE, updateFields, collectedAt);
        // Record the outcome by ids and a count only.
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, DeviceInventoryServiceLogConstant.INVENTORY_RECORDED,
                deviceId, DeviceInventoryKind.SOFTWARE_UPDATE, updateFields.size());
    }

    /**
     * The stored update state with the reported values laid over it: a reported value replaces the stored one,
     * a value reported as gone is removed, and a value the report leaves out stays.
     */
    private Map<String, Object> buildCurrentUpdateState(UUID organizationId, UUID deviceId,
            Map<String, Object> reportedState) {
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE,
                DeviceInventoryServiceLogConstant.UPDATE_STATE_STEP_STARTING, "buildCurrentUpdateState", deviceId);
        Optional<DeviceInventory> storedInventory = deviceInventoryRepository.findByDeviceIdAndOrganizationIdAndKind(
                deviceId, organizationId, DeviceInventoryKind.SOFTWARE_UPDATE);
        Map<String, Object> updateFields = new HashMap<>();
        // Start from what the Mac reported before, if anything.
        if (storedInventory.isPresent()) {
            updateFields.putAll(storedInventory.get().getData());
        }
        // Lay each reported value over the stored one.
        for (Map.Entry<String, Object> reportedField : reportedState.entrySet()) {
            // A value the Mac reported as gone, such as the pending version after the install, is removed.
            if (reportedField.getValue() == null) {
                updateFields.remove(reportedField.getKey());
            } else {
                updateFields.put(reportedField.getKey(), reportedField.getValue());
            }
        }
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE,
                DeviceInventoryServiceLogConstant.UPDATE_STATE_STEP_FINISHED, "buildCurrentUpdateState", deviceId,
                updateFields.size());
        return updateFields;
    }

    /** The listed apps whose every value fits its column, in the Mac's order. */
    private List<DeviceInstalledAppReport> selectAppsThatFitTheColumns(List<DeviceInstalledAppReport> apps) {
        List<DeviceInstalledAppReport> appsThatFit = new ArrayList<>();
        for (DeviceInstalledAppReport app : apps) {
            boolean nameFits = app.name().length() <= DeviceInventoryConstant.APP_NAME_MAX_LENGTH;
            boolean bundleIdFits = app.bundleId() == null
                    || app.bundleId().length() <= DeviceInventoryConstant.APP_BUNDLE_ID_MAX_LENGTH;
            boolean versionFits = app.version() == null
                    || app.version().length() <= DeviceInventoryConstant.APP_VERSION_MAX_LENGTH;
            if (nameFits && bundleIdFits && versionFits) {
                appsThatFit.add(app);
            }
        }
        return appsThatFit;
    }

    /** The apps as rows to store, up to the cap, so a crafted answer cannot fill the table. */
    private List<DeviceInstalledApp> buildInstalledApps(UUID organizationId, UUID deviceId,
            List<DeviceInstalledAppReport> apps, Instant collectedAt) {
        List<DeviceInstalledApp> storedApps = new ArrayList<>();
        for (DeviceInstalledAppReport app : apps) {
            if (storedApps.size() >= DeviceInventoryConstant.INSTALLED_APPS_MAX_COUNT) {
                break;
            }
            storedApps.add(DeviceInstalledApp.builder()
                    .organizationId(organizationId)
                    .deviceId(deviceId)
                    .bundleId(app.bundleId())
                    .name(app.name())
                    .version(app.version())
                    .collectedAt(collectedAt)
                    .build());
        }
        return storedApps;
    }

    /** The device's ACTIVE enrollment, read under the device-row lock; none when the device is gone. */
    private Optional<DeviceEnrollment> findActiveEnrollment(Optional<Device> lockedDevice, UUID organizationId,
            UUID deviceId) {
        if (lockedDevice.isEmpty()) {
            return Optional.empty();
        }
        return deviceEnrollmentRepository.findByDeviceIdAndOrganizationIdAndStatus(deviceId, organizationId,
                DeviceEnrollmentStatus.ACTIVE);
    }

    /**
     * Queues each inventory command the enrollment has none of waiting, so an offline Mac keeps one
     * command of each kind instead of one more every day or one more per click. The requester is the
     * admin who asked, or null when Ulak asks on its own.
     */
    private List<DeviceCommand> queueMissingCommands(Optional<DeviceEnrollment> activeEnrollment,
            UUID organizationId, UUID deviceId, UUID requestedByUserId) {
        List<DeviceCommand> queuedCommands = new ArrayList<>();
        if (activeEnrollment.isEmpty()) {
            loggingService.info(LOG_PREFIX, LogLayer.SERVICE, DeviceInventoryServiceLogConstant.INVENTORY_SKIPPED,
                    deviceId);
            return queuedCommands;
        }
        UUID enrollmentId = activeEnrollment.get().getId();
        for (DeviceCommandRequestType requestType : DeviceInventoryConstant.INVENTORY_REQUEST_TYPES) {
            boolean commandWaiting = deviceCommandRepository.existsByEnrollmentIdAndRequestTypeAndStatusIn(
                    enrollmentId, requestType, DeviceConstant.OPEN_COMMAND_STATUSES);
            if (!commandWaiting) {
                queuedCommands.add(deviceCommandService.enqueueRequestedProfileCommand(organizationId, deviceId,
                        requestType, DeviceInventoryConstant.INVENTORY_COMMANDS.get(requestType), null,
                        requestedByUserId, null));
            }
        }
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, DeviceInventoryServiceLogConstant.INVENTORY_QUEUED,
                deviceId, enrollmentId, queuedCommands.size());
        return queuedCommands;
    }

    /**
     * Copies the reported UDID, model, macOS version and build and name onto the device. The Mac controls
     * every value, so one it left out, or one longer than its column, keeps the stored value rather than
     * failing the acknowledgement that carried it; the enrolled serial number is never replaced.
     */
    private void applyReportedDetails(Device device, DeviceInformationReport report) {
        if (report.serialNumber() != null && !report.serialNumber().equals(device.getSerialNumber())) {
            loggingService.warn(LOG_PREFIX, LogLayer.SERVICE, DeviceInventoryServiceLogConstant.SERIAL_NUMBER_MISMATCH,
                    device.getId());
        }
        if (report.udid() != null && report.udid().length() <= DeviceInventoryConstant.UDID_MAX_LENGTH) {
            device.setUdid(report.udid());
        }
        if (report.model() != null && report.model().length() <= DeviceInventoryConstant.MODEL_MAX_LENGTH) {
            device.setModel(report.model());
        }
        if (report.osVersion() != null
                && report.osVersion().length() <= DeviceInventoryConstant.OS_VERSION_MAX_LENGTH) {
            device.setOsVersion(report.osVersion());
        }
        if (report.osBuild() != null && report.osBuild().length() <= DeviceInventoryConstant.OS_VERSION_MAX_LENGTH) {
            device.setOsBuild(report.osBuild());
        }
        if (report.deviceName() != null
                && report.deviceName().length() <= DeviceInventoryConstant.DEVICE_NAME_MAX_LENGTH) {
            device.setName(report.deviceName());
        }
    }

    /** The device's details by Apple's query name, leaving out the unknown ones. */
    private Map<String, Object> buildDeviceInformationFields(Device device) {
        Map<String, Object> deviceFields = new HashMap<>();
        deviceFields.put(DeviceInventoryConstant.FIELD_SERIAL_NUMBER, device.getSerialNumber());
        if (device.getUdid() != null) {
            deviceFields.put(DeviceInventoryConstant.FIELD_UDID, device.getUdid());
        }
        if (device.getModel() != null) {
            deviceFields.put(DeviceInventoryConstant.FIELD_MODEL, device.getModel());
        }
        if (device.getOsVersion() != null) {
            deviceFields.put(DeviceInventoryConstant.FIELD_OS_VERSION, device.getOsVersion());
        }
        if (device.getOsBuild() != null) {
            deviceFields.put(DeviceInventoryConstant.FIELD_BUILD_VERSION, device.getOsBuild());
        }
        if (device.getName() != null) {
            deviceFields.put(DeviceInventoryConstant.FIELD_DEVICE_NAME, device.getName());
        }
        return deviceFields;
    }

    /**
     * The allowlisted SecurityInfo fields that hold a flag, a number or short text. A field off the list is
     * dropped, so a secret Apple adds later is never stored; another shape or a long text is dropped too,
     * so a crafted answer cannot fill the inventory.
     */
    private Map<String, Object> selectAllowedSecurityFields(Map<String, Object> reportedFields) {
        Map<String, Object> securityFields = new HashMap<>();
        for (String allowedField : DeviceInventoryConstant.SECURITY_INFO_ALLOWED_FIELDS) {
            Object value = reportedFields.get(allowedField);
            boolean shortText = value instanceof String text
                    && text.length() <= DeviceInventoryConstant.SECURITY_VALUE_MAX_LENGTH;
            if (value instanceof Boolean || value instanceof Number || shortText) {
                securityFields.put(allowedField, value);
            }
        }
        return securityFields;
    }

    /** Stores the answer as the device's inventory of its kind, replacing the earlier answer. */
    private void storeInventory(UUID organizationId, UUID deviceId, DeviceInventoryKind kind,
            Map<String, Object> fields, Instant collectedAt) {
        Optional<DeviceInventory> storedInventory =
                deviceInventoryRepository.findByDeviceIdAndOrganizationIdAndKind(deviceId, organizationId, kind);
        DeviceInventory inventory;
        if (storedInventory.isPresent()) {
            inventory = storedInventory.get();
        } else {
            inventory = DeviceInventory.builder()
                    .organizationId(organizationId)
                    .deviceId(deviceId)
                    .kind(kind)
                    .build();
        }
        inventory.setData(fields);
        inventory.setCollectedAt(collectedAt);
        deviceInventoryRepository.save(inventory);
    }

    /** Escrows the recovery key the Mac sent with its security state; a Mac without FileVault sends none. */
    private void escrowReportedRecoveryKey(UUID organizationId, UUID deviceId, String recoveryKeyCms) {
        if (recoveryKeyCms != null && !recoveryKeyCms.isBlank()) {
            deviceFileVaultKeyService.escrow(organizationId, deviceId, recoveryKeyCms);
        }
    }
}
