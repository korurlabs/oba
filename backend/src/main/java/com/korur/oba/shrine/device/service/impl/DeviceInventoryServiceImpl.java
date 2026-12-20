package com.korur.oba.shrine.device.service.impl;

// 1. Framework-level
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.time.Clock;
import java.time.Instant;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.device.constant.DeviceInventoryConstant;
import com.korur.oba.shrine.device.constant.service.DeviceInventoryServiceLogConstant;
import com.korur.oba.shrine.device.dto.DeviceInformationReport;
import com.korur.oba.shrine.device.dto.DeviceSecurityReport;
import com.korur.oba.shrine.device.entity.Device;
import com.korur.oba.shrine.device.entity.DeviceInventory;
import com.korur.oba.shrine.device.enums.DeviceInventoryKind;
import com.korur.oba.shrine.device.repository.DeviceInventoryRepository;
import com.korur.oba.shrine.device.service.DeviceFileVaultKeyService;
import com.korur.oba.shrine.device.service.DeviceInventoryService;
import com.korur.oba.shrine.device.validator.DeviceValidator;

/**
 * Purpose:
 * Stores the inventory answers of the organization's Macs; see {@link DeviceInventoryService}. One
 * row per device and kind holds the latest allowlisted answer and the time it was read.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-20
 * @updated 2026-12-20
 */
@Service
@RequiredArgsConstructor
public class DeviceInventoryServiceImpl implements DeviceInventoryService {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(DeviceInventoryServiceImpl.class);

    private final DeviceInventoryRepository deviceInventoryRepository;
    private final DeviceValidator deviceValidator;
    private final DeviceFileVaultKeyService deviceFileVaultKeyService;
    private final LoggingService loggingService;
    private final Clock clock;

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
